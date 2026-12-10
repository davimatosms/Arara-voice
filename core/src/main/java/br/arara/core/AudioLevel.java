package br.arara.core;

/**
 * Normalização de volume: sobe o ganho de trechos baixos antes de ir para o Whisper ou o Parakeet. Gravação baixa
 * erra mais palavras e faz o Whisper alucinar no silêncio. Só aumenta (trecho alto passa intacto), nunca estoura
 * (o pico vai no máximo ao alvo) e não amplifica silêncio ou ruído de fundo.
 */
final class AudioLevel {
    /** Pico alvo: -3 dBFS. */
    static final double TARGET_PEAK = 32767 * Math.pow(10, -3 / 20.0);
    /** Ganho máximo: +20 dB (10x), para não transformar ruído em barulho. */
    static final double MAX_GAIN = 10;
    /** Pico abaixo disto (cerca de -50 dBFS) é silêncio ou ruído: fica como está. */
    static final int SILENCE_PEAK = 100;
    /** Ganho abaixo disto (cerca de 1 dB) não vale mexer no áudio. */
    static final double MIN_GAIN = 1.12;

    private AudioLevel() {}

    /** Ganho que {@link #normalize} aplicaria ao trecho; 1 se ele ficaria como está. */
    static double gain(short[] pcm) {
        int peak = 0;
        for (short s : pcm) peak = Math.max(peak, Math.abs((int) s));
        if (peak < SILENCE_PEAK) return 1;
        double g = Math.min(MAX_GAIN, TARGET_PEAK / peak);
        return g < MIN_GAIN ? 1 : g;
    }

    /** Devolve o trecho com o ganho aplicado (cópia) ou o próprio array quando não há o que mudar. */
    static short[] normalize(short[] pcm) {
        double g = gain(pcm);
        if (g == 1) return pcm;
        short[] out = new short[pcm.length];
        for (int i = 0; i < pcm.length; i++) {
            out[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(pcm[i] * g)));
        }
        return out;
    }
}
