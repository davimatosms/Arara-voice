package br.arara.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.ProxySelector;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.net.ssl.SSLException;

/**
 * Download de arquivos grandes (modelos): detecta travamento, continua de onde parou (Range),
 * tenta de novo sozinho em falhas transitórias e explica o erro em PT-BR.
 */
final class Downloads {
    private Downloads() {}

    /** Ajustes (os testes usam tempos curtos). */
    record Config(Duration connectTimeout, Duration stall, int retries, Duration backoff) {
        static final Config DEFAULT = new Config(Duration.ofSeconds(15), Duration.ofSeconds(30), 3, Duration.ofSeconds(2));
    }

    private static final ScheduledExecutorService WATCHDOG = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "arara-download-vigia");
        t.setDaemon(true);
        return t;
    });

    static {
        // No Windows/macOS o proxy do sistema só vale com esta propriedade; sem ela, atrás de proxy o download falha.
        if (System.getProperty("java.net.useSystemProxies") == null) System.setProperty("java.net.useSystemProxies", "true");
    }

    static HttpClient client(Duration connectTimeout) {
        return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(ProxySelector.getDefault()).connectTimeout(connectTimeout).build();
    }

    static boolean download(URI url, String sha256, Path target, AraraCore.DownloadProgress progress,
            BooleanSupplier cancelled, Config cfg) throws IOException {
        Files.createDirectories(target.getParent());
        Path part = target.resolveSibling(target.getFileName() + ".part");
        HttpClient client = client(cfg.connectTimeout());
        for (int attempt = 0; ; attempt++) {
            try {
                return attempt(client, url, sha256, target, part, progress, cancelled, cfg);
            } catch (DownloadException e) {
                if (!e.isTransient() || attempt >= cfg.retries()) throw e;
                long wait = cfg.backoff().toMillis() << attempt;
                for (long end = System.nanoTime() + wait * 1_000_000; System.nanoTime() < end; ) {
                    if (cancelled.getAsBoolean()) return false;
                    sleep(Math.min(100, wait));
                }
            }
        }
    }

    private static void sleep(long ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Download interrompido.", e);
        }
    }

    private static boolean attempt(HttpClient client, URI url, String sha256, Path target, Path part,
            AraraCore.DownloadProgress progress, BooleanSupplier cancelled, Config cfg) throws IOException {
        long have = Files.exists(part) ? Files.size(part) : 0;
        HttpRequest.Builder request = HttpRequest.newBuilder(url).timeout(cfg.stall());
        if (have > 0) request.header("Range", "bytes=" + have + "-");
        HttpResponse<InputStream> response;
        try {
            response = client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Download interrompido.", e);
        } catch (IOException e) {
            throw classify(e, url, false);
        }
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        // lidos pelo vigia em outra thread: precisam ser atômicos para a mudança ser vista na hora
        java.util.concurrent.atomic.AtomicLong last = new java.util.concurrent.atomic.AtomicLong(System.nanoTime()); // última vez que chegaram bytes
        java.util.concurrent.atomic.AtomicBoolean stalled = new java.util.concurrent.atomic.AtomicBoolean();
        InputStream in = response.body();
        ScheduledFuture<?> dog = WATCHDOG.scheduleWithFixedDelay(() -> {
            if (System.nanoTime() - last.get() > cfg.stall().toNanos()) {
                stalled.set(true);
                try {
                    in.close();
                } catch (IOException ignored) {
                    // só queremos destravar a leitura
                }
            }
        }, Math.max(10, cfg.stall().toMillis() / 4), Math.max(10, cfg.stall().toMillis() / 4), TimeUnit.MILLISECONDS);
        try (in) {
            int status = response.statusCode();
            if (status == 416) { // .part maior que o arquivo (ou arquivo mudou): recomeça do zero
                Files.deleteIfExists(part);
                return attempt(client, url, sha256, target, part, progress, cancelled, cfg);
            }
            boolean resume = status == 206
                    && response.headers().firstValue("content-range").orElse("").startsWith("bytes " + have + "-");
            if (status != 200 && !resume) {
                throw new DownloadException(DownloadException.Kind.HTTP, httpMessage(status), new IOException("HTTP " + status), url);
            }
            byte[] buf = new byte[1 << 20];
            if (resume) {
                try (InputStream old = Files.newInputStream(part)) {
                    for (int n; (n = old.read(buf)) > 0; ) digest.update(buf, 0, n);
                }
            } else {
                have = 0; // servidor ignorou o Range (200): recomeça limpo
            }
            long length = response.headers().firstValueAsLong("content-length").orElse(-1);
            long total = length > 0 ? have + length : -1;
            long done = have;
            try (OutputStream out = resume ? Files.newOutputStream(part, StandardOpenOption.APPEND)
                    : Files.newOutputStream(part, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                progress.update(done, total);
                while (true) {
                    int n;
                    try {
                        n = in.read(buf);
                    } catch (IOException e) {
                        throw classify(e, url, stalled.get());
                    }
                    if (n <= 0) break;
                    last.set(System.nanoTime());
                    if (cancelled.getAsBoolean()) return false;
                    try {
                        out.write(buf, 0, n);
                    } catch (IOException e) {
                        throw classify(e, url, false, true);
                    }
                    digest.update(buf, 0, n);
                    done += n;
                    progress.update(done, total);
                }
            }
            if (stalled.get()) throw classify(new IOException("sem dados"), url, true);
            if (total > 0 && done < total) { // a conexão fechou antes da hora: guarda o .part e tenta continuar
                throw new DownloadException(DownloadException.Kind.OTHER,
                        "A conexão caiu no meio do download. O que já foi baixado fica guardado.",
                        new IOException("fim prematuro: " + done + " de " + total + " bytes"), url);
            }
        } finally {
            dog.cancel(false);
        }
        if (!HexFormat.of().formatHex(digest.digest()).equals(sha256)) {
            Files.deleteIfExists(part);
            throw new WhisperTranscriber.ChecksumMismatch();
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return true;
    }

    private static String httpMessage(int status) {
        if (status == 404 || status == 410) return "O arquivo do modelo não foi encontrado no servidor (HTTP " + status + "). Pode ser um problema temporário; tente mais tarde.";
        if (status == 403 || status == 407) return "O acesso ao servidor foi bloqueado (HTTP " + status + "). Uma rede restrita, proxy ou antivírus pode estar impedindo.";
        if (status == 429) return "O servidor pediu para esperar um pouco (HTTP 429). Tente de novo em alguns minutos.";
        if (status >= 500) return "O servidor de modelos está com problema agora (HTTP " + status + "). Tente de novo daqui a pouco.";
        return "O servidor respondeu com erro (HTTP " + status + ").";
    }

    static DownloadException classify(IOException e, URI url, boolean stalled) {
        return classify(e, url, stalled, false);
    }

    static DownloadException classify(IOException e, URI url, boolean stalled, boolean writing) {
        if (e instanceof DownloadException d) return d;
        if (stalled) {
            return new DownloadException(DownloadException.Kind.STALL,
                    "O download travou: nenhum dado chegou por mais de 30 segundos. O que já foi baixado fica guardado.", e, url);
        }
        if (writing) {
            String m = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
            if (m.contains("no space") || m.contains("espaço") || m.contains("not enough space") || m.contains("disk full")) {
                return new DownloadException(DownloadException.Kind.DISK_FULL,
                        "Não há espaço livre no disco para baixar o modelo. Libere espaço e tente de novo.", e, url);
            }
            return new DownloadException(DownloadException.Kind.DISK,
                    "Não consegui gravar o modelo no disco. Verifique o espaço livre e as permissões da pasta.", e, url);
        }
        boolean dns = false, tls = false, conn = false;
        for (Throwable c = e; c != null; c = c.getCause() == c ? null : c.getCause()) {
            if (c instanceof UnknownHostException) dns = true;
            else if (c instanceof SSLException || c instanceof java.security.cert.CertificateException
                    || c instanceof java.security.cert.CertPathValidatorException) tls = true;
            else if (c instanceof ConnectException || c instanceof NoRouteToHostException || c instanceof HttpConnectTimeoutException
                    || c instanceof HttpTimeoutException || c instanceof SocketTimeoutException) conn = true;
        }
        if (dns) {
            return new DownloadException(DownloadException.Kind.DNS,
                    "Não consegui encontrar o servidor de modelos (DNS). Verifique a internet ou o DNS da sua rede.", e, url);
        }
        if (tls) {
            return new DownloadException(DownloadException.Kind.TLS,
                    "A conexão segura com o servidor foi recusada (certificado). Isso costuma acontecer atrás de proxy da empresa "
                            + "ou de antivírus que inspeciona HTTPS; tente desativar essa inspeção para o Arara.", e, url);
        }
        if (conn || e instanceof SocketException || e instanceof ClosedChannelException) {
            return new DownloadException(DownloadException.Kind.NO_CONNECTION,
                    "Sem conexão com o servidor de modelos. Verifique a internet; o download continua de onde parou.", e, url);
        }
        return new DownloadException(DownloadException.Kind.OTHER,
                "A conexão caiu no meio do download. O que já foi baixado fica guardado.", e, url);
    }
}
