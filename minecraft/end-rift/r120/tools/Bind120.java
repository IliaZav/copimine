import java.nio.file.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Pass the already computed authoritative signed-rail flag to the visual adapter. No server class changes. */
public final class Bind120 implements Opcodes {
    static final String C="me/copimine/client/", G="me/copimine/fabric/RiftMobs$Guardian";
    static final String OLD="(Ljava/util/List;L"+G+";ILnet/minecraft/world/phys/Vec3;)Ljava/util/List;";
    static final String NEW=OLD.replace(";)Ljava/util/List;",";Z)Ljava/util/List;");
    public static void main(String[] args)throws Exception {
        String path=C+"SealBodySweepClient.class";ClassNode type=new ClassNode();
        try(var z=new ZipFile(args[0])) {new ClassReader(z.getInputStream(z.getEntry(path))).accept(type,0);}
        var method=type.methods.stream().filter(m->m.name.equals("collect")&&m.desc.contains("LevelSubmitContext")).findFirst().orElseThrow();
        int flag=-1, signedCalls=0, adaptCalls=0;
        for(var ins:method.instructions.toArray()) {
            if(ins instanceof MethodInsnNode m&&m.getOpcode()==INVOKESTATIC&&m.owner.equals(C+"SealAscensionLimbs")&&m.name.equals("signed")){
                if(!(ins.getNext() instanceof VarInsnNode store)||store.getOpcode()!=ISTORE)throw new IllegalStateException("signed flag layout changed");
                flag=store.var;signedCalls++;
            }
            if(ins instanceof MethodInsnNode m&&m.getOpcode()==INVOKESTATIC&&m.owner.equals(C+"LivingGrip")&&m.name.equals("adapt")&&m.desc.equals(OLD)){
                if(flag<0)throw new IllegalStateException("no authoritative flag");
                method.instructions.insertBefore(ins,new VarInsnNode(ILOAD,flag));m.desc=NEW;adaptCalls++;
            }
        }
        if(signedCalls!=1||adaptCalls!=1||flag!=38)throw new IllegalStateException("unexpected wiring: "+signedCalls+"/"+adaptCalls+"/"+flag);
        var cw=new ClassWriter(ClassWriter.COMPUTE_MAXS);type.accept(cw);
        Path out=Path.of(args[1]).resolve(path);Files.createDirectories(out.getParent());Files.write(out,cw.toByteArray());
        System.out.println("R120_SIGNED_RAIL_BIND flag="+flag+" sites="+adaptCalls);
    }
}
