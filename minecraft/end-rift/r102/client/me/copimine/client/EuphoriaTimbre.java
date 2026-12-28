package me.copimine.client;

/** A gentle odd-harmonic lift. No pitch shifting, resampling, clipping or cross-frame voice buffer. */
final class EuphoriaTimbre {
    private EuphoriaTimbre() {}
    static short[] process(short[] input) {
        short[] output = new short[input.length];
        for (int i = 0; i < input.length; i++) {
            double x = input[i] / 32768.0;
            output[i] = (short) Math.clamp(Math.round(32768.0 * x * (1.0 + 0.10 * (1.0 - x * x))), -32768L, 32767L);
        }
        return output;
    }
}
