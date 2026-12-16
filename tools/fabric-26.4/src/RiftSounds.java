package me.copimine.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** Original streamed score. Every track is independent and stoppable. */
public final class RiftSounds {
    public static final SoundEvent WAVE_1=event("wave_1");
    public static final SoundEvent WAVE_2=event("wave_2");
    public static final SoundEvent WAVE_3=event("wave_3");
    public static final SoundEvent WAVE_4=event("wave_4");
    public static final SoundEvent WAVE_5=event("wave_5");
    public static final SoundEvent WAVE_6=event("wave_6_ram");
    public static final SoundEvent WAVE_7=event("wave_7");
    public static final SoundEvent INTERMISSION_1=event("intermission_1");
    public static final SoundEvent INTERMISSION_2=event("intermission_2");
    public static final SoundEvent INTERMISSION_3=event("intermission_3");
    public static final SoundEvent INTERMISSION_4=event("intermission_4");
    public static final SoundEvent INTERMISSION_5=event("intermission_5");
    public static final SoundEvent INTERMISSION_6=event("intermission_6");
    public static final SoundEvent BOSS_CINEMATIC=event("boss_cinematic");
    public static final SoundEvent BOSS_AWAKENING=event("boss_awakening");
    public static final SoundEvent BOSS_RIFT=event("boss_rift");
    public static final SoundEvent BOSS_OVERLOAD=event("boss_overload");
    public static final SoundEvent BOSS_LAST_SEAL=event("boss_last_seal");
    public static final SoundEvent BOSS_FINISH=event("boss_finish");
    public static final SoundEvent VICTORY=event("victory");
    public static final SoundEvent RITUAL_WAIT=event("ritual_wait");

    private static SoundEvent event(String name){
        var id=Identifier.fromNamespaceAndPath("copimine","end_rift/"+name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT,id,SoundEvent.createVariableRangeEvent(id));
    }
    public static void register(){}
}