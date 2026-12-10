package br.arara.core;

/** Frase-atalho: quando o ditado inteiro for `frase`, o Arara cola `texto` (que pode ter várias linhas). */
public record Snippet(String frase, String texto) {}
