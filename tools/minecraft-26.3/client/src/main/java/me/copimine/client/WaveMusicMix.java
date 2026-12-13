package me.copimine.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** Refresh existing music sources on fade steps; no play/stop or settings mutation. */
public final class WaveMusicMix {
    private static volatile SoundInstance score;
    private static boolean intro;
    private static int grace;

    public static void started(SoundInstance sound) {
        if (sound == null || sound.getSource() != SoundSource.MUSIC) return;
        var id = sound.getIdentifier();
        if (id != null && ((id.getNamespace().equals("copimine") && id.getPath().startsWith("end_rift/"))
                || (id.getNamespace().equals("copimineclient") && id.getPath().equals("score/dungeon")))) {
            score = sound;
        }
    }

    public static boolean scoreActive() {
        return score != null || intro || grace > 0;
    }

    private static volatile float factor = 1;
    private static Object world;
    private static int ticks;
    private WaveMusicMix() { }
    public static float factor() { return factor; }

    public static void tick(Minecraft client, long now) {
        if (client == null || client.level == null || client.player == null || client.player.isDeadOrDying()) {
            score = null;
            grace = 0;
            intro = false;
        } else {
            var visual = ClientBridgeProtocol.endEventPlayerVisuals()
                    .visualState(client.level.dimension().identifier().getPath(), now);
            intro = visual != null && visual.kind() == EndEventPlayerVisualManager.Kind.HUNT
                    && now - visual.startedAtMillis() < WaveTwoCinematicTimeline.INTRO_MILLIS;
            SoundInstance current = score;
            if (current != null && !client.getSoundManager().isActive(current) && current == score) score = null;
            // Keep vanilla out of small scheduling gaps between server loop packets.
            grace = score != null || intro ? 25 : Math.max(0, grace - 1);
        }
        if (client == null) { factor = 1; world = null; ticks = 0; return; }
        boolean changedWorld = world != client.level;
        world = client.level;
        boolean fog = !changedWorld && client.level != null && client.player != null && !client.player.isDeadOrDying()
                && ClientBridgeProtocol.endEventBlackFogEndBlocks(
                client.level.dimension().identifier().getPath(), now) > 0;
        float previous = factor;
        factor = changedWorld || client.level == null || client.player == null || client.player.isDeadOrDying()
                ? 1 : WaveMusicMixPolicy.advance(previous, fog);
        // Refresh the music category; SoundEngine reuses the instance volume hook.
        // The mixin filters exact wave_5 MUSIC instances. No option is changed or track restarted.
        if (factor != previous && (++ticks % 4 == 0 || factor == 1 || factor == .30F))
            client.getSoundManager().refreshCategoryVolume(SoundSource.MUSIC);
    }
}
