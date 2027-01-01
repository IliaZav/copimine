import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.*;

/** Independently compare every WaveOneRitual method and guard the exact owning renderer route. */
public final class VerifyWaveOneVisualPatch {
    static ClassNode read(ZipFile jar,String file)throws Exception{
        var c=new ClassNode();new ClassReader(jar.getInputStream(jar.getEntry(file))).accept(c,0);return c;
    }
    static String body(MethodNode m){
        var t=new Textifier();m.accept(new TraceMethodVisitor(t));var w=new StringWriter();t.print(new PrintWriter(w));return w.toString();
    }
    static void req(boolean b,String m){if(!b)throw new AssertionError(m);}
    static String key(MethodNode m){return m.name+m.desc;}
    public static void main(String[] args)throws Exception{
        String prefix="me/copimine/fabric/event/WaveOneRitual.class";
        String client="me/copimine/client/RiftRenderers$CarrierRenderer";
        try(var old=new ZipFile(args[0]);var cand=new ZipFile(args[1])){
            var a=read(old,prefix);var b=read(cand,prefix);
            Map<String,MethodNode> before=new HashMap<>();
            for(var m:a.methods)before.put(key(m),m);
            int equal=0,changed=0;
            for(var m:b.methods){
                var prior=before.remove(key(m));req(prior!=null,"added method unexpectedly "+key(m));
                if(body(m).equals(body(prior)))equal++;
                else {req(m.name.equals("tick"),"unrelated changed method "+key(m));changed++;}
            }
            req(before.isEmpty()&&changed==1,"only tick should change");
            var r=read(cand,client+".class");
            var ctor=r.methods.stream().filter(m->m.name.equals("<init>")).findFirst().orElseThrow();
            int layers=0;boolean precise=false;
            for(var n:ctor.instructions){
                if(n instanceof MethodInsnNode call&&call.name.equals("addLayer"))layers++;
                if(n instanceof TypeInsnNode t&&t.getOpcode()==Opcodes.NEW&&t.desc.endsWith("$LegacyEyes"))precise=true;
            }
            req(layers==1&&precise,"old generated layers still registered");
            var model=read(cand,client+"$RitualModel.class");
            for(var m:model.methods)if(m.name.equals("setupAnim"))for(var n:m.instructions){
                if(n instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.PUTFIELD)
                    req(!f.name.contains("Arm")&&!f.name.contains("arm"),"extra arm motion");
            }
            req(r.nestMembers.contains(client+"$MoltLayer")&&r.nestMembers.contains(client+"$VeinLayer"),"old nested class ABI");
            System.out.println("W1_METHOD_SCOPE_PASS equal="+equal+" changed=tick rendererLayers=1 archiveABI=true");
        }
    }
}
