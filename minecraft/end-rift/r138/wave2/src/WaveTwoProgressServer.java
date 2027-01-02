package me.copimine.fabric.event;
import java.util.UUID;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.WaveTwoFrame;
import me.copimine.fabric.wave2vision.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class WaveTwoProgressServer {
    private WaveTwoProgressServer(){}
    private static boolean outside(ServerPlayer p){
        if(p==null||p.hasDisconnected()||!p.isAlive()||p.isCreative()||p.isSpectator()||!p.connection.hasClientLoaded())return false;
        var r=RiftService.get();if(r.phase()!=EventPhase.WAVE_2||!WaveTwoPersonal.active()||r.bossWorld()!=p.level())return false;
        var arena=r.arena();if(arena.distanceSqr(p.getX(),p.getZ())<=(double)arena.radius()*arena.radius())return false;
        var id=p.getUUID();var state=r.state();if(!state.roster.contains(id)||state.partyDown.containsKey(id)||state.waveSevenExcluded(id)
            ||state.cooldowns.containsKey("w2.personal.failed."+id)||state.cooldowns.containsKey("w2.personal.retry."+id)
            ||!AuthModule.isAuthenticated(p))return false;
        return ServerPlayNetworking.canSend(p,WaveTwoFrame.ID)&&ServerPlayNetworking.canSend(p,ChorusFrame.ID)
            &&ServerPlayNetworking.canSend(p,PerceptionFrame.ID)&&ServerPlayNetworking.canSend(p,GhostFrame.ID);
    }
    private static WaveTwoPlan plan(RunState state){
        long saved=state.cooldowns.getOrDefault("w2.personal.plan",0L);
        for(var x:WaveTwoPlan.values())if(x.total==saved)return x;
        return null;
    }
    public static boolean canTick(ServerPlayer p,boolean originallyEligible){
        if(!outside(p))return originallyEligible;
        var state=RiftService.get().state();var plan=plan(state);
        // All slots already earned; allow only the pre-existing final fade/cleanup to finish.
        return plan!=null&&state.cooldowns.getOrDefault("w2.personal."+p.getUUID(),0L)==plan.all;
    }
    public static long pauseClock(long previous,UUID id){
        var r=RiftService.get();var world=r.bossWorld();
        return world!=null&&outside(world.getServer().getPlayerList().getPlayer(id))?-1:previous;
    }
    /** Used only by the existing HUD broadcaster, never for permissions, hit tests or effects. */
    public static boolean sendHud(ServerPlayer p,boolean original){return original||outside(p);}
    public static int flags(int flags,ServerPlayer p,EventPhase phase){
        if(phase!=EventPhase.WAVE_2||p==null||!p.isAlive()||p.hasDisconnected()||p.isSpectator()||p.isCreative())return flags;
        boolean away=outside(p);
        if(!away&&(!WaveTwoPersonal.isOwnerPlayer(p)||!AuthModule.isAuthenticated(p)))return flags;
        var id=p.getUUID();var state=RiftService.get().state();var rows=state.cooldowns;
        if(!away&&!rows.containsKey("w2.personal.intro."+id)||rows.containsKey("w2.personal.failed."+id)
            ||rows.containsKey("w2.personal.retry."+id)||state.partyDown.containsKey(id))return flags;
        WaveTwoPlan plan=plan(state);if(plan==null)return flags;
        long mask=rows.getOrDefault("w2.personal."+id,0L);
        int group=plan.stage(mask),quota=plan.size(group),remaining=plan.end(group)-plan.count(mask);
        int value=WaveTwoProgressWire.encode(flags,group,remaining,quota);
        return away&&remaining>0&&(value&WaveTwoProgressWire.PRESENT)!=0?value|WaveTwoProgressWire.AWAY:value;
    }
}
