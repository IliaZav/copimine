package me.copimine.client;

import java.util.concurrent.atomic.AtomicBoolean;
import me.copimine.fabric.event.EventMusicWire;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * Client-side non-attenuated looping soundtrack player for End Rift waves and composer boss tracks.
 * Features smooth 2.5s (50-tick) equal-power crossfades between tracks and pauses vanilla music.
 */
public final class EventMusicClient {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static final int CROSSFADE_TICKS = 50;

    private static volatile LoopingTrack current;
    private static volatile LoopingTrack fadingOut;
    private static volatile String activePath = "";
    private static volatile long activeGen = 0L;

    private EventMusicClient() {}

    public static boolean isEventMusicPlaying() {
        LoopingTrack c = current;
        return c != null && !c.isStopped() && !activePath.isEmpty();
    }

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> stopAll(mc));
        ClientTickEvents.END_CLIENT_TICK.register(EventMusicClient::onClientTick);
        ClientPlayNetworking.registerGlobalReceiver(EventMusicWire.MusicFrame.ID, (payload, ctx) -> {
            Minecraft mc = ctx.client();
            mc.execute(() -> applyFrame(mc, payload));
        });
    }

    private static void applyFrame(Minecraft mc, EventMusicWire.MusicFrame frame) {
        if (mc == null || frame == null) return;
        if (!frame.playing() || frame.soundPath() == null || frame.soundPath().isBlank()) {
            fadeOutAll();
            return;
        }
        String path = frame.soundPath();
        float targetVol = Math.clamp(frame.volume() <= 0f ? 1.0f : frame.volume(), 0.05f, 1.5f);
        LoopingTrack cur = current;
        if (cur != null && !cur.isStopped() && path.equals(activePath) && frame.generation() == activeGen) {
            cur.setTargetVolume(targetVol);
            return;
        }
        // Crossfade smoothly from previous track to new track
        if (fadingOut != null && !fadingOut.isStopped()) {
            fadingOut.forceStop();
            try { mc.getSoundManager().stop(fadingOut); } catch (Throwable ignored) {}
        }
        if (cur != null && !cur.isStopped()) {
            cur.beginFadeOut(CROSSFADE_TICKS);
            fadingOut = cur;
        } else {
            fadingOut = null;
        }
        try {
            mc.getMusicManager().stopPlaying();
        } catch (Throwable ignored) {
        }
        Identifier soundId = Identifier.fromNamespaceAndPath("copimine", path);
        boolean shouldLoop = !path.endsWith("victory") && !path.endsWith("boss_finish");
        LoopingTrack next = new LoopingTrack(soundId, targetVol, cur != null ? CROSSFADE_TICKS : 16, shouldLoop);
        current = next;
        activePath = path;
        activeGen = frame.generation();
        try {
            mc.getSoundManager().play(next);
        } catch (Throwable ignored) {
        }
    }

    private static void fadeOutAll() {
        activePath = "";
        activeGen = 0L;
        if (current != null && !current.isStopped()) {
            current.beginFadeOut(30);
            if (fadingOut != null && !fadingOut.isStopped()) {
                fadingOut.forceStop();
            }
            fadingOut = current;
        }
        current = null;
    }

    private static void stopAll(Minecraft mc) {
        activePath = "";
        activeGen = 0L;
        if (current != null) {
            current.forceStop();
            if (mc != null) {
                try { mc.getSoundManager().stop(current); } catch (Throwable ignored) {}
            }
            current = null;
        }
        if (fadingOut != null) {
            fadingOut.forceStop();
            if (mc != null) {
                try { mc.getSoundManager().stop(fadingOut); } catch (Throwable ignored) {}
            }
            fadingOut = null;
        }
    }

    private static void onClientTick(Minecraft mc) {
        if (mc == null || mc.level == null) {
            if (current != null || fadingOut != null) stopAll(mc);
            return;
        }
        if (fadingOut != null && fadingOut.isStopped()) {
            fadingOut = null;
        }
        LoopingTrack cur = current;
        if (cur != null) {
            if (cur.isStopped()) {
                current = null;
                activePath = "";
            } else {
                // Keep vanilla background music silent while event soundtrack is active
                try {
                    mc.getMusicManager().stopPlaying();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static final class LoopingTrack extends AbstractTickableSoundInstance {
        private float targetVolume;
        private int fadeInTicks;
        private int fadeInAge;
        private int fadeOutTicks;
        private int fadeOutAge;
        private boolean fading;
        private float fadeOutStartVol = 1.0f;

        LoopingTrack(Identifier soundId, float targetVolume, int fadeInTicks, boolean shouldLoop) {
            super(SoundEvent.createVariableRangeEvent(soundId), SoundSource.MUSIC, RandomSource.create());
            this.targetVolume = targetVolume;
            this.fadeInTicks = Math.max(1, fadeInTicks);
            this.looping = shouldLoop;
            this.delay = 0;
            this.pitch = 1.0f;
            this.volume = 0.01f;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.x = 0.0;
            this.y = 0.0;
            this.z = 0.0;
        }

        void setTargetVolume(float v) {
            this.targetVolume = v;
        }

        void beginFadeOut(int ticks) {
            if (this.fading) return;
            this.fading = true;
            this.fadeOutTicks = Math.max(1, ticks);
            this.fadeOutAge = 0;
            this.fadeOutStartVol = Math.max(0.01f, this.volume);
        }

        void forceStop() {
            this.volume = 0.0f;
            this.stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (this.fading) {
                this.fadeOutAge++;
                float u = Math.clamp(this.fadeOutAge / (float) this.fadeOutTicks, 0.0f, 1.0f);
                // Equal-power cosine fade-out
                this.volume = this.fadeOutStartVol * (float) Math.cos(u * (Math.PI * 0.5));
                if (this.fadeOutAge >= this.fadeOutTicks || this.volume <= 0.002f) {
                    this.volume = 0.0f;
                    this.stop();
                }
                return;
            }
            if (this.fadeInAge < this.fadeInTicks) {
                this.fadeInAge++;
                float u = Math.clamp(this.fadeInAge / (float) this.fadeInTicks, 0.0f, 1.0f);
                // Equal-power sine fade-in
                this.volume = Math.max(0.01f, this.targetVolume * (float) Math.sin(u * (Math.PI * 0.5)));
            } else {
                this.volume = this.targetVolume;
            }
        }
    }
}
