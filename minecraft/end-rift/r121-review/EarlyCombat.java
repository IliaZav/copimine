package me.copimine.fabric.event;

import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/** Approved I/II changes only. Values enter and leave in the vanilla/server tick units. */
public final class EarlyCombat {
    private EarlyCombat(){}
    static boolean early(int p){return p==0||p==1;}
    static boolean early(Entity e){return e instanceof Guardian g&&early(g.phase());}
    public static double outgoing(double d,Entity source){return early(source)&&d>0&&Double.isFinite(d)?d*1.5:d;}
    public static double walk(Mob m,double speed){
        double previously=CalderaDuel.walk(m,speed);
        return early(m)?previously*1.2:previously;
    }
    static int faster(int ticks){return Math.max(1,(int)Math.round(ticks/1.2));}
    static int physical(GuardianDirector.Skill s,int baseline){
        if(!s.physical()||baseline<=1)return baseline;
        var r=RiftService.get();var g=r==null?null:r.bossMob();return early(g)?faster(baseline):baseline;
    }
    public static int ticks(GuardianDirector.Skill s){return physical(s,s.ticks);}
    public static int impact(GuardianDirector.Skill s){return physical(s,s.impact);}
    public static long recover(long requested,long now,int phase){
        long old=GuardianCadence.recover(requested,now,phase), d=requested-now;
        return early(phase)&&d>4&&d<=300?now+faster((int)(old-now)):old;
    }
    public static long magic(long requested,long now,int phase){
        long old=GuardianCadence.magic(requested,now,phase), d=requested-now;
        return early(phase)&&d>25&&d<=450?now+faster((int)(old-now)):old;
    }
    public static int adminFinal(CommandSourceStack src,float amount){
        var r=RiftService.get();var g=r==null?null:r.bossMob();
        if(g==null||!g.isAlive()||g.phase()!=3||!Float.isFinite(amount)||amount<g.getHealth())return -1;
        var p=src.getPlayer();
        if(p==null||!r.collapse(g,p)){
            src.sendFailure(Component.literal("Победа не запущена. Выполни команду от живого участника IV фазы после перехода. Здоровье босса не изменено."));
            return 0;
        }
        src.sendSuccess(()->Component.literal("Финальный удар засчитан. Запущена сцена победы."),true);
        return 1;
    }
}
