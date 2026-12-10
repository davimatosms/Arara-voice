package br.arara.core;

import com.sun.jna.Native;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Windows x64 em CPU sem AVX2 (Core i7 de 2ª/3ª geração, por exemplo): o whisper-jni.dll que vem no jar usa AVX2 e o
 * processo morre com EXCEPTION_ILLEGAL_INSTRUCTION, que Java não captura. Como em {@link Gpu}, um marcador no disco
 * vale como "travou aqui": escrito antes de carregar a biblioteca e abrir o modelo, apagado quando deu certo. Se ele
 * sobrou na partida seguinte, o Arara passa a usar a biblioteca genérica (sem AVX/AVX2/FMA/F16C) e lembra a escolha.
 */
final class CpuFallback {
    static final String MARKER = "whisper-nativo-em-teste";
    static final String GENERIC = "whisper-generico";
    /** Onde o build coloca a biblioteca genérica dentro do jar (ver whisper-generico.yml e a propriedade whisperGenerico). */
    static final String GENERIC_RESOURCE = "/win-amd64-generico/whisper-jni.dll";

    static final String UNSUPPORTED = "Este processador não tem as instruções AVX2, que o motor de voz padrão exige, "
            + "e esta versão do Arara ainda não traz o motor para processadores mais antigos. "
            + "Nada foi perdido: avise o projeto em github.com/davimatosms/Arara-voice/issues e informe o modelo do seu processador.";

    enum Mode { NORMAL, GENERIC }

    private CpuFallback() {}

    private interface Kernel32 extends StdCallLibrary {
        boolean IsProcessorFeaturePresent(int feature);
    }

    /** PF_AVX2_INSTRUCTIONS_AVAILABLE = 40. Em caso de dúvida (falha ao consultar), assume que tem. */
    static boolean hasAvx2() {
        try {
            return Native.load("kernel32", Kernel32.class).IsProcessorFeaturePresent(40);
        } catch (Throwable t) {
            return true;
        }
    }

    static boolean windowsX64() {
        return System.getProperty("os.name", "").toLowerCase().contains("win")
                && System.getProperty("os.arch", "").contains("64");
    }

    /**
     * Decide como carregar o motor nesta partida. Só Windows x64 (nos outros sistemas devolve NORMAL, sem marcador).
     * No modo NORMAL deixa o marcador escrito; quem carregar com sucesso chama {@link #loaded}.
     */
    static Mode begin(Path dir, boolean windowsX64, boolean avx2) {
        if (!windowsX64) return Mode.NORMAL;
        if (Files.exists(dir.resolve(GENERIC))) return Mode.GENERIC;
        boolean crashed = Files.exists(dir.resolve(MARKER));
        if (crashed || !avx2) {
            try {
                Files.writeString(dir.resolve(GENERIC), crashed ? "travou" : "sem-avx2");
                Files.deleteIfExists(dir.resolve(MARKER));
            } catch (IOException ignored) {
                // sem gravar, na próxima partida decide de novo pelo mesmo motivo
            }
            return Mode.GENERIC;
        }
        try {
            Files.writeString(dir.resolve(MARKER), "1");
        } catch (IOException ignored) {
            // sem o marcador só perde a proteção
        }
        return Mode.NORMAL;
    }

    /** A biblioteca carregou e o primeiro init passou. */
    static void loaded(Path dir) {
        try {
            Files.deleteIfExists(dir.resolve(MARKER));
        } catch (IOException ignored) {
            // na próxima partida cairia no genérico sem necessidade; é só mais lento
        }
    }

    /** Hoje a biblioteca genérica existe neste build? */
    static boolean genericAvailable() {
        return CpuFallback.class.getResource(GENERIC_RESOURCE) != null;
    }
}
