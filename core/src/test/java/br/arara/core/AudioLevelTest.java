package br.arara.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.List;
import java.util.ArrayList;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AudioLevelTest {
    @TempDir
    Path dir;

    static short[] sine(int amplitude, int n) {
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) Math.round(amplitude * Math.sin(i * 0.05));
        return s;
    }

    static int peak(short[] pcm) {
        int p = 0;
        for (short s : pcm) p = Math.max(p, Math.abs((int) s));
        return p;
    }

    @Test
    void quietSignalIsBoostedToTarget() {
        short[] out = AudioLevel.normalize(sine(3000, 16000)); // -20 dBFS: ganho de ~18 dB, abaixo do teto
        assertEquals(AudioLevel.TARGET_PEAK, peak(out), 2);
    }

    @Test
    void loudSignalIsUntouchedAndNeverClips() {
        short[] loud = sine(28000, 16000); // acima do alvo: não atenua
        assertSame(loud, AudioLevel.normalize(loud));
        short[] full = {32767, -32768, 100, -100};
        assertArrayEquals(full, AudioLevel.normalize(full));
        for (int amp : new int[] {200, 1000, 5000, 20000}) {
            assertTrue(peak(AudioLevel.normalize(sine(amp, 8000))) <= AudioLevel.TARGET_PEAK + 2, "pico passou do alvo: " + amp);
        }
    }

    @Test
    void silenceAndNoiseFloorAreNotAmplified() {
        short[] zeros = new short[16000];
        assertSame(zeros, AudioLevel.normalize(zeros));
        short[] hiss = sine(AudioLevel.SILENCE_PEAK - 1, 16000);
        assertSame(hiss, AudioLevel.normalize(hiss));
        assertEquals(1, AudioLevel.gain(new short[0]));
    }

    @Test
    void gainIsCappedAt20dB() {
        short[] quiet = sine(150, 16000); // pediria ~46 dB; só sobe 20
        short[] out = AudioLevel.normalize(quiet);
        assertEquals(150 * AudioLevel.MAX_GAIN, peak(out), 2);
        assertEquals(AudioLevel.MAX_GAIN, AudioLevel.gain(quiet));
    }

    @Test
    void doesNotChangeTheInputArray() {
        short[] in = sine(1000, 100);
        short[] copy = in.clone();
        AudioLevel.normalize(in);
        assertArrayEquals(copy, in);
    }

    /** O engine só normaliza com a opção ligada, e o transcritor recebe o áudio já com ganho. */
    @Test
    void engineAppliesItOnlyWhenEnabled() throws Exception {
        for (boolean on : new boolean[] {true, false}) {
            AtomicInteger heard = new AtomicInteger();
            Transcriber t = pcm -> {
                heard.set(peak(pcm));
                return "oi";
            };
            DefaultDictationEngineTest.FakeMic mic = new DefaultDictationEngineTest.FakeMic();
            DefaultDictationEngine e = new DefaultDictationEngine(new JsonlHistoryStore(dir.resolve("h" + on + ".jsonl")),
                    new JsonDictionaryStore(dir.resolve("d" + on + ".json")), t, mic, text -> {});
            e.setNormalizeVolume(() -> on);
            List<DictationState> states = new ArrayList<>();
            java.util.concurrent.BlockingQueue<DictationState> q = new java.util.concurrent.LinkedBlockingQueue<>();
            e.addListener(new DictationListener() {
                @Override
                public void onState(DictationState s) {
                    q.add(s);
                }
            });
            e.toggle();
            q.poll(5, TimeUnit.SECONDS);
            for (int i = 0; i < 4; i++) mic.push(VadTest.SPEECH);
            int original = peak(VadTest.SPEECH);
            e.toggle();
            DictationState s;
            do s = q.poll(5, TimeUnit.SECONDS); while (s != DictationState.PASTED && s != null);
            if (on) assertEquals(AudioLevel.TARGET_PEAK, heard.get(), 2);
            else assertEquals(original, heard.get());
        }
    }
}
