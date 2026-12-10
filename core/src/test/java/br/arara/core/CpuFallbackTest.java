package br.arara.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CpuFallbackTest {
    @Test
    void partidaNormalEscreveMarcadorEFimApaga(@TempDir Path dir) {
        assertEquals(CpuFallback.Mode.NORMAL, CpuFallback.begin(dir, true, true));
        assertTrue(Files.exists(dir.resolve(CpuFallback.MARKER)));
        CpuFallback.loaded(dir);
        assertFalse(Files.exists(dir.resolve(CpuFallback.MARKER)));
        assertFalse(Files.exists(dir.resolve(CpuFallback.GENERIC)));
        assertEquals(CpuFallback.Mode.NORMAL, CpuFallback.begin(dir, true, true)); // continua normal
    }

    @Test
    void marcadorSobradoMudaParaGenericoELembra(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve(CpuFallback.MARKER), "1");
        assertEquals(CpuFallback.Mode.GENERIC, CpuFallback.begin(dir, true, true));
        assertFalse(Files.exists(dir.resolve(CpuFallback.MARKER)));
        assertTrue(Files.exists(dir.resolve(CpuFallback.GENERIC)));
        assertEquals(CpuFallback.Mode.GENERIC, CpuFallback.begin(dir, true, true)); // lembrado
        assertFalse(Files.exists(dir.resolve(CpuFallback.MARKER))); // genérico não escreve marcador
    }

    @Test
    void semAvx2VaiDiretoParaGenerico(@TempDir Path dir) {
        assertEquals(CpuFallback.Mode.GENERIC, CpuFallback.begin(dir, true, false));
        assertTrue(Files.exists(dir.resolve(CpuFallback.GENERIC)));
        assertFalse(Files.exists(dir.resolve(CpuFallback.MARKER)));
    }

    @Test
    void foraDoWindowsNadaMuda(@TempDir Path dir) throws Exception {
        assertEquals(CpuFallback.Mode.NORMAL, CpuFallback.begin(dir, false, false));
        Files.writeString(dir.resolve(CpuFallback.MARKER), "1");
        assertEquals(CpuFallback.Mode.NORMAL, CpuFallback.begin(dir, false, true));
        assertFalse(Files.exists(dir.resolve(CpuFallback.GENERIC)));
    }

    @Test
    void mensagemSemMotorGenericoEhAmigavel() {
        assertTrue(CpuFallback.UNSUPPORTED.contains("AVX2"));
    }
}
