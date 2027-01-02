import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
/** Exact insertion points; fail closed if the release structure has moved. */
public final class PatchPortal {
    static final String E="me/copimine/fabric/event/", C="me/copimine/client/", MC="net/minecraft/";
    static final String LIST="Ljava/util/List;", MAP="Ljava/util/Map;", LEVEL="L"+MC+"server/level/ServerLevel;", VEC="L"+MC+"world/phys/Vec3;";
    static final String H=E+"WaveThreeHold", P=E+"WaveThreePortalTerrain$Placement", SEAL=E+"PortalSealPulse";
    static final String HOOK="("+LEVEL+VEC+LIST+MAP+"JI)V", EMIT="("+LEVEL+VEC+LIST+LIST+MAP+"JII)V";
    static final String SAMPLE="(IIJDIIDZLme/copimine/client/WaveThreePortalMesh$Floor;"+VEC+"I)Ljava/util/List;";
    static void field(InsnList x,String owner,String name,String desc) {
        x.add(new VarInsnNode(ALOAD,0)); x.add(new FieldInsnNode(GETFIELD,owner,name,desc));
    }
    public static void main(String[] args) throws Exception {
        var n=new ClassNode();new ClassReader(Files.readAllBytes(Path.of(args[0]))).accept(n,0);
        int changes=0;
        if(n.name.equals(H)) {
            if(n.methods.stream().anyMatch(x->x.name.equals("r138$showSeal"))) throw new IllegalStateException("already patched");
            var fn=new MethodNode(ACC_FINAL,"r138$showSeal",HOOK,null,null);
            var ins=fn.instructions;
            ins.add(new VarInsnNode(ALOAD,1));ins.add(new VarInsnNode(ALOAD,2));field(ins,H,"seats",LIST);
            ins.add(new VarInsnNode(ALOAD,3));ins.add(new VarInsnNode(ALOAD,4));ins.add(new VarInsnNode(LLOAD,5));
            ins.add(new VarInsnNode(ILOAD,7));ins.add(new VarInsnNode(ALOAD,0));ins.add(new MethodInsnNode(INVOKEVIRTUAL,H,"progress","()I",false));
            ins.add(new MethodInsnNode(INVOKESTATIC,SEAL,"emit",EMIT,false));ins.add(new InsnNode(RETURN));
            n.methods.add(fn);changes++;
        } else if(n.name.equals(E+"WaveThreePortalEncounter")) {
            for(var fn:n.methods) if(fn.name.equals("tick")) for(var v:fn.instructions.toArray()) {
                if(v instanceof FieldInsnNode f && f.getOpcode()==PUTFIELD && f.owner.equals("me/copimine/fabric/RiftMobs$Portal") && f.name.equals("progress") && f.desc.equals("J") && f.getPrevious().getOpcode()==I2L && f.getPrevious().getPrevious() instanceof MethodInsnNode m && m.owner.equals(H) && m.name.equals("progress")) {
                    var x=new InsnList(); field(x,n.name,"hold","L"+H+";");field(x,n.name,"world",LEVEL);
                    field(x,n.name,"at","L"+P+";"); x.add(new MethodInsnNode(INVOKEVIRTUAL,P,"base","()"+VEC,false));
                    field(x,n.name,"audience",LIST);field(x,n.name,"viewers",MAP);field(x,n.name,"clock","J");
                    x.add(new VarInsnNode(ILOAD,8));x.add(new MethodInsnNode(INVOKEVIRTUAL,H,"r138$showSeal",HOOK,false));
                    fn.instructions.insert(f,x);changes++;
                }
            }
        } else if(n.name.equals(C+"WaveThreePortalRenderer")) {
            for(var fn:n.methods) if(fn.name.equals("draw")) for(var v:fn.instructions.toArray())
                if(v instanceof MethodInsnNode m && m.getOpcode()==INVOKESTATIC && m.owner.equals(C+"WaveThreeRitualMesh") && m.name.equals("sample") && m.desc.equals(SAMPLE)) { m.owner=C+"PortalSealMesh";changes++; }
        }
        if(changes!=1)throw new IllegalStateException("Unexpected injection count "+changes+" "+n.name);
        var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);n.accept(w);Files.write(Path.of(args[1]),w.toByteArray());
    }
}