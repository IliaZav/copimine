package me.copimine.fabric.event;

import me.copimine.fabric.RiftSounds;
import net.minecraft.sounds.SoundEvent;

final class SceneScore {
    static final SoundEvent TRANSITION = SoundEvent.createVariableRangeEvent(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("copimine","end_rift/r10_transition"));
    // Let EventMusicClient crossfade the old instance. A STOP frame would
    // remove it before the incoming track got its first sample.
    static SoundEvent advance(RiftService service, SealSceneDirector director, SoundEvent current) {
        if (director.running() && current == TRANSITION && director.age() >= 538) {
            EventMusicServer.onPlayMusic(service, RiftSounds.BOSS_LAST_SEAL);
            return RiftSounds.BOSS_LAST_SEAL;
        }
        return current;
    }
}
