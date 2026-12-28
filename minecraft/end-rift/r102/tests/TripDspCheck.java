package me.copimine.client;

import java.util.*;
import me.copimine.fabric.Protocol;

/** Exercises all 12 TripVisuals shaders/scales/tints and all 12 TripVoicechatPlugin PCM DSP filters headless. */
public final class TripDspCheck {
    private static final String[] ALL_12 = {
        "FETA", "KOLA", "GIRION", "SBP", "SOS", "DRUN",
        "CHUPS", "BORSHEVIK", "ASHVEIL", "SOULFIRE", "VOIDTEAR", "ZHUZEVO"
    };

    public static void main(String[] args) throws Exception {
        short[] sine = new short[960];
        for (int i = 0; i < sine.length; i++) {
            sine[i] = (short) Math.round(Math.sin(i * 2.0 * Math.PI * 440.0 / 48000.0) * 14000.0);
        }
        Set<String> effects = new HashSet<>();
        Class<?> dspCls = Class.forName("me.copimine.client.TripVoicechatPlugin$SpeakerDsp");
        var ctor = dspCls.getDeclaredConstructor();
        ctor.setAccessible(true);
        var proc = TripVoicechatPlugin.class.getDeclaredMethod("processFrame", short[].class, String.class, dspCls);
        proc.setAccessible(true);

        for (int i = 0; i < ALL_12.length; i++) {
            String mode = ALL_12[i];
            UUID uid = new UUID(100L + i, 200L + i);
            int eid = 500 + i;
            TripVisuals.accept(new Protocol.TripVisual(eid, uid, mode, 200));
            var fx = TripVisuals.localEffect(eid, uid);
            if (fx == null) throw new AssertionError("Missing post_effect for " + mode);
            effects.add(fx.toString());
            float sc = TripVisuals.scale(eid);
            if (!Float.isFinite(sc) || sc < 0.3f || sc > 2.5f) throw new AssertionError("Bad scale for " + mode + ": " + sc);
            if ("SBP".equals(mode)) {
                if (TripVisuals.tint(eid) != 0 || TripVisuals.scale(eid) != 1.0f || TripVisuals.texture(eid) != null) throw new AssertionError("Euphoria changed the player silhouette");
            } else if (TripVisuals.tint(eid) == 0) throw new AssertionError("Missing tint for " + mode);

            Object dsp = ctor.newInstance();
            short[] out = (short[]) proc.invoke(null, sine, mode, dsp);
            if (out == null || out.length != sine.length) throw new AssertionError("Bad PCM len for " + mode);
            long energy = 0;
            for (short s : out) energy += Math.abs((long) s);
            if (energy < 10_000L) throw new AssertionError("Silent DSP output for " + mode + ": " + energy);
        }
        if (effects.size() != 12) throw new AssertionError("Expected 12 distinct post_effects, got " + effects.size() + ": " + effects);
        TripVisuals.clear();
        System.out.println("TRIP_DSP_CHECK PASS shaders=" + effects.size() + " voiceFilters=" + ALL_12.length + " clientLaunched=false");
    }
}
