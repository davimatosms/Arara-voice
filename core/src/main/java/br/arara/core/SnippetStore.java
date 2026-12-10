package br.arara.core;

import java.util.List;
import java.util.Optional;

/** Frases-atalho do usuário, em frases.json na pasta de dados. */
public interface SnippetStore {
    List<Snippet> all();

    /**
     * Cadastra uma frase-atalho.
     *
     * @throws IllegalArgumentException com uma mensagem pronta para mostrar, se a frase ou o texto estiverem vazios
     *         ou se a frase já existir (sem diferenciar maiúsculas, acentos nem pontuação)
     */
    void add(Snippet snippet);

    /** Troca `old` por `edited`, com as mesmas regras do {@link #add}. */
    void replace(Snippet old, Snippet edited);

    void remove(Snippet snippet);

    /** O texto a colar, se o ditado inteiro for uma das frases (ignorando caixa, acentos, pontuação e espaços). */
    Optional<String> match(String dictation);

    /** Só em memória, para a demonstração e os testes de tela. */
    static SnippetStore inMemory() {
        return new JsonSnippetStore(null);
    }
}
