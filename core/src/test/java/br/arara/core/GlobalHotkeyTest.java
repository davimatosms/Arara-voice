package br.arara.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.kwhat.jnativehook.NativeInputEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GlobalHotkeyTest {
    final List<String> calls = new ArrayList<>();
    Settings settings = Settings.defaults().withHoldToTalk(true);

    final DictationEngine engine = new DictationEngine() {
        public void toggle() { calls.add("toggle"); }
        public void press() { calls.add("press"); }
        public void release() { calls.add("release"); }
        public void cancel() { calls.add("cancel"); }
        public DictationState state() { return DictationState.IDLE; }
        public void addListener(DictationListener l) {}
        public void removeListener(DictationListener l) {}
        public void close() {}
    };
    final SettingsStore store = new SettingsStore() {
        public Settings load() { return settings; }
        public void save(Settings s) { settings = s; }
    };
    long now;
    Runnable pending; // tarefa de 150 ms agendada e ainda não disparada
    long pendingMs;
    final GlobalHotkey hk = new GlobalHotkey(engine, store, () -> now, (task, ms) -> {
        pending = task;
        pendingMs = ms;
        return () -> { if (pending == task) pending = null; };
    });
    final List<Integer> taps = new ArrayList<>(); // teclas de travar apertadas pelo Arara para devolver o estado
    /** Como no Windows: "Segurar uma tecla" vale. */
    final GlobalHotkey win = new GlobalHotkey(engine, store, () -> now, (task, ms) -> {
        pending = task;
        pendingMs = ms;
        return () -> { if (pending == task) pending = null; };
    }, true, taps::add);

    void elapse() { // os 150 ms passaram com a tecla ainda segurada
        Runnable t = pending;
        pending = null;
        if (t != null) t.run();
    }
    final int mods = NativeInputEvent.CTRL_MASK | NativeInputEvent.SHIFT_MASK;

    NativeKeyEvent key(int id, int code, int m) {
        return new NativeKeyEvent(id, m, 0, code, NativeKeyEvent.CHAR_UNDEFINED);
    }

    @Test
    void holdPressesOnceIgnoringAutoRepeatAndReleasesOnAnyComboKey() {
        for (int i = 0; i < 3; i++) hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_SPACE, mods));
        hk.nativeKeyReleased(key(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_CONTROL, NativeInputEvent.SHIFT_MASK));
        hk.nativeKeyReleased(key(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_SPACE, 0)); // já solto: nada
        assertEquals(List.of("press", "release"), calls);
    }

    @Test
    void unrelatedKeyReleaseIsIgnoredAndToggleModeStillToggles() {
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_SPACE, mods));
        hk.nativeKeyReleased(key(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_A, mods));
        hk.nativeKeyReleased(key(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_SPACE, mods));
        settings = settings.withHoldToTalk(false);
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_SPACE, mods));
        hk.nativeKeyReleased(key(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_SPACE, mods));
        assertEquals(List.of("press", "release", "toggle"), calls);
    }

    NativeKeyEvent loc(int id, int code, int location) {
        return new NativeKeyEvent(id, 0, 0, code, NativeKeyEvent.CHAR_UNDEFINED, location);
    }

    @Test
    void singleKeyFires() {
        settings = settings.withHotkey("F9").withHoldToTalk(false);
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_F9, 0));
        assertEquals(List.of("toggle"), calls);
    }

    @Test
    void rightCtrlTogglesOnReleaseOnlyIfAlone() {
        settings = settings.withHotkey("RCtrl").withHoldToTalk(false);
        int R = NativeKeyEvent.KEY_LOCATION_RIGHT;
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_CONTROL, R));
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_C, 0));
        hk.nativeKeyReleased(loc(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_CONTROL, R));
        assertEquals(List.of(), calls);
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_CONTROL, R));
        hk.nativeKeyReleased(loc(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_CONTROL, R));
        assertEquals(List.of("toggle"), calls);
    }

    @Test
    void rightCtrlHoldCancelsWhenAnotherKeyComes() {
        settings = settings.withHotkey("RCtrl");
        int R = NativeKeyEvent.KEY_LOCATION_RIGHT;
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_CONTROL, R));
        elapse();
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_C, 0));
        hk.nativeKeyReleased(loc(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_CONTROL, R));
        assertEquals(List.of("press", "cancel"), calls);
    }

    @Test
    void rightCtrlCombinedWithKeyWithinDelayDoesNothing() {
        settings = settings.withHotkey("RCtrl");
        int R = NativeKeyEvent.KEY_LOCATION_RIGHT;
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_CONTROL, R));
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_C, 0));
        elapse();
        hk.nativeKeyReleased(loc(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_CONTROL, R));
        assertEquals(List.of(), calls);
    }

    @Test
    void rightCtrlShortTapDoesNothingAndLongHoldPressesThenReleases() {
        settings = settings.withHotkey("RCtrl");
        int R = NativeKeyEvent.KEY_LOCATION_RIGHT;
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_CONTROL, R));
        hk.nativeKeyReleased(loc(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_CONTROL, R));
        elapse();
        assertEquals(List.of(), calls);
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_CONTROL, R));
        elapse();
        hk.nativeKeyReleased(loc(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_CONTROL, R));
        assertEquals(List.of("press", "release"), calls);
    }

    @Test
    void winMatchesBothSidesAndLostReleaseRecoversAfterStuckTime() {
        settings = settings.withHotkey("Win");
        int R = NativeKeyEvent.KEY_LOCATION_RIGHT, L = NativeKeyEvent.KEY_LOCATION_LEFT;
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_META, R));
        elapse();
        now += 30; // repetição automática: ignorada
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_META, R));
        assertEquals(List.of("press"), calls);
        now += 2000; // soltar perdido; novo aperto (lado esquerdo) bem depois
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_META, L));
        elapse();
        assertEquals(List.of("press", "press"), calls);
    }

    @Test
    void leftCtrlDoesNotTriggerRightCtrlHotkey() {
        settings = settings.withHotkey("RCtrl");
        hk.nativeKeyPressed(loc(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_CONTROL, NativeKeyEvent.KEY_LOCATION_LEFT));
        assertEquals(List.of(), calls);
    }

    static final int CAPS = NativeKeyEvent.VC_CAPS_LOCK;

    void longPress(GlobalHotkey h, boolean down, int code) {
        if (down) h.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, code, 0));
        else h.nativeKeyReleased(key(NativeKeyEvent.NATIVE_KEY_RELEASED, code, 0));
    }

    @Test
    void capsLockHeldPastTheDelayTalksUntilReleasedAndRestoresCaps() {
        settings = Settings.defaults().withLongPress(true).withLongPressMs(1500);
        longPress(win, true, CAPS);
        assertEquals(1500, pendingMs);
        assertEquals(List.of(), calls);
        now += 30;
        longPress(win, true, CAPS); // repetição automática
        elapse();
        assertEquals(List.of("press"), calls);
        longPress(win, false, CAPS);
        assertEquals(List.of("press", "release"), calls);
        assertEquals(List.of(CAPS), taps);
        // o aperto e a soltura que o próprio Arara mandou não contam como da pessoa
        longPress(win, true, CAPS);
        longPress(win, false, CAPS);
        assertEquals(null, pending);
        assertEquals(List.of("press", "release"), calls);
        assertEquals(List.of(CAPS), taps);
    }

    @Test
    void capsLockShortTapStaysANormalCapsLock() {
        settings = Settings.defaults().withLongPress(true);
        longPress(win, true, CAPS);
        longPress(win, false, CAPS);
        elapse();
        assertEquals(List.of(), calls);
        assertEquals(List.of(), taps, "toque curto: o Caps muda, como sempre");
    }

    @Test
    void anotherKeyBeforeTheDelayGivesUpAndAfterItCancels() {
        settings = Settings.defaults().withLongPress(true);
        longPress(win, true, CAPS);
        longPress(win, true, NativeKeyEvent.VC_A); // digitando com o Caps
        elapse();
        longPress(win, false, CAPS);
        assertEquals(List.of(), calls);
        assertEquals(List.of(), taps);

        now += 5000;
        longPress(win, true, CAPS);
        elapse();
        longPress(win, true, NativeKeyEvent.VC_A);
        longPress(win, false, CAPS);
        assertEquals(List.of("press", "cancel"), calls);
        assertEquals(List.of(CAPS), taps, "ativou: devolve o Caps mesmo cancelando");
    }

    @Test
    void longPressModeIgnoresTheHotkeyAndTheMouseAndSkipsRestoreForNonLockKeys() {
        settings = Settings.defaults().withLongPress(true).withLongPressKey("F13").withHotkey("Ctrl+Shift+Space");
        win.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_SPACE, mods));
        win.nativeKeyReleased(key(NativeKeyEvent.NATIVE_KEY_RELEASED, NativeKeyEvent.VC_SPACE, mods));
        settings = settings.withHotkey("Mouse4");
        win.nativeMousePressed(new com.github.kwhat.jnativehook.mouse.NativeMouseEvent(
                com.github.kwhat.jnativehook.mouse.NativeMouseEvent.NATIVE_MOUSE_PRESSED, 0, 0, 0, 1, 4));
        assertEquals(List.of(), calls);
        longPress(win, true, NativeKeyEvent.VC_F13);
        elapse();
        longPress(win, false, NativeKeyEvent.VC_F13);
        assertEquals(List.of("press", "release"), calls);
        assertEquals(List.of(), taps);
    }

    @Test
    void longPressOutsideWindowsOrWithAnInvalidKeyIsOff() {
        settings = Settings.defaults().withLongPress(true).withHoldToTalk(false);
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_SPACE, mods));
        assertEquals(List.of("toggle"), calls, "fora do Windows: o atalho normal segue valendo");
        settings = settings.withLongPressKey("Ctrl+K");
        win.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_K, NativeInputEvent.CTRL_MASK));
        elapse();
        assertEquals(List.of("toggle"), calls);
        assertEquals(null, Hotkey.singleKey("Esc"));
        assertEquals(null, Hotkey.singleKey("Mouse4"));
        assertEquals(CAPS, Hotkey.singleKey("CapsLock").keyCode());
    }

    @Test
    void cancelKeyIsEscByDefaultAndFollowsTheSetting() {
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_ESCAPE, 0));
        assertEquals(List.of("cancel"), calls);
        calls.clear();

        settings = settings.withCancelKey("F8"); // trocou: o Esc volta a ser só do app em foco
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_ESCAPE, 0));
        assertEquals(List.of(), calls);
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_F8, 0));
        assertEquals(List.of("cancel"), calls);
        calls.clear();

        settings = settings.withEscCancels(false); // desligado: nenhuma tecla cancela
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_F8, 0));
        assertEquals(List.of(), calls);
    }

    @Test
    void cancelKeyWithModifiersNeedsThem() {
        settings = settings.withCancelKey("Ctrl+Q");
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_Q, 0));
        assertEquals(List.of(), calls);
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_Q, NativeInputEvent.CTRL_MASK));
        assertEquals(List.of("cancel"), calls);
    }

    @Test
    void cancelKeyEqualToTheDictationHotkeyLosesToIt() {
        settings = settings.withHoldToTalk(false).withHotkey("F9").withCancelKey("F9");
        hk.nativeKeyPressed(key(NativeKeyEvent.NATIVE_KEY_PRESSED, NativeKeyEvent.VC_F9, 0));
        assertEquals(List.of("toggle"), calls); // só ditar, sem cancelar junto
    }
}
