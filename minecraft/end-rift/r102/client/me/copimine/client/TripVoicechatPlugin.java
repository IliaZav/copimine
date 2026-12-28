package me.copimine.client;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Real-time Simple Voice Chat PCM DSP effects for all 12 elixirs (48 kHz mono 16-bit PCM):
 * - Chipmunk helium, Abyssal titan bass, Dalek 8-bit robot ring-mod, underwater jelly wobble,
 *   cathedral slapback echo, subtle harmonic warmth, drunk pitch rollercoaster, ghostly chorus,
 *   crackling fire demon, alien reverse-time glitch, fizzy bubble vibrato, and swamp frog croak!
 */
public final class TripVoicechatPlugin implements VoicechatPlugin {
    private static final float SAMPLE_RATE = 48000f;
    private static final int ECHO_BUF_LEN = 24000; // 500ms at 48 kHz

    private static final class SpeakerDsp {
        final short[] ring = new short[ECHO_BUF_LEN];
        int writeIdx = 0;
        double phase = 0.0;
        float lpState = 0.0f;
        float hpPrevIn = 0.0f;
        float hpPrevOut = 0.0f;
        String mode="";long lastUsedMs = System.currentTimeMillis();
    }

    private static final Map<UUID, SpeakerDsp> SPEAKERS = new ConcurrentHashMap<>();

    @Override
    public String getPluginId() {
        return "copimine_trip_voice";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registerIncoming(registration, () -> {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            return player == null ? null : player.getUUID();
        });
    }

    /** Local listener only. Remote players keep hearing the consumer's ordinary voice. */
    static void registerIncoming(EventRegistration registration, java.util.function.Supplier<UUID> localPlayer) {
        TripVisuals.onFinish(who->{if(who==null)SPEAKERS.clear();else SPEAKERS.remove(who);});
        registration.registerEvent(ClientReceiveSoundEvent.EntitySound.class, event -> {
            UUID speaker = event.getEntityId();
            UUID listener = localPlayer.get();
            if (listener == null || speaker == null) return;
            String mode = TripVisuals.modeFor(speaker);
            boolean euphoria = !listener.equals(speaker) && "SBP".equals(TripVisuals.modeFor(listener));
            // Other elixirs retain their original per-speaker transforms. СБП is deliberately not transmitted.
            if (mode.equals("SBP")) mode = "";
            if (mode.isEmpty()) SPEAKERS.remove(speaker);
            if (mode.isEmpty() && !euphoria) return;
            short[] raw = event.getRawAudio();
            if (raw == null || raw.length == 0) return;
            short[] out = raw;
            if (!mode.isEmpty()) {
                String currentMode=mode;SpeakerDsp dsp=SPEAKERS.compute(speaker,(id,old)->{if(old!=null&&old.mode.equals(currentMode))return old;var d=new SpeakerDsp();d.mode=currentMode;return d;});
                dsp.lastUsedMs = System.currentTimeMillis();
                if (SPEAKERS.size() > 64) {
                    long cutoff = dsp.lastUsedMs - 30_000L;
                    SPEAKERS.entrySet().removeIf(entry -> entry.getValue().lastUsedMs < cutoff);
                }
                out = blend(raw,processFrame(raw,mode,dsp),TripVisuals.dspDepth(speaker));
            }
            // Stateless harmonic colouring has no residual audio on disconnect, expiry or level change.
            event.setRawAudio(euphoria ? blend(out,EuphoriaTimbre.process(out),TripVisuals.dspDepth(listener)) : out);
        });
    }

    static short[] blend(short[] dry,short[] fx,float value){if(Math.abs(value-1f)<.001f)return fx;if(value<=0)return dry;short[] m=new short[dry.length];for(int i=0;i<m.length;i++)m[i]=(short)Math.clamp(Math.round(dry[i]+(fx[i]-dry[i])*value),-32768,32767);return m;}
    static short[] processFrame(short[] in, String mode, SpeakerDsp dsp) {
        return switch (mode) {
            case "FETA", "TINY" -> resample(in, 1.56f); // Squeaky helium chipmunk!
            case "SOS", "GIANT" -> bassBoost(resample(in, 0.58f), dsp, 0.45f); // Giant booming bass demon!
            case "KOLA" -> tremolo(resample(in, 1.24f), dsp, 16.0, 0.52); // Fizzy bubbling chirp!
            case "GIRION" -> underwaterWobble(in, dsp); // Underwater jelly wobble!
            case "SBP" -> in; // A listener-local effect; never colour the remote consumer as a speaker.
            case "DRUN", "RAINBOW" -> {
                float p = 1.06f + 0.38f * (float) Math.sin(dsp.phase * 2.6);
                dsp.phase += in.length / SAMPLE_RATE;
                yield resample(in, Math.clamp(p, 0.65f, 1.52f)); // Drunk siren pitch rollercoaster!
            }
            case "CHUPS" -> robotBitcrush(resample(in, 1.22f), dsp, 58.0); // 8-bit Dalek robot!
            case "BORSHEVIK" -> cathedralEcho(in, dsp, 7680, 14400, 0.48f, 0.28f); // Deep forest cathedral echo!
            case "ASHVEIL", "ASH" -> crackleDemon(resample(in, 0.72f), dsp); // Crackling Nether ember whisper!
            case "SOULFIRE", "SOUL" -> ghostChoir(in, dsp); // Ethereal dual-detuned astral choir!
            case "VOIDTEAR", "VOID" -> reverseAlien(resample(in, 0.88f)); // Alien backwards-speech glitch!
            case "ZHUZEVO" -> tremolo(resample(in, 0.76f), dsp, 11.5, 0.62); // Croaky swamp frog burp!
            default -> in;
        };
    }

    static short[] resample(short[] in, float pitch) {
        if (in == null || in.length == 0 || Math.abs(pitch - 1.0f) < 0.01f) return in;
        int n = in.length;
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            double src = (i * (double) pitch) % n;
            int idx = (int) src;
            int next = (idx + 1) % n;
            double frac = src - idx;
            double sample = in[idx] * (1.0 - frac) + in[next] * frac;
            out[i] = clamp16(sample);
        }
        return out;
    }

    private static short[] tremolo(short[] in, SpeakerDsp dsp, double hz, double depth) {
        short[] out = new short[in.length];
        double step = 2.0 * Math.PI * hz / SAMPLE_RATE;
        for (int i = 0; i < in.length; i++) {
            double env = (1.0 - depth) + depth * (0.5 + 0.5 * Math.sin(dsp.phase));
            dsp.phase += step;
            out[i] = clamp16(in[i] * env);
        }
        dsp.phase %= (Math.PI * 200.0);
        return out;
    }

    private static short[] robotBitcrush(short[] in, SpeakerDsp dsp, double modHz) {
        short[] out = new short[in.length];
        double step = 2.0 * Math.PI * modHz / SAMPLE_RATE;
        for (int i = 0; i < in.length; i++) {
            double car = Math.sin(dsp.phase);
            dsp.phase += step;
            double ring = in[i] * (0.35 + 0.65 * car);
            // 7-bit retro quantization for crisp 8-bit robot texture
            double crushed = Math.round(ring / 512.0) * 512.0;
            out[i] = clamp16(crushed * 1.15);
        }
        dsp.phase %= (Math.PI * 200.0);
        return out;
    }

    private static short[] underwaterWobble(short[] in, SpeakerDsp dsp) {
        float pitch = 0.92f + 0.14f * (float) Math.sin(dsp.phase * 4.2);
        dsp.phase += in.length / SAMPLE_RATE;
        short[] res = resample(in, pitch);
        short[] out = new short[res.length];
        float alpha = 0.22f; // low-pass muffled underwater filter
        for (int i = 0; i < res.length; i++) {
            dsp.lpState += alpha * (res[i] - dsp.lpState);
            out[i] = clamp16(dsp.lpState * 1.18);
        }
        return out;
    }

    private static short[] bassBoost(short[] in, SpeakerDsp dsp, float mix) {
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            dsp.lpState += 0.14f * (in[i] - dsp.lpState);
            out[i] = clamp16(in[i] * (1.0 - mix * 0.2) + dsp.lpState * (mix * 1.4));
        }
        return out;
    }

    private static short[] megaphone(short[] in, SpeakerDsp dsp) {
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            // High-pass to strip mud, then soft-clip overdrive for vintage radio punch!
            float x = in[i];
            float hp = 0.88f * (dsp.hpPrevOut + x - dsp.hpPrevIn);
            dsp.hpPrevIn = x;
            dsp.hpPrevOut = hp;
            double driven = Math.tanh(hp / 7500.0) * 19500.0;
            out[i] = clamp16(driven);
        }
        return out;
    }

    private static short[] cathedralEcho(short[] in, SpeakerDsp dsp, int d1, int d2, float g1, float g2) {
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            int i1 = Math.floorMod(dsp.writeIdx - d1, ECHO_BUF_LEN);
            int i2 = Math.floorMod(dsp.writeIdx - d2, ECHO_BUF_LEN);
            double wet = in[i] + dsp.ring[i1] * g1 + dsp.ring[i2] * g2;
            short s = clamp16(wet);
            dsp.ring[dsp.writeIdx] = clamp16(in[i] + dsp.ring[i1] * 0.36);
            dsp.writeIdx = (dsp.writeIdx + 1) % ECHO_BUF_LEN;
            out[i] = s;
        }
        return out;
    }

    private static short[] crackleDemon(short[] in, SpeakerDsp dsp) {
        short[] echoed = cathedralEcho(in, dsp, 4200, 8400, 0.32f, 0.16f);
        for (int i = 0; i < echoed.length; i++) {
            double v = Math.tanh(echoed[i] / 9000.0) * 22000.0;
            echoed[i] = clamp16(v);
        }
        return echoed;
    }

    private static short[] ghostChoir(short[] in, SpeakerDsp dsp) {
        short[] high = resample(in, 1.24f);
        short[] low = resample(in, 0.82f);
        short[] mix = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            mix[i] = clamp16(in[i] * 0.48 + high[i] * 0.34 + low[i] * 0.34);
        }
        return cathedralEcho(mix, dsp, 6200, 12800, 0.42f, 0.25f);
    }

    private static short[] reverseAlien(short[] in) {
        int n = in.length;
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            // Smooth Hann-like edge taper on first/last 24 samples so reversed chunks never click!
            float taper = 1.0f;
            if (i < 24) taper = i / 24.0f;
            else if (i > n - 25) taper = (n - 1 - i) / 24.0f;
            out[i] = clamp16(in[n - 1 - i] * taper);
        }
        return out;
    }

    private static short clamp16(double v) {
        return (short) Math.max(-32768L, Math.min(32767L, Math.round(v)));
    }
}
