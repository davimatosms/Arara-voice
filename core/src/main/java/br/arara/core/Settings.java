package br.arara.core;

/**
 * Configurações do usuário em config.json, na pasta de {@link AraraCore#defaultDataDir()}.
 *
 * @param hotkey      atalho no formato "Ctrl+Shift+Space" ou "Mouse4"
 * @param startWithWindows abrir com o sistema (no macOS, "Abrir ao iniciar sessão"); nome mantido pelo config.json
 * @param model       LEVE (base), EQUILIBRADO (small), PRECISO (large-v3-turbo) ou RAPIDO (Parakeet TDT v3, não é Whisper)
 * @param accel       CPU ou VULKAN
 * @param microphone  nome do mixer do javax.sound, ou null para o padrão do sistema
 * @param checkUpdates consultar o versao.json do site ao abrir e a cada 24 h ("Verificar atualizações")
 * @param skippedVersion versão marcada com "Pular esta versão", ou null
 * @param macaw       arara do tema (Configurações › Aparência); só muda o visual
 * @param lightMode   modo claro em vez do escuro (padrão)
 * @param soundOn    tocar um som ao começar e ao parar de ouvir
 * @param sound      timbre do som
 * @param soundVolume 0 a 100
 * @param soundLength duração do som relativa à padrão
 * @param macawIcon   "Usar o ícone da arara escolhida" na bandeja, janela e Dock enquanto o app está aberto
 * @param holdToTalk  "Segurar para falar": ouve enquanto o atalho está apertado (padrão: aperta para ligar e desligar)
 * @param popupStyle  pop-up completo (padrão) ou só a arara, sem fundo, no canto da tela
 * @param hideDock    macOS: ao fechar a janela, o Arara sai do Dock e fica só na barra de menus (padrão: ligado)
 * @param pasteKeys   só Linux: colar com Ctrl+V ou com Ctrl+Shift+V (padrão lá, por causa dos terminais)
 * @param warnNoPaste "Avisar quando não der para colar": sem campo de texto em foco, mostra o ditado para copiar (padrão: ligado)
 * @param cancelKey   tecla que cancela o ditado em andamento (padrão: Esc); vale com {@code escCancels} ligado
 * @param keepClipboard "Deixar o texto na área de transferência": não devolve o que estava copiado antes (padrão: desligado)
 * @param normalizeVolume "Normalizar o volume": sobe o ganho de gravações baixas antes de transcrever (padrão: ligado)
 * @param longPress   só Windows: "Segurar uma tecla" no lugar do atalho; ouve depois de segurar {@code longPressKey}
 *                    por {@code longPressMs} e enquanto ela seguir apertada. Com ele ligado, o atalho normal não vale
 * @param longPressKey tecla sozinha, no formato do {@link Hotkey} ("CapsLock", "F13", "RCtrl")
 * @param longPressMs tempo segurando antes de começar a ouvir, de {@link #LONG_PRESS_MIN_MS} a {@link #LONG_PRESS_MAX_MS}
 */
public record Settings(
        String hotkey,
        Model model,
        Accel accel,
        String microphone,
        boolean startWithWindows,
        boolean showPopup,
        boolean escCancels,
        boolean checkUpdates,
        String skippedVersion,
        Macaw macaw,
        boolean lightMode,
        boolean macawIcon,
        boolean holdToTalk,
        boolean soundOn,
        Sound sound,
        int soundVolume,
        SoundLength soundLength,
        PopupStyle popupStyle,
        boolean hideDock,
        PasteKeys pasteKeys,
        boolean warnNoPaste,
        boolean longPress,
        String longPressKey,
        int longPressMs,
        String cancelKey,
        boolean keepClipboard,
        boolean normalizeVolume) {

    public static final int LONG_PRESS_MIN_MS = 500, LONG_PRESS_MAX_MS = 3000;

    /** Limita o tempo de segurar à faixa do slider. */
    public static int clampLongPress(int ms) {
        return Math.max(LONG_PRESS_MIN_MS, Math.min(LONG_PRESS_MAX_MS, ms));
    }

    /** Teclas do colar no Linux: terminais só colam com Ctrl+Shift+V (lá o Ctrl+V é outra coisa). Fora do Linux não é usado. */
    public enum PasteKeys { CTRL_V, CTRL_SHIFT_V }

    public enum Model { LEVE, EQUILIBRADO, PRECISO, RAPIDO }

    public enum Sound { ARARA, PIXEL, SUAVE }

    public enum SoundLength {
        CURTA(0.6), NORMAL(1), LONGA(1.5);
        public final double factor;

        SoundLength(double f) { factor = f; }
    }

    /** COMPLETO: cartão com texto ao vivo no pé da tela; ARARA: só a arara, sem fundo, no canto inferior direito. */
    public enum PopupStyle { COMPLETO, ARARA }

    /** No Mac: AUTO usa a GPU (Metal), CPU_ONLY não; CPU (antigo) = AUTO, menos no M1. */
    public enum Accel { CPU, VULKAN, AUTO, CPU_ONLY }

    /** Ara ararauna, Anodorhynchus hyacinthinus, Ara chloropterus, Anodorhynchus leari e Primolius maracana. */
    public enum Macaw { CANINDE, AZUL, VERMELHA, LEAR, MARACANA }

    public static Settings defaults() {
        // Igual no macOS: lá não é atalho do sistema (Spotlight é Cmd+Space, fonte de entrada é Ctrl+Space e
        // Ctrl+Option+Space, e o Cmd+Shift+Space virou a Inteligência Visual no macOS 27) e Ctrl não digita caractere.
        return new Settings("Ctrl+Shift+Space", Model.PRECISO, Accel.CPU, null, true, true, true, true, null,
                Macaw.CANINDE, false, false, false, true, Sound.ARARA, 50, SoundLength.NORMAL,
                PopupStyle.COMPLETO, true, AraraCore.LINUX ? PasteKeys.CTRL_SHIFT_V : PasteKeys.CTRL_V, true,
                false, "CapsLock", 1500, "Esc", false, true);
    }

    public Settings withHotkey(String v) {
        return new Settings(v, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withModel(Model v) {
        return new Settings(hotkey, v, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withAccel(Accel v) {
        return new Settings(hotkey, model, v, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withMicrophone(String v) {
        return new Settings(hotkey, model, accel, v, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withStartWithWindows(boolean v) {
        return new Settings(hotkey, model, accel, microphone, v, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withShowPopup(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, v, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withEscCancels(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, v, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withCheckUpdates(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, v, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withSkippedVersion(String v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, v, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withMacaw(Macaw v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, v, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withLightMode(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, v, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withMacawIcon(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, v, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withHoldToTalk(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, v, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withSoundOn(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, v, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withSound(Sound v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, v, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withSoundVolume(int v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, Math.max(0, Math.min(100, v)), soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withPopupStyle(PopupStyle v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, v, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withSoundLength(SoundLength v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, v, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withHideDock(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, v, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withPasteKeys(PasteKeys v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, v, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withWarnNoPaste(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, v, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withLongPress(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, v, longPressKey, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withLongPressKey(String v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, v, longPressMs, cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withLongPressMs(int v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, clampLongPress(v), cancelKey, keepClipboard, normalizeVolume);
    }

    public Settings withCancelKey(String v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, v, keepClipboard, normalizeVolume);
    }

    public Settings withKeepClipboard(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, v, normalizeVolume);
    }

    public Settings withNormalizeVolume(boolean v) {
        return new Settings(hotkey, model, accel, microphone, startWithWindows, showPopup, escCancels, checkUpdates, skippedVersion, macaw, lightMode, macawIcon, holdToTalk, soundOn, sound, soundVolume, soundLength, popupStyle, hideDock, pasteKeys, warnNoPaste, longPress, longPressKey, longPressMs, cancelKey, keepClipboard, v);
    }
}
