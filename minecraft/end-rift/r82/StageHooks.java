import java.io.*;
import java.util.zip.ZipFile;
import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Straight-line calls only. All existing branches, locals and verifier frames stay in place. */
public class StageHooks implements Opcodes {
    static final String CLIENT="me/copimine/client/", FABRIC="me/copimine/fabric/";
    public static void main(String[] args)throws Exception{
        try(var jar=new ZipFile(args[0])){
            for(String type:new String[]{CLIENT+"SealSceneCamera",FABRIC+"RamRhythm",FABRIC+"event/EchoDuel",FABRIC+"SiegeEncounter"}){
                var cls=new ClassNode();
                new ClassReader(jar.getInputStream(jar.getEntry(type+".class"))).accept(cls,0);
                int hits=0;
                for(var m:cls.methods){
                    if(type.endsWith("SiegeEncounter")&&m.name.equals("cue")&&(m.access&ACC_STATIC)!=0){
                        var prologue=new InsnList();
                        prologue.add(new VarInsnNode(ALOAD,0));
                        prologue.add(new VarInsnNode(ALOAD,1));
                        prologue.add(new MethodInsnNode(INVOKESTATIC,FABRIC+"SiegeCraft","emit",m.desc,false));
                        m.instructions.insert(prologue);hits++;
                    }
                    for(var ins:m.instructions.toArray()){
                        if(!(ins instanceof MethodInsnNode call))continue;
                        if(m.name.equals("afterVanilla")&&call.owner.equals(CLIENT+"SealSceneCameraPath")
                           &&(call.name.equals("sample")||call.name.equals("blend"))){
                            call.owner=CLIENT+"Procession";hits++;
                        }
                        if(type.endsWith("RamRhythm")&&call.owner.equals(type)&&call.name.equals("runup")
                            &&(m.name.equals("adjust")||m.name.equals("faceOrMove"))){
                            call.owner=FABRIC+"SiegeCraft";hits++;
                        }
                        if(type.endsWith("EchoDuel")&&m.name.equals("tick")&&call.name.equals("safeStep")){
                            AbstractInsnNode found=null;
                            for(var prev=ins.getPrevious();prev!=null;prev=prev.getPrevious()){
                                if(prev instanceof VarInsnNode store&&store.getOpcode()==ASTORE&&store.var==15){found=prev;break;}
                            }
                            if(found==null)throw new IllegalStateException("unknown sidestep");
                            var adjust=new InsnList();
                            for(int i=0;i<3;i++)adjust.add(new VarInsnNode(ALOAD,i));
                            adjust.add(new MethodInsnNode(INVOKESTATIC,FABRIC+"event/EchoTacticalRead","flank",
                                "(Lnet/minecraft/world/phys/Vec3;L"+type+";L"+FABRIC+"RiftMobs$Echo;Lnet/minecraft/server/level/ServerPlayer;)Lnet/minecraft/world/phys/Vec3;",false));
                            m.instructions.insertBefore(found,adjust);hits++;
                        }
                    }
                }
                int expected=type.endsWith("Camera")||type.endsWith("RamRhythm")?2:1;
                if(hits!=expected)throw new AssertionError(type+" hooks="+hits);
                var output=new ClassWriter(ClassWriter.COMPUTE_MAXS);
                cls.accept(output);
                var path=Path.of(args[1],type+".class");
                Files.createDirectories(path.getParent());Files.write(path,output.toByteArray());
            }
        }
    }
}
