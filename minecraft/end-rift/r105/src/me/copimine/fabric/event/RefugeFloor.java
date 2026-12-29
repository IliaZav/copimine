package me.copimine.fabric.event;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import me.copimine.fabric.WaveFiveFogFrame.Refuge;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Reject a candidate before path/seat assignment if its deck includes an unsigned cell.
 * Retry alternate deterministic seeds and allow brief deferral before entering recovery. */
final class RefugeFloor {
    private static final Logger LOG = LoggerFactory.getLogger("CopiMine-RefugeFloor");
    private static final int ALT_SEEDS = 12;
    private static final int MAX_DEFER_TICKS = 40;
    private static final long SEED_MIX = 0x9E3779B97F4A7C15L;
    private static final Map<WaveFiveEncounter, long[]> DEFER =
            Collections.synchronizedMap(new WeakHashMap<>());

    static Refuge eligible(Refuge spot, ServerLevel world, ArenaConfig arena) {
        if(spot==null)return null;
        final SurfacePlan plan;
        try { plan=OwnedSurfaces.get(RiftService.get(),arena); }
        catch(IOException invalid){return null;}
        if(plan==null||plan.floor.isEmpty())return spot;
        if(spot.floor16()%16!=0)return null;
        for(int x=0;x<spot.side();x++)for(int z=0;z<spot.side();z++){
            var pos=new BlockPos(spot.x()+x,spot.floor16()/16-1,spot.z()+z);
            var expected=plan.floor.get(pos);
            if(expected==null||!world.hasChunkAt(pos)||!expected.equals(world.getBlockState(pos)))return null;
        }
        return spot;
    }

    private static boolean validPlan(WaveFiveShelterTerrain.Plan plan, int players, int maxLead) {
        return plan != null
                && !plan.refuges().isEmpty()
                && plan.capacity() >= players
                && plan.requiredLeadTicks() >= 0
                && plan.requiredLeadTicks() <= maxLead;
    }

    static WaveFiveShelterTerrain.Plan plan(
            ServerLevel world, ArenaConfig arena, int zones, int side, int players,
            long seed, List<ServerPlayer> viewers, int maxLead) {
        var first = WaveFiveShelterTerrain.plan(world, arena, zones, side, players, seed, viewers, maxLead);
        if (validPlan(first, players, maxLead)) return first;
        for (int k = 1; k <= ALT_SEEDS; k++) {
            long alt = seed ^ (SEED_MIX * k);
            var candidate = WaveFiveShelterTerrain.plan(world, arena, zones, side, players, alt, viewers, maxLead);
            if (validPlan(candidate, players, maxLead)) {
                LOG.info("WAVE5_REFUGE_RETRY zones={} side={} players={} altSeed={}", zones, side, players, k);
                return candidate;
            }
        }
        return first;
    }

    static void combatFail(WaveFiveEncounter encounter, String reason) {
        long now = encounter.tick;
        long[] state = DEFER.get(encounter);
        if (state == null || now - state[1] > 2L || now < state[1]) {
            state = new long[]{1L, now};
            DEFER.put(encounter, state);
        } else {
            state[0]++;
            state[1] = now;
        }
        if (state[0] <= MAX_DEFER_TICKS) {
            encounter.remaining = 1;
            if (state[0] == 1L || state[0] == 20L) {
                LOG.warn("WAVE5_REFUGE_DEFER attempt={}/{} tick={}", state[0], MAX_DEFER_TICKS, now);
            }
            return;
        }
        DEFER.remove(encounter);
        encounter.fail(reason);
    }
}
