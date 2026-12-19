import java.lang.reflect.*;
import java.util.*;
import me.copimine.fabric.SealTentacleStrikePose.*;

/** RED on the production baseline: the giant deck slam is not a body-attached melee attack. */
public final class SealBodySweepContract {
    private static void must(boolean condition,String name){if(!condition)throw new AssertionError(name);}
    private static double distance(Joint a,Joint b){return Math.sqrt(Math.pow(a.x()-b.x(),2)+Math.pow(a.y()-b.y(),2)+Math.pow(a.z()-b.z(),2));}
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        final Class<?> pose,frame;
        try {
            pose=Class.forName("me.copimine.fabric.SealBodySweepPose");
            frame=Class.forName("me.copimine.fabric.SealBodySweepFrame");
        } catch(ClassNotFoundException missing) {
            throw new AssertionError("Fourth form has no shared body-attached melee pose; existing huge ground slam is separate");
        }
        var constructor=frame.getConstructor(long.class,long.class,long.class,int.class,byte.class,String.class,
            double.class,double.class,double.class,double.class,int.class);
        Object right=constructor.newInstance(7L,28L,40L,12,(byte)0,"minecraft:overworld",2048.5,72.0,2048.5,0.0,1);
        Object left=constructor.newInstance(7L,29L,41L,12,(byte)0,"minecraft:overworld",2048.5,72.0,2048.5,0.0,-1);
        Method sample=pose.getMethod("sample",frame,double.class);
        Method hits=pose.getMethod("damageSweeps",frame,double.class,double.class);
        int warn=pose.getField("WINDUP").getInt(null), strike=pose.getField("SWING").getInt(null), life=pose.getField("LIFE").getInt(null);
        must(warn>=16&&warn<=24&&strike>=6&&strike<=12&&life-warn-strike>=14,"readable windup, short strike and a counterattack interval");
        List<Joint> neutral=(List<Joint>)sample.invoke(null,right,0.0);
        must(neutral.size()==8,"eight continuous artist bones");
        must(Math.abs(neutral.getFirst().x()-2048.18)<.01&&Math.abs(neutral.getFirst().z()-2049.11)<.01,"root grows from the shoulder, not the floor or target");
        for(double age=0;age<=life;age+=.5){
            List<Joint> a=(List<Joint>)sample.invoke(null,right,age), b=(List<Joint>)sample.invoke(null,left,age);
            must(distance(a.getFirst(),neutral.getFirst())<1.e-7,"cannot detach at "+age);
            for(int i=1;i<a.size();i++){
                must(Math.abs(distance(a.get(i),a.get(i-1))-.75)<1.e-6,"fixed chain length "+age+"/"+i);
                must(Math.abs(a.get(i).x()-b.get(i).x())<1.e-7&&Math.abs(a.get(i).z()+b.get(i).z()-4097)<1.e-7,"mirrored shoulder path");
                must(a.get(i).radius()<a.get(i-1).radius()&&a.get(i).y()>72.23,"taper and deck clearance "+age);
            }
        }
        must(((List<?>)hits.invoke(null,right,0.0,(double)warn)).isEmpty(),"visible tell must not damage");
        must(((List<?>)hits.invoke(null,right,(double)(warn+strike),(double)life)).isEmpty(),"recovery must not damage");
        var live=(List<Sweep>)hits.invoke(null,right,(double)warn,(double)(warn+strike));
        must(!live.isEmpty(),"shared sweeps for the active shell");
        must(live.stream().anyMatch(x->x.hits(new Box(2051.9,72,2048.24,2052.5,73.8,2048.84))),"normal-size player directly in front on this deck receives a physical contact");
        must(live.stream().noneMatch(x->x.hits(new Box(2046.5,72,2048.2,2047.1,73.8,2048.8))),"back side is not hit by an invisible ring");
        must(live.stream().noneMatch(x->x.hits(new Box(2051.9,75,2048.24,2052.5,76.8,2048.84))),"other floor is safe");
        must(live.stream().noneMatch(x->x.hits(new Box(2055.9,72,2048.24,2056.5,73.8,2048.84))),"not the distant giant slam");
        try {constructor.newInstance(7L,28L,40L,12,(byte)0,"minecraft:overworld",Double.NaN,72.0,2048.5,0.0,1);throw new AssertionError("bad frame accepted");}
        catch(InvocationTargetException deliberate){must(deliberate.getCause() instanceof IllegalArgumentException,"invalid coordinate must reject payload");}
        System.out.println("BODY_SWEEP_GEOMETRY_PASS attached=true articulated=8 true_window="+warn+"/"+strike+"/"+(life-warn-strike)+" behind_above_far_safe=true");
    }
}
