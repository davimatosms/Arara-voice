package br.arara.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SnippetStoreTest {
    @TempDir
    Path dir;

    static final String LONG = "Revise este código procurando bugs,\nproblemas de \"segurança\" e pontos de melhoria.";

    @Test
    void persistsMultilineTextAcrossReopen() {
        Path file = dir.resolve("frases.json");
        SnippetStore s = new JsonSnippetStore(file);
        s.add(new Snippet("prompt revisão", LONG));
        s.add(new Snippet("prompt testes", "Escreva testes."));
        assertEquals(List.of(new Snippet("prompt revisão", LONG), new Snippet("prompt testes", "Escreva testes.")),
                new JsonSnippetStore(file).all());
        s.remove(new Snippet("prompt testes", "Escreva testes."));
        assertEquals(1, new JsonSnippetStore(file).all().size());
    }

    @Test
    void replaceEditsInPlace() {
        SnippetStore s = new JsonSnippetStore(dir.resolve("frases.json"));
        Snippet a = new Snippet("prompt revisão", "um");
        s.add(a);
        s.replace(a, new Snippet("Prompt Revisão!", "dois"));
        assertEquals(List.of(new Snippet("Prompt Revisão!", "dois")), s.all());
    }

    @Test
    void rejectsEmptyAndDuplicateTriggers() {
        SnippetStore s = new JsonSnippetStore(dir.resolve("frases.json"));
        assertThrows(IllegalArgumentException.class, () -> s.add(new Snippet("  ", "x")));
        assertThrows(IllegalArgumentException.class, () -> s.add(new Snippet("...", "x")));
        assertThrows(IllegalArgumentException.class, () -> s.add(new Snippet("oi", "  ")));
        s.add(new Snippet("prompt revisão", "x"));
        assertThrows(IllegalArgumentException.class, () -> s.add(new Snippet("Prompt revisao.", "y")));
        assertEquals(1, s.all().size());
    }

    @Test
    void matchesOnlyTheWholeDictation() {
        SnippetStore s = new JsonSnippetStore(dir.resolve("frases.json"));
        s.add(new Snippet("prompt revisão", LONG));
        assertEquals(Optional.of(LONG), s.match("Prompt revisão."));
        assertEquals(Optional.of(LONG), s.match("  PROMPT REVISAO  "));
        assertEquals(Optional.of(LONG), s.match("Prompt, revisão!"));
        assertEquals(Optional.empty(), s.match("faz o prompt revisão agora"));
        assertEquals(Optional.empty(), s.match("prompt revisão do código"));
        assertEquals(Optional.empty(), s.match(""));
        assertEquals(Optional.empty(), s.match("..."));
    }
}
