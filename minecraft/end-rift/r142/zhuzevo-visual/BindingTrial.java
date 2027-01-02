import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Verify exact Minecraft target owner, descriptor, invocation multiplicity, and the scoped new mixin. */
public final class BindingTrial {
    static ClassNode read(ZipFile z,String n)throws Exception{var node=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(n))).accept(node,0);return node;}
    static void ok(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] a)throws Exception{
        try(var client=new ZipFile(a[0]);var jar=new ZipFile(a[1])){
            var cam=read(client,"net/minecraft/client/Camera.class");
            var fn=cam.methods.stream().filter(x->x.name.equals("alignWithEntity")&&x.desc.equals("(F)V")).findFirst().orElseThrow();
            int ears=0,zoom=0;
            for(var i:fn.instructions)if(i instanceof MethodInsnNode m){
                if(m.owner.equals("net/minecraft/util/Mth")&&m.name.equals("lerp")&&m.desc.equals("(FFF)F"))ears++;
                if(m.owner.equals("net/minecraft/client/Camera")&&m.name.equals("getMaxZoom")&&m.desc.equals("(F)F"))zoom++;
            }
            ok(ears==2&&zoom==1,"native targets moved");
            var mix=read(jar,"me/copimine/client/input/TripScaleCameraMixin.class");
            var eye=mix.methods.stream().filter(x->x.name.equals("copimine$apparentEye")&&x.desc.equals("(FFF)F")).findFirst().orElseThrow();
            var z=mix.methods.stream().filter(x->x.name.equals("copimine$apparentThirdPerson")&&x.desc.equals("(F)F")).findFirst().orElseThrow();
            ok(eye.visibleAnnotations!=null&&z.visibleAnnotations!=null,"mixin injection annotations missing");
            var config=new String(jar.getInputStream(jar.getEntry("copimine.client.mixins.json")).readAllBytes());
            ok(config.contains("TripScaleCameraMixin")&&config.contains("SealSceneCameraMixin"),"client config");
            System.out.printf("CAMERA_BINDINGS_PASS exactEyeLerps=%d nativeZoomCalls=%d newMixin=true existingCinematicMixin=true%n",ears,zoom);
        }
    }
}
