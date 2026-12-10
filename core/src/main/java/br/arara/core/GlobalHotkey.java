package br.arara.core;

import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.NativeHookException;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener;
import com.github.kwhat.jnativehook.mouse.NativeMouseEvent;
import com.github.kwhat.jnativehook.mouse.NativeMouseListener;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Escuta teclado e mouse fora da janela. Relê o atalho das configurações a cada evento, então trocar vale na hora.
 * Com "Segurar uma tecla" ({@link Settings#longPress()}, só no Windows), o atalho normal e o mouse não valem: ouve
 * depois de segurar a tecla escolhida pelo tempo escolhido, e enquanto ela seguir apertada.
 */
final class GlobalHotkey implements NativeKeyListener, NativeMouseListener {
    // Referência forte: se o logger for coletado pelo GC, o nível volta ao padrão e o JNativeHook volta a falar.
    private static final Logger HOOK_LOG = Logger.getLogger(GlobalScreen.class.getPackage().getName());

    private final DictationEngine engine;
    private final SettingsStore settings;
    private String parsedFrom;
    private Hotkey hotkey;
    private String longFrom;
    private String cancelFrom;
    private Hotkey cancel;
    private Hotkey longKey;
    private final boolean longPressAllowed;
    private final IntConsumer tapLock; // aperta e solta uma tecla de travar (VC_*): devolve o Caps ao que era
    private int synthetic; // eventos do tapLock que ainda vão chegar (aperto e soltura), para não contar como da pessoa
    private long syntheticAt;
    private boolean keyDown;
    private boolean mouseDown;
    private boolean modDown; // modificador direito sozinho está apertado
    private boolean modDirty; // outra tecla entrou enquanto ele estava apertado (ex.: Ctrl direito + C)
    private boolean modPressed; // press() já foi chamado para esse aperto
    private Runnable modTimer; // cancela a espera dos 150 ms
    private long lastKeyAt;
    private long lastModAt;
    private final LongSupplier clock;
    private final BiFunction<Runnable, Long, Runnable> scheduler; // (tarefa, atraso ms) -> cancelador
    /** Modificador solo: espera isto segurado antes de começar a ouvir, para não disparar em Ctrl+C. */
    static final long HOLD_DELAY_MS = 150;
    /** Sem soltar nem repetição por mais que isto = evento de soltar perdido. A repetição do SO é ~30 ms. */
    static final long STUCK_MS = 1500;
    /** Os eventos do próprio tapLock chegam em poucos ms; depois disso, um aperto é da pessoa. */
    static final long SYNTHETIC_MS = 500;
    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "arara-atalho");
        t.setDaemon(true);
        return t;
    });

    GlobalHotkey(DictationEngine engine, SettingsStore settings) {
        this(engine, settings, System::currentTimeMillis, (task, ms) -> {
            ScheduledFuture<?> f = TIMER.schedule(task, ms, TimeUnit.MILLISECONDS);
            return () -> f.cancel(false);
        }, !AraraCore.MAC && !AraraCore.LINUX, vc -> TIMER.execute(() -> robotTap(vc)));
    }

    GlobalHotkey(DictationEngine engine, SettingsStore settings, LongSupplier clock,
                 BiFunction<Runnable, Long, Runnable> scheduler) {
        this(engine, settings, clock, scheduler, false, vc -> { }); // como fora do Windows: sem "Segurar uma tecla"
    }

    GlobalHotkey(DictationEngine engine, SettingsStore settings, LongSupplier clock,
                 BiFunction<Runnable, Long, Runnable> scheduler, boolean longPressAllowed, IntConsumer tapLock) {
        this.engine = engine;
        this.settings = settings;
        this.clock = clock;
        this.scheduler = scheduler;
        this.longPressAllowed = longPressAllowed;
        this.tapLock = tapLock;
    }

    /** CapsLock, NumLock e ScrollLock mudam de estado a cada aperto; o JNativeHook não consegue engolir o aperto. */
    static boolean lockKey(int vc) {
        return vc == NativeKeyEvent.VC_CAPS_LOCK || vc == NativeKeyEvent.VC_NUM_LOCK || vc == NativeKeyEvent.VC_SCROLL_LOCK;
    }

    private static void robotTap(int vc) {
        int vk = switch (vc) {
            case NativeKeyEvent.VC_CAPS_LOCK -> java.awt.event.KeyEvent.VK_CAPS_LOCK;
            case NativeKeyEvent.VC_NUM_LOCK -> java.awt.event.KeyEvent.VK_NUM_LOCK;
            default -> java.awt.event.KeyEvent.VK_SCROLL_LOCK;
        };
        try {
            java.awt.Robot robot = new java.awt.Robot();
            robot.keyPress(vk);
            robot.keyRelease(vk);
        } catch (java.awt.AWTException | RuntimeException e) {
            System.err.println("Arara: não consegui devolver o estado da tecla " + vc + ": " + e);
        }
    }

    /** true: registrado no JNativeHook; false: outra fonte (o evdev no Wayland) chama os métodos native*. */
    private boolean hooked;

    /** Sem JNativeHook: quem lê o teclado ({@link LinuxEvdev}) entrega os eventos direto. */
    static GlobalHotkey unhooked(DictationEngine engine, SettingsStore settings) {
        return new GlobalHotkey(engine, settings);
    }

    static GlobalHotkey register(DictationEngine engine, SettingsStore settings) throws NativeHookException {
        // O padrão extrai a lib nativa ao lado do jar: no macOS fica dentro do Arara.app (somente leitura no .dmg e
        // quebraria a assinatura); no Linux, dentro do AppImage montado (squashfs somente leitura, UnsatisfiedLinkError).
        // macOS usa o tmp do usuário; Linux usa pasta própria 700 (nunca /tmp compartilhado: outro usuário plantaria a .so).
        // Antes de qualquer uso do GlobalScreen.
        if (System.getProperty("jnativehook.lib.path") == null) {
            if (AraraCore.MAC) System.setProperty("jnativehook.lib.path", System.getProperty("java.io.tmpdir"));
            else if (AraraCore.LINUX) System.setProperty("jnativehook.lib.path", privateNativeDir().toString());
        }
        HOOK_LOG.setLevel(Level.OFF);
        HOOK_LOG.setUseParentHandlers(false);
        GlobalHotkey h = new GlobalHotkey(engine, settings);
        GlobalScreen.registerNativeHook();
        GlobalScreen.addNativeKeyListener(h);
        GlobalScreen.addNativeMouseListener(h);
        h.hooked = true;
        return h;
    }

    private static java.nio.file.Path privateNativeDir() throws NativeHookException {
        java.nio.file.Path dir = AraraCore.defaultDataDir().resolve("native");
        try {
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.setPosixFilePermissions(dir, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
        } catch (java.io.IOException e) {
            throw new NativeHookException("Sem pasta para a lib nativa do atalho: " + dir, e);
        }
        return dir;
    }

    void close() {
        if (!hooked) return;
        GlobalScreen.removeNativeKeyListener(this);
        GlobalScreen.removeNativeMouseListener(this);
        try {
            GlobalScreen.unregisterNativeHook();
        } catch (NativeHookException ignored) {
            // já estava desligado
        }
    }

    /** Atalho inválido no config.json = atalho desligado (a UI valida com Hotkey.parse antes de salvar). */
    private Hotkey hotkey() {
        String text = settings.load().hotkey();
        if (!text.equals(parsedFrom)) {
            parsedFrom = text;
            try {
                hotkey = Hotkey.parse(text);
            } catch (IllegalArgumentException e) {
                hotkey = null;
            }
        }
        return hotkey;
    }

    /** Tecla de cancelar das configurações, ou null com "Esc cancela" desligado ou tecla inválida. */
    private Hotkey cancelKey() {
        Settings s = settings.load();
        if (!s.escCancels()) return null;
        if (!s.cancelKey().equals(cancelFrom)) {
            cancelFrom = s.cancelKey();
            cancel = Hotkey.cancelKey(cancelFrom);
        }
        // Igual ao atalho de ditar: o de ditar vale e esta não cancela (a tela de configurações avisa).
        return cancel != null && cancel.equals(hotkey()) ? null : cancel;
    }

    /** "Segurar uma tecla" ligado, e estamos no Windows: o atalho normal e o mouse não valem. */
    private boolean longPressMode() {
        return longPressAllowed && settings.load().longPress();
    }

    /** Tecla do "Segurar uma tecla", ou null se a opção está desligada (ou fora do Windows) ou a tecla é inválida. */
    private Hotkey longKey() {
        if (!longPressMode()) return null;
        String text = settings.load().longPressKey();
        if (!text.equals(longFrom)) {
            longFrom = text;
            longKey = Hotkey.singleKey(text);
        }
        return longKey;
    }

    /** O evento veio do tapLock (devolvendo o Caps), não da pessoa. */
    private boolean synthetic(NativeKeyEvent e) {
        if (synthetic == 0 || !lockKey(e.getKeyCode())) return false;
        if (clock.getAsLong() - syntheticAt > SYNTHETIC_MS) { // não chegaram: não engole o próximo aperto de verdade
            synthetic = 0;
            return false;
        }
        synthetic--;
        return true;
    }

    @Override
    public synchronized void nativeKeyPressed(NativeKeyEvent e) {
        if (synthetic(e)) return;
        // Não dá para engolir a tecla de cancelar: o app em foco também a recebe.
        Hotkey cancel = cancelKey();
        if (cancel != null && e.getKeyCode() == cancel.keyCode()
                && (cancel.modifiers() == 0 || cancel.modifiersMatch(e.getModifiers()))) engine.cancel();
        if (longPressMode()) {
            Hotkey lp = longKey(); // inválida = desligado, como o atalho inválido
            if (lp != null) soloPressed(e, lp, true, settings.load().longPressMs());
            return;
        }
        Hotkey h = hotkey();
        if (h != null && h.modifierOnly()) {
            soloPressed(e, h, settings.load().holdToTalk(), HOLD_DELAY_MS);
            return;
        }
        if (h == null || e.getKeyCode() != h.keyCode() || !h.modifiersMatch(e.getModifiers())) return;
        long now = clock.getAsLong();
        boolean stale = now - lastKeyAt > STUCK_MS; // soltar perdido: trata como aperto novo
        lastKeyAt = now;
        if (keyDown && !stale) return; // repetição automática de tecla segurada
        keyDown = true;
        if (settings.load().holdToTalk()) engine.press();
        else engine.toggle();
    }

    private static boolean isRight(NativeKeyEvent e, Hotkey h) {
        return e.getKeyCode() == h.keyCode()
                && (h.location() == 0 || h.location() == Hotkey.ANY_SIDE || e.getKeyLocation() == h.location());
    }

    /**
     * Tecla sozinha (modificador sozinho do atalho, ou a tecla do "Segurar uma tecla"). No modo segurar, espera
     * {@code delay} ms antes de ouvir; outra tecla antes disso desiste, e depois disso cancela o ditado.
     */
    private void soloPressed(NativeKeyEvent e, Hotkey h, boolean hold, long delay) {
        if (isRight(e, h)) {
            long now = clock.getAsLong();
            boolean stale = now - lastModAt > STUCK_MS;
            lastModAt = now;
            if (modDown && !stale) return; // repetição automática
            stopTimer();
            modDown = true;
            modDirty = false;
            modPressed = false;
            if (hold) modTimer = scheduler.apply(this::holdElapsed, delay);
        } else if (modDown && !modDirty) {
            modDirty = true;
            if (hold) {
                if (modPressed) engine.cancel(); // era um atalho de outra coisa: não cola nada
                else stopTimer();
            }
        }
    }

    private synchronized void holdElapsed() {
        if (!modDown || modDirty || modPressed) return;
        modPressed = true;
        engine.press();
    }

    private void stopTimer() {
        if (modTimer != null) modTimer.run();
        modTimer = null;
    }

    private void soloReleased(NativeKeyEvent e, Hotkey h, boolean hold) {
        if (!modDown || !isRight(e, h)) return;
        modDown = false;
        stopTimer();
        if (hold) {
            if (!modDirty && modPressed) engine.release();
        } else if (!modDirty) engine.toggle();
    }

    /** Soltou a tecla do "Segurar uma tecla": se ativou, devolve o CapsLock (ou Num/Scroll) ao estado de antes. */
    private void longReleased(NativeKeyEvent e, Hotkey h) {
        boolean activated = modDown && isRight(e, h) && modPressed;
        soloReleased(e, h, true);
        if (activated && lockKey(h.keyCode())) {
            synthetic = 2;
            syntheticAt = clock.getAsLong();
            tapLock.accept(h.keyCode());
        }
    }

    /** Tecla do combo (principal ou modificador) solta: no modo segurar, encerra o ditado. */
    private void released(int keyCode, Hotkey h) {
        int mod = switch (keyCode) {
            case NativeKeyEvent.VC_CONTROL -> NativeKeyEvent.CTRL_MASK;
            case NativeKeyEvent.VC_SHIFT -> NativeKeyEvent.SHIFT_MASK;
            case NativeKeyEvent.VC_ALT -> NativeKeyEvent.ALT_MASK;
            case NativeKeyEvent.VC_META -> NativeKeyEvent.META_MASK;
            default -> 0;
        };
        if (!keyDown || (keyCode != h.keyCode() && (mod & h.modifiers()) == 0)) return;
        keyDown = false;
        if (settings.load().holdToTalk()) engine.release();
    }

    @Override
    public synchronized void nativeKeyReleased(NativeKeyEvent e) {
        if (synthetic(e)) return;
        if (longPressMode()) {
            Hotkey lp = longKey();
            if (lp != null) longReleased(e, lp);
            return;
        }
        Hotkey h = hotkey();
        if (h == null) return;
        if (h.modifierOnly()) soloReleased(e, h, settings.load().holdToTalk());
        else released(e.getKeyCode(), h);
    }

    @Override
    public void nativeMousePressed(NativeMouseEvent e) {
        if (longPressMode()) return;
        Hotkey h = hotkey();
        if (h == null || h.mouseButton() != e.getButton() || !h.modifiersMatch(e.getModifiers())) return;
        if (settings.load().holdToTalk()) {
            mouseDown = true;
            engine.press();
        } else engine.toggle();
    }

    @Override
    public void nativeMouseReleased(NativeMouseEvent e) {
        Hotkey h = hotkey();
        if (mouseDown && h != null && h.mouseButton() == e.getButton()) {
            mouseDown = false;
            engine.release();
        }
    }
}
