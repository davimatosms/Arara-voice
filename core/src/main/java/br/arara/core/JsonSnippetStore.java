package br.arara.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** Frases-atalho em JSON: [{"frase":"...","texto":"..."}]. Sem arquivo (null), fica só em memória. */
final class JsonSnippetStore implements SnippetStore {
    private final Path file;
    private final List<Snippet> snippets = new ArrayList<>();

    JsonSnippetStore(Path file) {
        this.file = file;
        try {
            if (file != null && Files.exists(file)) {
                for (Object o : (List<?>) Json.parse(Files.readString(file))) {
                    Map<?, ?> m = (Map<?, ?>) o;
                    snippets.add(new Snippet((String) m.get("frase"), (String) m.get("texto")));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Minúsculas, sem acentos nem pontuação, com um espaço só entre as palavras. */
    static String normalize(String s) {
        if (s == null) return "";
        String plain = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    @Override
    public synchronized List<Snippet> all() {
        return List.copyOf(snippets);
    }

    @Override
    public synchronized void add(Snippet snippet) {
        check(snippet, null);
        snippets.add(clean(snippet));
        save();
    }

    @Override
    public synchronized void replace(Snippet old, Snippet edited) {
        int i = snippets.indexOf(old);
        if (i < 0) {
            add(edited);
            return;
        }
        check(edited, old);
        snippets.set(i, clean(edited));
        save();
    }

    @Override
    public synchronized void remove(Snippet snippet) {
        if (snippets.remove(snippet)) save();
    }

    @Override
    public synchronized Optional<String> match(String dictation) {
        String spoken = normalize(dictation);
        if (spoken.isEmpty()) return Optional.empty();
        for (Snippet s : snippets) if (normalize(s.frase()).equals(spoken)) return Optional.of(s.texto());
        return Optional.empty();
    }

    private static Snippet clean(Snippet s) {
        return new Snippet(s.frase().strip(), s.texto().strip());
    }

    private void check(Snippet s, Snippet ignoring) {
        String key = normalize(s.frase());
        if (key.isEmpty()) throw new IllegalArgumentException("Escreva a frase que você vai falar.");
        if (s.texto() == null || s.texto().isBlank()) throw new IllegalArgumentException("Escreva o texto que o Arara vai colar.");
        for (Snippet other : snippets) {
            if (!other.equals(ignoring) && normalize(other.frase()).equals(key)) {
                throw new IllegalArgumentException("Já existe uma frase-atalho assim. Edite a que já está na lista.");
            }
        }
    }

    private void save() {
        if (file == null) return;
        String json = snippets.stream()
                .map(s -> "{\"frase\":" + Json.quote(s.frase()) + ",\"texto\":" + Json.quote(s.texto()) + "}")
                .collect(Collectors.joining(",\n  ", "[\n  ", "\n]\n"));
        Json.writeAtomic(file, snippets.isEmpty() ? "[]\n" : json);
    }
}
