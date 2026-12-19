package me.copimine.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/** Byte-derived author clips. Retimed to server markers; never moves a player or applies damage. */
final class KaguneArtistClips {
    private static final Map<String,Clip> CLIPS=read();
    record Motion(Vec3 rotation,Vec3 shift) {
        static final Motion ZERO=new Motion(Vec3.ZERO,Vec3.ZERO);
        Motion blend(Motion other,double t){return new Motion(rotation.lerp(other.rotation,t),shift.lerp(other.shift,t));}
    }
    record Key(double t,Vec3 v){}
    record Channels(List<Key> rotation,List<Key> position){}
    record Clip(double duration,Map<String,Channels> bones){}
    static int count(){return CLIPS.size();}
    static double duration(String clip){var c=CLIPS.get(clip);return c==null?0:c.duration;}
    static Motion motion(String name,String bone,double progress) {
        var c=CLIPS.get(name);if(c==null)return Motion.ZERO;
        var channels=c.bones.get(bone);
        if(channels==null)return Motion.ZERO;
        double t=Math.clamp(progress,0,1)*c.duration;
        return new Motion(sample(channels.rotation,t),sample(channels.position,t));
    }
    private static Vec3 sample(List<Key> keys,double time) {
        if(keys.isEmpty())return Vec3.ZERO;
        if(time<=keys.getFirst().t)return keys.getFirst().v;
        for(int i=1;i<keys.size();i++){
            var a=keys.get(i-1);var b=keys.get(i);
            if(time<=b.t){
                double k=Math.clamp((time-a.t)/(b.t-a.t),0,1);
                // Zero velocity on both sides of the artist's 2s turn and all held endpoints.
                k=k*k*(3-2*k);
                return a.v.lerp(b.v,k);
            }
        }
        return keys.getLast().v;
    }
    private static Map<String,Clip> read() {
        try(var in=KaguneArtistClips.class.getResourceAsStream("/assets/copimine/scene/kagune_artist_clips.json")){
            if(in==null)throw new IllegalStateException("Absent author kagune clips");
            var root=JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject();
            var out=new HashMap<String,Clip>();
            for(var e:root.getAsJsonObject("animations").entrySet()){
                var o=e.getValue().getAsJsonObject();var bones=new HashMap<String,Channels>();
                for(var b:o.getAsJsonObject("bones").entrySet()){
                    var obj=b.getValue().getAsJsonObject();
                    bones.put(b.getKey(),new Channels(keys(obj.get("rotation")),keys(obj.get("position"))));
                }
                out.put(e.getKey(),new Clip(o.get("animation_length").getAsDouble(),Map.copyOf(bones)));
            }
            if(out.size()!=12)throw new IllegalStateException("Not the checked set of 12 artist animations");
            return Map.copyOf(out);
        }catch(Exception e){throw new ExceptionInInitializerError(e);}
    }
    private static List<Key> keys(JsonElement element) {
        if(element==null)return List.of();
        var o=element.getAsJsonObject();
        if(o.has("vector"))return List.of(new Key(0,vector(o)));
        var k=new ArrayList<Key>();
        for(var e:o.entrySet())k.add(new Key(Double.parseDouble(e.getKey()),vector(e.getValue().getAsJsonObject())));
        k.sort(Comparator.comparingDouble(Key::t));return List.copyOf(k);
    }
    private static Vec3 vector(JsonObject value) {
        var x=value.getAsJsonArray("vector");
        return new Vec3(x.get(0).getAsDouble(),x.get(1).getAsDouble(),x.get(2).getAsDouble());
    }
    private KaguneArtistClips(){}
}
