package me.copimine.fabric.event;

import java.util.UUID;
import me.copimine.fabric.WaveFiveFogFrame;
import me.copimine.fabric.auth.AuthModule;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Materialization, combat presence, and physical fog exposure are separate predicates. */
public final class WaveFivePresence {
    private WaveFivePresence() {}

    // COMBAT still retains the full intro lead time before the fog warning.
    // The logical slots and all genuine kill credits remain owned by the encounter.
    public static boolean skipSettled(boolean settled,int cycle,byte stage,int left,int total) {
        return settled;
    }

    /** Called only after vanilla/auth/roster/world/region/mode checks. Never expands LIVE damage. */
    public static boolean activeFloor(ServerLevel world,ArenaConfig arena,Vec3 pos,
                                      WaveFiveReceipt receipt,int remaining) {
        if (WaveFiveShelterTerrain.inHazard(world,arena,pos)) return true;
        if (receipt==null || !(receipt.stage()==WaveFiveFogFrame.COMBAT && remaining>1
                || receipt.stage()==WaveFiveFogFrame.RECOVER)) return false;
        // Jumps, stairs, and low obstacles in the combat arena should not pause the pack.
        // Leave distant floors alone and retain the original walkable feet check before planning fog.
        return Double.isFinite(pos.y) && pos.y>=arena.y()-1.5 && pos.y<=arena.y()+4.0
                && arena.distanceSqr(pos.x,pos.z)<=arena.radius()*(double)arena.radius();
    }

    /** Throttled side-effect while the original empty-party pause is active.
     * Allocate only existing opening slots for an admitted, nearby Creative preview.
     * Spectators/outsiders cannot materialize the encounter, earn a kill, or advance time. */
    public static boolean empty(RiftService host,ServerLevel world,ArenaConfig arena,RunState state,
                                WaveFiveReceipt receipt,long tick,long emptySince) {
        boolean notify=emptySince<0 || (tick-emptySince)%80==0;
        if (!notify || receipt==null) return false;
        boolean preview=false;
        for (UUID id:state.roster) {
            ServerPlayer p=host.bossPlayer(id);
            if (p==null || p.level()!=world || p.hasDisconnected() || !p.isAlive()
                    || !AuthModule.isAuthenticated(p)) continue;
            String text;
            if (p.isCreative()) {
                text="Волна V: для боя перейдите в режим выживания.";
                if (!state.official && host.participant(p) && Math.abs(p.getY()-arena.y())<=12)
                    preview=true;
            } else if (p.isSpectator()) {
                text="Волна V: наблюдатель не запускает бой.";
            } else if (!host.participant(p)) {
                text="Волна V ждёт бойца: вернитесь внутрь арены.";
            } else {
                text="Волна V ждёт бойца на полу арены.";
            }
            p.sendOverlayMessage(Component.literal(text));
        }
        return preview && receipt.cycle()==0 && receipt.stage()==WaveFiveFogFrame.COMBAT
                && receipt.refills()==0 && receipt.killedMask()==0;
    }
}
