import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class PatchWaveClear {
    private static final String P="me/copimine/fabric/event/";
    private static final String R=P+"RiftService", C=P+"CmEndCommands", H=P+"WaveClear";
    private static void one(int n,String why){if(n!=1)throw new IllegalStateException(why+" count="+n);}
    public static void main(String[] args)throws Exception{
        var in=Path.of(args[0]);var out=Path.of(args[1]);
        var read=new ClassReader(Files.readAllBytes(in));var node=new ClassNode();read.accept(node,0);
        if(node.name.equals(C)){
            int reg=0,help=0;
            for(var m:node.methods){
                if(m.name.equals("register")&&m.desc.equals("(Lcom/mojang/brigadier/CommandDispatcher;)V")){
                    for(var ins:m.instructions.toArray())if(ins.getOpcode()==Opcodes.RETURN){
                        var hook=new InsnList();hook.add(new VarInsnNode(Opcodes.ALOAD,0));
                        hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC,H,"register","(Lcom/mojang/brigadier/CommandDispatcher;)V",false));
                        m.instructions.insertBefore(ins,hook);reg++;
                    }
                }
                if(m.name.equals("lambda$help$0"))for(var ins:m.instructions.toArray())if(ins instanceof LdcInsnNode x&&x.cst instanceof String t&&t.contains("/cmend wave <1..7>")){
                    x.cst=t.replace("/cmend wave <1..7>","/cmend wave clear — сброс текущей волны; /cmend wave <1..7>");help++;
                }
            }
            one(reg,"registration");one(help,"help");
        }else if(node.name.equals(R)){
            int cleanup=0,save=0,journal=0,manual=0;
            for(var m:node.methods)if(m.name.equals("resumeWhenArenaReady")&&m.desc.equals("()V")){
                for(var ins:m.instructions.toArray()){
                    if(ins instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.PUTFIELD&&f.owner.equals(R)&&f.name.equals("journal")&&f.desc.equals("L"+P+"BlockJournal;")){
                        var hook=new InsnList();hook.add(new VarInsnNode(Opcodes.ALOAD,0));
                        hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC,H,"resumeJournal","(L"+P+"BlockJournal;L"+R+";)L"+P+"BlockJournal;",false));
                        m.instructions.insertBefore(ins,hook);journal++;
                    }
                    if(!(ins instanceof MethodInsnNode call)||!call.owner.equals(R))continue;
                    if(call.name.equals("cleanup")&&call.desc.equals("(ZZ)Z")){
                        m.instructions.set(call,new MethodInsnNode(Opcodes.INVOKESTATIC,H,"resumeCleanup","(L"+R+";ZZ)Z",false));
                        cleanup++;
                    }else if(call.name.equals("save")&&call.desc.equals("()Z")){
                        m.instructions.set(call,new MethodInsnNode(Opcodes.INVOKESTATIC,H,"resumeSave","(L"+R+";)Z",false));save++;
                    }
                }
            }
            for(var m:node.methods)if(m.name.equals("wave")&&m.desc.equals("(Lnet/minecraft/server/level/ServerPlayer;I)I")){
                for(var ins:m.instructions.toArray())if(ins instanceof MethodInsnNode call&&call.owner.equals(R)&&call.name.equals("cleanup")&&call.desc.equals("(Z)Z")){
                    m.instructions.set(call,new MethodInsnNode(Opcodes.INVOKESTATIC,H,"manualWaveCleanup","(L"+R+";Z)Z",false));manual++;
                }
            }
            one(cleanup,"resume cleanup");one(save,"resume save");one(journal,"resume journal");one(manual,"manual wave cleanup");
        }else throw new IllegalArgumentException("unexpected input class "+node.name);
        var write=new ClassWriter(read,ClassWriter.COMPUTE_MAXS);node.accept(write);
        Files.createDirectories(out.getParent());Files.write(out,write.toByteArray());
    }
}