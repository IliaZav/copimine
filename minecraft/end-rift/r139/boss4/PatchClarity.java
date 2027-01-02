import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Per-method (not whole historical-class) changes, gated on the known release hash by build.py. */
public final class PatchClarity {
    static final String P="me/copimine/client/", V="Lnet/minecraft/world/phys/Vec3;";
    static void delegate(MethodNode m,String name) {
        m.instructions.clear(); m.tryCatchBlocks.clear(); if(m.localVariables!=null)m.localVariables.clear();
        int slot=0;
        for(var t:Type.getArgumentTypes(m.desc)){m.instructions.add(new VarInsnNode(t.getOpcode(ILOAD),slot));slot+=t.getSize();}
        m.instructions.add(new MethodInsnNode(INVOKESTATIC,P+"SealClarity",name,m.desc,false));m.instructions.add(new InsnNode(RETURN));
    }
    static int replace(MethodNode m,double from,double to){
        int n=0;
        for(var i:m.instructions)if(i instanceof LdcInsnNode x && x.cst.equals(from)){x.cst=to;n++;}
        return n;
    }
    static void once(MethodNode m,double f,double t){if(replace(m,f,t)!=1)throw new IllegalStateException(m.name+" !=1: "+f);}
    static int nextOp(AbstractInsnNode i){ do{i=i.getNext();}while(i!=null && i.getOpcode()<0); return i==null?-1:i.getOpcode(); }
    static void ints(MethodNode m,int f,int t,int count){
        int n=0;for(var i:m.instructions){
            if(i instanceof LdcInsnNode x&&x.cst.equals(f)){x.cst=t;n++;}
            else if(i instanceof IntInsnNode x&&x.operand==f){x.operand=t;n++;}
        }
        if(n!=count)throw new IllegalStateException(m.name+" int "+f+" "+n);
    }
    public static void main(String[] args)throws Exception{
        var cr=new ClassReader(Files.readAllBytes(Path.of(args[0])));var cn=new ClassNode();cr.accept(cn,0);
        int hit=0,expected=1;
        for(var m:cn.methods) {
            if(cn.name.equals(P+"PhaseFourSpectacle") && m.name.equals("combat")){delegate(m,"combat");hit++;}
            if(cn.name.equals(P+"AbyssalSpecialRenderer")){
                expected=2;
                if(m.name.equals("drawCrossRibbons")){once(m,.58,.17);once(m,.28,.085);

                    hit++;}
                if(m.name.equals("drawImplosionRibbons")){once(m,.54,.17);int f=0; for(var i:m.instructions)if(i instanceof LdcInsnNode x && x.cst.equals(.25) && nextOp(i)==DMUL){x.cst=.085;f++;} if(f!=1)throw new IllegalStateException("ring opacity site "+f);hit++;}
            }
            if(cn.name.equals(P+"VictorySkyVortex")&&m.name.equals("ejecta")){
                once(m,1.65,.85);once(m,6.8,3.8);ints(m,156,62,1);ints(m,65,35,1);
                // Keep one closing ring and fragments, suppress the large, opaque white billboard.
                for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode call&&call.name.equals("c")&&call.desc.equals("(ID)I")){
                    var arg=i.getPrevious();var rgb=arg.getPrevious();
                    if(rgb instanceof LdcInsnNode v && (v.cst.equals(0xffffff)||v.cst.equals(0xfff0ff))){
                        var x=new InsnList();x.add(new LdcInsnNode(v.cst.equals(0xffffff)?.10:.32));x.add(new InsnNode(DMUL));m.instructions.insertBefore(i,x);hit++;
                    }
                }
                expected=2;
            }
            if(cn.name.equals(P+"input/SealSceneCameraMixin")&&m.name.equals("copimine$sealView")){
                var ops=m.instructions.toArray();int slot=m.maxLocals++;
                for(var i:ops) if(i instanceof MethodInsnNode call&&call.name.equals("setPosition")&&call.desc.equals("("+V+")V")){
                    var x=new InsnList();x.add(new VarInsnNode(ALOAD,0));x.add(new FieldInsnNode(GETFIELD,cn.name,"detached","Z"));
                    x.add(new VarInsnNode(ALOAD,0));x.add(new MethodInsnNode(INVOKEVIRTUAL,cn.name,"position","()"+V,false));
                    x.add(new VarInsnNode(ALOAD,3));x.add(new MethodInsnNode(INVOKEVIRTUAL,P+"SealSceneCamera$View","eye","()"+V,false));
                    x.add(new MethodInsnNode(INVOKESTATIC,P+"SealClarity","detached","(Z"+V+V+")Z",false));
                    x.add(new VarInsnNode(ISTORE,slot));m.instructions.insertBefore(i,x);hit++;
                }
                for(var i:ops)if(i instanceof FieldInsnNode fld&&fld.getOpcode()==PUTFIELD&&fld.name.equals("detached")&&i.getPrevious().getOpcode()==ICONST_1){
                    m.instructions.set(i.getPrevious(),new VarInsnNode(ILOAD,slot));hit++;}
                expected=2;
            }
        }
        if(hit!=expected)throw new IllegalStateException(cn.name+" edited "+hit+" expected "+expected);
        var cw=new ClassWriter(cr,ClassWriter.COMPUTE_MAXS);cn.accept(cw);Files.write(Path.of(args[1]),cw.toByteArray());
    }
}
