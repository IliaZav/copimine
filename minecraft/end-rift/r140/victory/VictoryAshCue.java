package me.copimine.fabric.event;

import me.copimine.fabric.SealVictoryTimeline;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** One existing audience-scoped cinematic cue; no new soundtrack and no damage or terrain explosion. */
final class VictoryAshCue {
    private VictoryAshCue(){}
    static SoundEvent sound(Object cue,SoundEvent old){
        return cue==SealVictoryTimeline.Cue.CLOSE?SoundEvents.GENERIC_EXPLODE.value():RiftEffects.victorySound(cue,old);
    }
}
