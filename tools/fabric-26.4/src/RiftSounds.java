package me.copimine.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** Independent streamed score and native positional combat one-shots. */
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

    public static final SoundEvent RAM_WINDUP=siege("ram_windup",29);
    public static final SoundEvent RAM_HORN_IMPACT=siege("ram_horn_impact",24);
    public static final SoundEvent RAM_STOMP=siege("ram_stomp",33);
    public static final SoundEvent MORTAR_CHARGE=siege("mortar_charge",31);
    public static final SoundEvent MORTAR_FIRE=siege("mortar_fire",32);
    public static final SoundEvent BATTERY_CHARGE=siege("battery_charge",30);
    public static final SoundEvent BATTERY_FIRE=siege("battery_fire",30);
    public static final SoundEvent RAM_PLATE_BREAK=siege("ram_plate_break",24);

    private static SoundEvent siege(String cue,float radius){
        var id=Identifier.fromNamespaceAndPath("copimine","end_rift/abilities/w6_"+cue);
        return Registry.register(BuiltInRegistries.SOUND_EVENT,id,SoundEvent.createFixedRangeEvent(id,radius));
    }

    private static SoundEvent event(String name){
        var id=Identifier.fromNamespaceAndPath("copimine","end_rift/"+name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT,id,SoundEvent.createVariableRangeEvent(id));
    }
    public static void register(){}
}