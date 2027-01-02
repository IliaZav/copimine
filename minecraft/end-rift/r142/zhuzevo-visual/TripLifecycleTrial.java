package me.copimine.client;

import java.lang.reflect.Field;
import java.util.*;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.narcotics.ElixirQuality;

/** Exercise the exact client packet lease machinery without rendering a Minecraft window. */
public final class TripLifecycleTrial {
    static int checks=0;static void ok(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
    static final UUID PLAYER=UUID.fromString("8be77882-7944-44cb-864f-d51a645ccdea"),GUEST=UUID.fromString("42e886ee-dd67-4b24-b433-64aa09e61dda");
    @SuppressWarnings("unchecked") static Map<Integer,TripVisuals.Visual> visuals()throws Exception{
        Field f=TripVisuals.class.getDeclaredField("VISUALS");f.setAccessible(true);return (Map<Integer,TripVisuals.Visual>)f.get(null);
    }
    static void active(int entity,UUID who,String mode,int grade,long start,long end)throws Exception{
        TripVisuals.accept(new Protocol.TripVisual(entity,who,mode,800));
        TripVisuals.grade(new ElixirQuality.Frame(entity,who,mode,grade));
        var v=visuals().get(entity);
        ok(v.uuid().equals(who)&&v.mode().equals(mode)&&v.grade()==grade,"wire mismatch");
        visuals().put(entity,new TripVisuals.Visual(who,mode,start,end,grade));
    }
    public static void main(String[] args)throws Exception{
        String[] modes={"FETA","KOLA","GIRION","SBP","SOS","DRUN","CHUPS","BORSHEVIK","ASHVEIL","SOULFIRE","VOIDTEAR","ZHUZEVO","GIANT","ASH","TINY","SOUL","VOID","RAINBOW"};
        long now=System.currentTimeMillis();Set<String> shaders=new TreeSet<>();
        for(String mode:modes){
            TripVisuals.clear();active(17,PLAYER,mode,80,now-3000,now+30000);
            var shader=TripVisuals.localEffect(17,PLAYER);
            ok(shader!=null,"missing profile "+mode);shaders.add(shader.getPath());
            ok(TripVisuals.localEffect(17,GUEST)==null,"foreign lease");
            ok(Math.abs(TripVisuals.intensity(17)-ElixirQuality.strength(80))<.01,"potency");
            ok(TripVisuals.visualTime(17)>2.5,"actual time");
            ok(Float.isFinite(TripVisuals.scale(17)),"scale");
            // Unrelated or stale grade cannot alter this lease.
            TripVisuals.grade(new ElixirQuality.Frame(17,GUEST,mode,0));
            TripVisuals.grade(new ElixirQuality.Frame(17,PLAYER,"NONE",0));
            ok(visuals().get(17).grade()==80,"stale grade");
            TripVisuals.accept(new Protocol.TripVisual(17,GUEST,"NONE",0));
            ok(TripVisuals.localEffect(17,PLAYER)!=null,"foreign clear");
            // New real packet replaces (does not multiply old state).
            TripVisuals.accept(new Protocol.TripVisual(17,GUEST,"SBP",200));
            ok(visuals().size()==1&&TripVisuals.localEffect(17,PLAYER)==null&&TripVisuals.localEffect(17,GUEST)!=null,"entity reuse");
            TripVisuals.accept(new Protocol.TripVisual(17,GUEST,"NONE",0));
            ok(TripVisuals.localEffect(17,GUEST)==null&&TripVisuals.scale(17)==1,"wire clean");
        }
        ok(shaders.size()==16,"distinct configured shaders "+shaders);
        now=System.currentTimeMillis();
        active(17,PLAYER,"GIANT",100,now-5000,now+30000);
        float big=TripVisuals.scale(17);ok(big>1.8,"giant render scale");
        active(17,PLAYER,"TINY",100,now-5000,now+30000);
        float small=TripVisuals.scale(17);ok(small<.55,"tiny render scale");
        active(17,PLAYER,"SOS",0,now-5000,now+30000);
        float low=TripVisuals.intensity(17);active(17,PLAYER,"SOS",100,now-5000,now+30000);
        ok(TripVisuals.intensity(17)>low*1.8,"grade strength distinction");
        active(17,PLAYER,"FETA",80,now-5000,now+150);
        float outro=TripVisuals.intensity(17);ok(outro<.17,"fade not applied "+outro);
        active(17,PLAYER,"FETA",80,now-10000,now-1);
        ok(TripVisuals.localEffect(17,PLAYER)==null&&TripVisuals.intensity(17)==0&&visuals().isEmpty(),"expired not cleaned");
        active(17,PLAYER,"FETA",80,now-5000,now+30000);
        active(21,GUEST,"VOIDTEAR",60,now-5000,now+30000);
        ok(visuals().size()==2,"wrong tracking scope");TripVisuals.clear();ok(visuals().isEmpty()&&TripVisuals.scale(17)==1&&TripVisuals.scale(21)==1,"disconnect cleanup");
        System.out.printf(Locale.ROOT,"TRIP_LIFECYCLE_PASS checks=%d modes=%d profiles=%d giantScale=%.3f tinyScale=%.3f expiryClean=true staleUUIDDenied=true noStack=true%n",checks,modes.length,shaders.size(),big,small);
    }
}
