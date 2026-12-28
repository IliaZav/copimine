package me.copimine.fabric.event;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.state.BlockState;
import me.copimine.endevent.domain.EventPhase;

/** Only block interactions of a *direct* vanilla creeper explosion in the active, signed run.
 * No global gamerules, hurt callbacks, restoration, rewriting blocks or ad-hoc region rectangles. */
public final class SignedCreeperImpact {
    private SignedCreeperImpact(){}
    private static WeakReference<ServerLevel> world=new WeakReference<>(null);
    private static long gen=Long.MIN_VALUE;
    private static Map<Long,BlockState> authored=Map.of();
    static boolean activePhase(EventPhase s) {
        return s!=null && switch(s){case UNCONFIGURED,COLLECTING,READY_FOR_PLAYERS,UNLOCKED,RECOVERY_REQUIRED->false;default->true;};
    }
    static void remember(ServerLevel w,ArenaPhaseBridge.Plan p,long generation) {
        if(w==null||p==null||generation<=0||!p.inner().world().equals(w.dimension().identifier().toString())||!p.abyss().matches(p.outer(),w))return;
        var map=new HashMap<Long,BlockState>(p.cells().size()*2);
        // Only the signed cut cells (the small shell and entrance) and the individually signed
        // landing supports S. Never the outlined volume, unrelated floors, builds, mobs or gates.
        for(var c:p.cells())map.put(c.pos().asLong(),c.before());
        for(var l:p.abyss().landings)map.put(new BlockPos(l.x(),p.abyss().deckY,l.z()).asLong(),l.floor());
        authored=Map.copyOf(map);world=new WeakReference<>(w);gen=generation;
    }
    public static List<BlockPos> blocks(ServerExplosion blast,List<BlockPos> ordinary) {
        if(ordinary.isEmpty()||!(blast.getDirectSourceEntity() instanceof Creeper))return ordinary;
        var w=blast.level();var r=RiftService.get();
        if(r==null||r.state()==null||!r.active()||!activePhase(r.phase())||r.bossWorld()!=w||r.state().roster.isEmpty())return ordinary;
        var registration=r.arena();var center=blast.center();if(registration==null||!registration.world().equals(w.dimension().identifier().toString()))return ordinary;
        // A cheap rejection only. Protected membership below is exact and comes from the authenticated native plan.
        if(registration.distanceSqr(center.x,center.z)>Math.pow(256.+32.,2))return ordinary;
        long key=r.state().generation;if(key<=0)return ordinary;
        if(world.get()!=w||gen!=key) {
            world=new WeakReference<>(w);gen=key;authored=Map.of();
            try {var p=ArenaPhaseBridge.load(r.dir().resolve("arena-phase-bridge"),registration);if(p!=null)remember(w,p,key);}
            catch(IOException|RuntimeException ex){return ordinary;} // Invalid config is not authority over a world.
        }
        if(authored.isEmpty())return ordinary;
        ArrayList<BlockPos> kept=null;int i=0;
        for(var pos:ordinary) {
            var expected=authored.get(pos.asLong());
            if(expected!=null&&w.getBlockState(pos).equals(expected)){
                if(kept==null){kept=new ArrayList<>(ordinary.size());kept.addAll(ordinary.subList(0,i));}
            }else if(kept!=null)kept.add(pos);
            i++;
        }
        return kept==null?ordinary:kept;
    }
}
