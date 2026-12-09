package br.arara.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DownloadsTest {
    static final byte[] DATA = new byte[200_000];
    static {
        for (int i = 0; i < DATA.length; i++) DATA[i] = (byte) (i * 31);
    }
    static final Downloads.Config FAST = new Downloads.Config(Duration.ofSeconds(2), Duration.ofMillis(600), 2, Duration.ofMillis(20));

    @TempDir
    Path dir;
    HttpServer server;
    final AtomicInteger requests = new AtomicInteger();
    volatile String lastRange;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    URI serve(String path, com.sun.net.httpserver.HttpHandler h) {
        server.createContext(path, h);
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
    }

    static String sha(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    @Test
    void resumesWith206() throws Exception {
        URI url = serve("/m", ex -> {
            requests.incrementAndGet();
            lastRange = ex.getRequestHeaders().getFirst("Range");
            int from = lastRange == null ? 0 : Integer.parseInt(lastRange.replaceAll("\\D", ""));
            if (from > 0) ex.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + (DATA.length - 1) + "/" + DATA.length);
            ex.sendResponseHeaders(from > 0 ? 206 : 200, DATA.length - from);
            ex.getResponseBody().write(DATA, from, DATA.length - from);
            ex.close();
        });
        Path target = dir.resolve("m.bin");
        Files.write(dir.resolve("m.bin.part"), Arrays.copyOf(DATA, 1234));
        assertTrue(Downloads.download(url, sha(DATA), target, (d, t) -> {}, () -> false, FAST));
        assertEquals("bytes=1234-", lastRange);
        assertArrayEquals(DATA, Files.readAllBytes(target));
    }

    @Test
    void restartsCleanWhenServerIgnoresRange() throws Exception {
        URI url = serve("/m", ex -> {
            lastRange = ex.getRequestHeaders().getFirst("Range");
            ex.sendResponseHeaders(200, DATA.length);
            ex.getResponseBody().write(DATA);
            ex.close();
        });
        Path target = dir.resolve("m.bin");
        Files.write(dir.resolve("m.bin.part"), new byte[] {9, 9, 9, 9}); // lixo que não pode sobrar
        assertTrue(Downloads.download(url, sha(DATA), target, (d, t) -> {}, () -> false, FAST));
        assertEquals("bytes=4-", lastRange);
        assertArrayEquals(DATA, Files.readAllBytes(target));
    }

    @Test
    void stallAbortsWithClearErrorAndKeepsPart() throws Exception {
        URI url = serve("/m", ex -> {
            ex.sendResponseHeaders(200, DATA.length);
            ex.getResponseBody().write(DATA, 0, 50_000);
            ex.getResponseBody().flush();
            try {
                Thread.sleep(5_000); // trava
            } catch (InterruptedException ignored) {
                // fim do teste
            }
            ex.close();
        });
        Path target = dir.resolve("m.bin");
        Downloads.Config noRetry = new Downloads.Config(Duration.ofSeconds(2), Duration.ofMillis(400), 0, Duration.ofMillis(10));
        long t0 = System.nanoTime();
        DownloadException e = assertThrows(DownloadException.class,
                () -> Downloads.download(url, sha(DATA), target, (d, t) -> {}, () -> false, noRetry));
        assertTrue(Duration.ofNanos(System.nanoTime() - t0).toSeconds() < 4, "não pode ficar pendurado");
        assertEquals(DownloadException.Kind.STALL, e.kind());
        assertTrue(e.getMessage().contains("travou"));
        assertEquals(50_000, Files.size(dir.resolve("m.bin.part")), "guarda o que baixou");
        assertTrue(DownloadException.diagnostic(e).contains("127.0.0.1"));
    }

    @Test
    void retriesAfterDropAndResumes() throws Exception {
        URI url = serve("/m", ex -> {
            String range = ex.getRequestHeaders().getFirst("Range");
            int from = range == null ? 0 : Integer.parseInt(range.replaceAll("\\D", ""));
            if (requests.incrementAndGet() == 1) { // 1ª vez: anuncia tudo e fecha no meio
                ex.sendResponseHeaders(200, DATA.length);
                ex.getResponseBody().write(DATA, 0, 70_000);
                ex.getResponseBody().flush();
                ex.close();
                return;
            }
            ex.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + (DATA.length - 1) + "/" + DATA.length);
            ex.sendResponseHeaders(206, DATA.length - from);
            ex.getResponseBody().write(DATA, from, DATA.length - from);
            ex.close();
        });
        Path target = dir.resolve("m.bin");
        assertTrue(Downloads.download(url, sha(DATA), target, (d, t) -> {}, () -> false, FAST));
        assertEquals(2, requests.get());
        assertArrayEquals(DATA, Files.readAllBytes(target));
    }

    @Test
    void checksumMismatchDeletesPart() throws Exception {
        URI url = serve("/m", ex -> {
            ex.sendResponseHeaders(200, DATA.length);
            ex.getResponseBody().write(DATA);
            ex.close();
        });
        Path target = dir.resolve("m.bin");
        assertThrows(WhisperTranscriber.ChecksumMismatch.class,
                () -> Downloads.download(url, "00", target, (d, t) -> {}, () -> false, FAST));
        assertFalse(Files.exists(dir.resolve("m.bin.part")));
        assertFalse(Files.exists(target));
    }

    @Test
    void http404IsNotRetried() throws Exception {
        URI url = serve("/m", ex -> {
            requests.incrementAndGet();
            ex.sendResponseHeaders(404, -1);
            ex.close();
        });
        DownloadException e = assertThrows(DownloadException.class,
                () -> Downloads.download(url, "00", dir.resolve("m.bin"), (d, t) -> {}, () -> false, FAST));
        assertEquals(DownloadException.Kind.HTTP, e.kind());
        assertEquals(1, requests.get());
    }

    @Test
    void classifiesDnsAndTls() {
        URI u = URI.create("https://exemplo.invalid/x");
        assertEquals(DownloadException.Kind.DNS,
                Downloads.classify(new IOException("x", new java.net.UnknownHostException("exemplo.invalid")), u, false).kind());
        assertEquals(DownloadException.Kind.TLS,
                Downloads.classify(new javax.net.ssl.SSLHandshakeException("PKIX path building failed"), u, false).kind());
        assertEquals(DownloadException.Kind.NO_CONNECTION,
                Downloads.classify(new java.net.ConnectException(), u, false).kind());
        assertEquals(DownloadException.Kind.DISK_FULL,
                Downloads.classify(new IOException("No space left on device"), u, false, true).kind());
    }
}
