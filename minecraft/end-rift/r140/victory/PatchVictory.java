import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Only known R139 presentation methods. Server and packet data stay intact. */
public final class PatchVictory {
    static final String P="me/copimine/client/",CUE="me/copimine/fabric/SealVictoryTimeline$Cue";
    static void delegate(MethodNode m,String name) {
        m.instructions.clear(); m.tryCatchBlocks.clear(); if(m.localVariables!=null)m.localVariables.clear();
        int slot=0;
        for(var t:Type.getArgumentTypes(m.desc)){m.instructions.add(new VarInsnNode(t.getOpcode(ILOAD),slot));slot+=t.getSize();}
        m.instructions.add(new MethodInsnNode(INVOKESTATIC,P+"VictoryAsh",name,m.desc,false));
        m.instructions.add(new InsnNode(Type.getReturnType(m.desc).getOpcode(IRETURN)));
    }
    static AbstractInsnNode next(AbstractInsnNode i){do{i=i.getNext();}while(i!=null&&i.getOpcode()<0);return i;}
    public static void main(String[] args)throws Exception{
        var cr=new ClassReader(Files.readAllBytes(Path.of(args[0])));var cn=new ClassNode();cr.accept(cn,0);
        int hit=0,expected=1;
        for(var m:cn.methods) {
            if(cn.name.equals(CUE)&&m.name.equals("<clinit>")){
                expected=2;
                for(var i:m.instructions)if(i instanceof IntInsnNode x&&x.operand==240){x.operand=284;hit++;}
            }
            if(cn.name.equals("me/copimine/fabric/event/SealArenaPresentation")&&m.name.equals("advanceVictory")){
                for(var i:m.instructions)if(i instanceof MethodInsnNode x&&x.owner.equals("me/copimine/fabric/event/RiftEffects")&&x.name.equals("victorySound")){
                    x.owner="me/copimine/fabric/event/VictoryAshCue";x.name="sound";hit++;
                }
            }
            if(cn.name.equals(P+"Devour")&&m.name.equals("select")){delegate(m,"select");hit++;}
            if(cn.name.equals(P+"VictoryConsume")&&m.name.equals("hidden")){delegate(m,"hidden");hit++;}
            if(cn.name.equals(P+"VictoryCinemaPath")&&m.name.equals("sample")){delegate(m,"shot");hit++;}
            if(cn.name.equals(P+"VictorySkyVortex")&&m.name.equals("emit")){delegate(m,"render");hit++;}
            if(cn.name.equals(P+"VictorySpace")&&m.name.equals("strength")){
                for(var i:m.instructions)if(i instanceof LdcInsnNode x && x.cst.equals(.88d)){x.cst=.18d;hit++;}
            }
            if(cn.name.equals(P+"SealVictoryRenderer")){
                expected=3;
                if(m.name.equals("body")){
                    for(var i:m.instructions)if(i instanceof MethodInsnNode call&&call.owner.equals(P+"Devour")&&call.name.equals("body")){
                        call.owner=P+"VictoryAsh";hit++;
                    }
                }
                if(m.name.equals("lambda$register$0")){
                    for(var i:m.instructions.toArray())if(i instanceof FieldInsnNode fld&&fld.getOpcode()==GETSTATIC&&fld.owner.equals(CUE)){
                        var a=next(i);if(!(a instanceof FieldInsnNode f)||!f.owner.equals(CUE)||!f.name.equals("start")||f.getOpcode()!=GETFIELD)throw new IllegalStateException("unknown victory gate");
                        if(fld.name.equals("IMPACT")){
                            // Allow all authored tentacle ash frames before the legacy IMPACT cue.
                            m.instructions.set(i,new InsnNode(ICONST_0));m.instructions.remove(a);hit++;
                        }else if(fld.name.equals("QUIET")){
                            // Let the existing expanding blast fade naturally through the quiet clock.
                            fld.name="COMPLETE";hit++;
                        }
                    }
                }
            }
        }
        if(hit!=expected)throw new IllegalStateException(cn.name+" edited "+hit+" expected "+expected);
        var cw=new ClassWriter(cr,ClassWriter.COMPUTE_MAXS);cn.accept(cw);Files.write(Path.of(args[1]),cw.toByteArray());
    }
}
