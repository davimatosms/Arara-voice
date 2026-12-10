package br.arara.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import org.junit.jupiter.api.Test;

class ClipboardPasterTest {
    private static String text(Clipboard c) throws Exception {
        return (String) c.getData(DataFlavor.stringFlavor);
    }

    /** Espera a thread de restauração (ou a falta dela) acabar. */
    private static void settle() throws InterruptedException {
        Thread.sleep(300);
    }

    @Test
    void restoresThePreviousClipboardByDefault() throws Exception {
        Clipboard clipboard = new Clipboard("teste");
        StringSelection previous = new StringSelection("o que eu tinha copiado");
        clipboard.setContents(new StringSelection("ditado"), null);
        new ClipboardPaster(() -> false, () -> false).restore(clipboard, previous, "ditado", 10);
        settle();
        assertEquals("o que eu tinha copiado", text(clipboard));
    }

    @Test
    void keepsTheDictationInTheClipboardWhenAsked() throws Exception {
        Clipboard clipboard = new Clipboard("teste");
        StringSelection previous = new StringSelection("o que eu tinha copiado");
        clipboard.setContents(new StringSelection("ditado"), null);
        new ClipboardPaster(() -> false, () -> true).restore(clipboard, previous, "ditado", 10);
        settle();
        assertEquals("ditado", text(clipboard));
    }

    @Test
    void doesNotOverwriteSomethingCopiedMeanwhile() throws Exception {
        Clipboard clipboard = new Clipboard("teste");
        clipboard.setContents(new StringSelection("copiei outra coisa"), null);
        new ClipboardPaster().restore(clipboard, new StringSelection("antigo"), "ditado", 10);
        settle();
        assertEquals("copiei outra coisa", text(clipboard));
    }
}
