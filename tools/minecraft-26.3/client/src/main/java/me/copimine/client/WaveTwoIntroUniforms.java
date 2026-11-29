package me.copimine.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** One render-thread upload per frame for the continuous Wave 2 blend. */
public final class WaveTwoIntroUniforms {
    private static final ByteBuffer BUFFER = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
    private static volatile long age;

    private WaveTwoIntroUniforms() {}

    static void update(long waveAgeMillis) {
        age = waveAgeMillis;
    }

    public static ByteBuffer uniforms() {
        long frameAge = age;
        return BUFFER.clear().putFloat(WaveTwoCinematicTimeline.shaderStrength(frameAge))
                .putFloat(WaveTwoCinematicTimeline.darknessStrength(frameAge))
                .putLong(0L).flip();
    }
}
