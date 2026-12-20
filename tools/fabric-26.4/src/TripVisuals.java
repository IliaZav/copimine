package me.copimine.client;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;

/** Per-entity cosmetic trip state. Expires locally; the server owns the source. */
public final class TripVisuals {
    private record Visual(UUID uuid,String mode,long start,long until){}
    private static final Map<Integer,Visual> VISUALS=new ConcurrentHashMap<>();
    private static final Identifier RAINBOW=tex("trip_rainbow");
    private static final Identifier SOUL=tex("trip_soul");
    private static final Identifier VOID=tex("trip_void");
    private static final Identifier ASH=tex("trip_ash");

    private TripVisuals(){}
    private static Identifier tex(String name){
        return Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+name+".png");
    }
    public static void accept(me.copimine.fabric.Protocol.TripVisual packet){
        if(packet.ticks()<=0 || packet.mode().equals("NONE")){
            VISUALS.remove(packet.entityId());
            return;
        }
        VISUALS.put(packet.entityId(),new Visual(packet.uuid(),packet.mode(),
                System.currentTimeMillis(),System.currentTimeMillis()+packet.ticks()*50L));
    }
    public static Identifier localEffect(int id,UUID uuid){
        var visual=VISUALS.get(id);
        if(visual==null||!uuid.equals(visual.uuid()))return null;
        return switch(mode(id)){
            case "GIANT","ASH" -> EMBER;
            case "TINY","SOUL" -> CURRENT;
            case "VOID" -> ECLIPSE;
            case "RAINBOW" -> PRISM;
            default -> null;
        };
    }
    private static final Identifier EMBER=Identifier.fromNamespaceAndPath("copimine","trip_ember");
    private static final Identifier CURRENT=Identifier.fromNamespaceAndPath("copimine","trip_current");
    private static final Identifier ECLIPSE=Identifier.fromNamespaceAndPath("copimine","trip_eclipse");
    private static final Identifier PRISM=Identifier.fromNamespaceAndPath("copimine","trip_prism");

    public static void clear(){VISUALS.clear();}
    private static String mode(int id){
        var visual=VISUALS.get(id);
        if(visual==null)return "";
        if(System.currentTimeMillis()>=visual.until()){VISUALS.remove(id);return "";}
        return visual.mode();
    }
    public static float scale(int id){
        var visual=VISUALS.get(id);
        if(visual==null)return 1f;
        long now=System.currentTimeMillis();
        if(now>=visual.until()){VISUALS.remove(id);return 1f;}
        float target=switch(visual.mode()){
            case "GIANT" -> 1.85f;
            case "TINY" -> .55f;
            case "ASH" -> 1.55f;
            case "SOUL" -> 1.22f;
            case "VOID" -> .68f;
            default -> 1f;
        };
        return 1f+(target-1f)*strength(visual,now);
    }
    private static float strength(Visual visual,long now){
        long total=Math.max(1,visual.until()-visual.start());
        long fade=Math.min(900L,Math.max(120L,total/4));
        double in=Math.clamp((now-visual.start())/(double)fade,0,1);
        double out=Math.clamp((visual.until()-now)/(double)fade,0,1);
        double t=Math.min(in,out);
        return (float)(t*t*(3-2*t));
    }
    public static Identifier texture(int id){
        return switch(mode(id)){
            case "RAINBOW" -> RAINBOW;
            case "SOUL" -> SOUL;
            case "VOID" -> VOID;
            case "ASH" -> ASH;
            default -> null;
        };
    }
    public static int tint(int id){
        String mode=mode(id);
        if(mode.isEmpty())return 0;
        long now=System.currentTimeMillis();
        return switch(mode){
            case "RAINBOW" -> java.awt.Color.HSBtoRGB((now%8_000L)/8_000f,.45f,1f)|0xFF000000;
            case "SOUL" -> 0xFF9DFFF4;
            case "VOID" -> 0xFF9D7CFF;
            case "ASH" -> 0xFFFFC08A;
            default -> 0;
        };
    }
    /** Voice pitch multiplier for one player UUID; 1.0 is unchanged. */
    public static float pitchFor(java.util.UUID uuid){
        long now=System.currentTimeMillis();
        for(var visual:VISUALS.values()){
            if(visual.until()<=now)continue;
            if(!visual.uuid().equals(uuid))continue;
            float target=switch(visual.mode()){
                case "GIANT" -> .55f;
                case "TINY" -> 1.8f;
                case "SOUL" -> .82f;
                case "VOID" -> .68f;
                case "ASH" -> .62f;
                case "RAINBOW" -> 1.12f;
                default -> 1f;
            };
            return 1f+(target-1f)*strength(visual,now);
        }
        return 1f;
    }
}