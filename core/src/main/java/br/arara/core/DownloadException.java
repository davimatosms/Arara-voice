package br.arara.core;

import java.io.IOException;
import java.net.URI;

/** Falha de download com causa classificada e mensagem amigável em PT-BR. */
public class DownloadException extends IOException {
    public enum Kind {
        /** Sem rota/conexão recusada/tempo esgotado ao conectar. */
        NO_CONNECTION(true),
        /** Nome do servidor não resolve (DNS). */
        DNS(true),
        /** Certificado/TLS recusado (proxy corporativo ou antivírus que inspeciona HTTPS). */
        TLS(false),
        /** Servidor respondeu com erro HTTP. */
        HTTP(false),
        /** Nada chegou por tempo demais. */
        STALL(true),
        /** Disco cheio. */
        DISK_FULL(false),
        /** Não conseguiu gravar no disco. */
        DISK(false),
        /** Arquivo veio corrompido. */
        CHECKSUM(false),
        OTHER(true);

        final boolean transientError;

        Kind(boolean transientError) {
            this.transientError = transientError;
        }

        /** Vale tentar de novo sozinho (a rede pode voltar)? */
        public boolean isTransient() {
            return transientError;
        }
    }

    private final Kind kind;
    private final String host;

    public DownloadException(Kind kind, String message, Throwable cause, URI url) {
        super(message, cause);
        this.kind = kind;
        this.host = url == null ? null : url.getHost();
    }

    public Kind kind() {
        return kind;
    }

    /** Nome do servidor que falhou (sem caminho nem parâmetros), ou null. */
    public String host() {
        return host;
    }

    /** Transitório: a causa pode sumir sozinha (rede, DNS, travou, 5xx). */
    public boolean isTransient() {
        return kind.isTransient();
    }

    /** Texto técnico para o usuário colar num relato: classe e mensagem do erro, servidor, Java e sistema. */
    public static String diagnostic(Throwable e) {
        StringBuilder sb = new StringBuilder();
        sb.append("Erro: ").append(e.getClass().getName()).append(": ").append(e.getMessage()).append('\n');
        for (Throwable c = e.getCause(); c != null && c != c.getCause(); c = c.getCause()) {
            sb.append("Causa: ").append(c.getClass().getName()).append(": ").append(c.getMessage()).append('\n');
            if (c.getCause() == c) break;
        }
        if (e instanceof DownloadException d) {
            sb.append("Tipo: ").append(d.kind).append('\n');
            if (d.host != null) sb.append("Servidor: ").append(d.host).append('\n');
        }
        sb.append("Java: ").append(System.getProperty("java.version")).append(" (").append(System.getProperty("java.vendor")).append(")\n");
        sb.append("Sistema: ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.version"))
                .append(' ').append(System.getProperty("os.arch")).append('\n');
        return sb.toString();
    }
}
