package me.copimine.fabric;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import me.copimine.fabric.SealTentacleStrikePose.Sweep;

/** Same eight-bone rails are rendered by the client and swept by the server. */
public final class SealBodySweepPose {
    public static final int WINDUP=19,SWING=8,RECOVER=19,LIFE=WINDUP+SWING+RECOVER;
    public static final int BONES=8;
    public static final double STEP=.75, REACH=STEP*(BONES-1);
    private static final double SHOULDER=.61,BACK=.32,UP=1.84;
    private SealBodySweepPose(){}

    public static List<Joint> idle(double x,double y,double z,double heading,int side,double lifeAge){
        return key(x,y,z,heading,side,0,.052*lifeAge);
    }
    public static List<Joint> sample(SealBodySweepFrame f,double age){
        if(!Double.isFinite(age))throw new IllegalArgumentException("nonfinite limb age");
        double t=Math.clamp(age,0,LIFE)*2;
        int a=(int)Math.floor(t), b=Math.min(a+1,2*LIFE);
        var first=key(f.x(),f.feet(),f.z(),f.heading(),f.side(),a*.5,0);
        if(t==a||a==b)return first;
        var second=key(f.x(),f.feet(),f.z(),f.heading(),f.side(),b*.5,0);
        var out=new ArrayList<Joint>(BONES);
        for(int i=0;i<BONES;i++)out.add(first.get(i).lerp(second.get(i),t-a));
        return List.copyOf(out);
    }
    private static List<Joint> key(double x,double y,double z,double heading,int side,double age,double idleClock){
        var list=new ArrayList<Joint>(BONES);
        double fx=Math.cos(heading),fz=Math.sin(heading);
        x-=fx*BACK+fz*SHOULDER*side;z-=fz*BACK-fx*SHOULDER*side;y+=UP;
        list.add(new Joint(x,y,z,radius(0)));
        final double w=smooth(age/WINDUP), s=smooth((age-WINDUP)/SWING), r=smooth((age-WINDUP-SWING)/RECOVER);
        for(int i=1;i<BONES;i++){
            double u=(i-.5)/(BONES-1.0);
            double restTurn=2.60-4.65*u+.10*Math.sin(idleClock+3.4*u);
            double restPitch=.37-.28*u+.08*Math.sin(idleClock*.88+2*u);
            double readyTurn=1.60-.61*u,readyPitch=.24-.42*u;
            double snapTurn=(1.60-2.56*s)-.61*u*(1-.89*s);
            double snapPitch=readyPitch-.21*Math.sin(Math.PI*s)-.065*s;
            double turn=age<=WINDUP?blend(restTurn,readyTurn,w):blend(snapTurn,restTurn,r);
            double pitch=age<=WINDUP?blend(restPitch,readyPitch,w):blend(snapPitch,restPitch,r);
            double aim=heading+side*turn;
            double horizontal=STEP*Math.cos(pitch);
            x+=horizontal*Math.cos(aim);z+=horizontal*Math.sin(aim);y+=STEP*Math.sin(pitch);
            list.add(new Joint(x,y,z,radius(i/(BONES-1.0))));
        }
        return List.copyOf(list);
    }
    private static double radius(double u){return .365-.237*u;}
    private static double blend(double a,double b,double t){return a+(b-a)*t;}
    private static double smooth(double t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}

    /** Each interval follows the same half-tick breakpoints as the renderer. */
    public static List<Sweep> motionSweeps(SealBodySweepFrame f,double from,double to){
        if(!Double.isFinite(from)||!Double.isFinite(to))return List.of();
        from=Math.clamp(from,0,LIFE);to=Math.clamp(to,0,LIFE);
        var sweeps=new ArrayList<Sweep>();
        while(from<to){
            double next=Math.min(to,(Math.floor(from*2)+1)*.5);
            if(next<=from)break;
            sweeps.add(new Sweep(sample(f,from),sample(f,next)));
            from=next;
        }
        return List.copyOf(sweeps);
    }
    public static List<Sweep> damageSweeps(SealBodySweepFrame f,double from,double to){
        return motionSweeps(f,Math.max(from,WINDUP),Math.min(to,WINDUP+SWING));
    }
}
