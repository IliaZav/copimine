import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Target-specific patch: preserves visual changes already present in all other methods. */
public final class PatchWaveOneHorde implements Opcodes {
    static final String SCENE="me/copimine/fabric/WaveOneScene";
    static final String SERVICE="me/copimine/fabric/event/RiftService";
    static final String HELPER="me/copimine/fabric/event/WaveOneHordeBudget";
    static final String BEGIN="(L"+SERVICE+";Lnet/minecraft/server/level/ServerLevel;Lme/copimine/fabric/RiftMobs$Carrier;)V";
    static final String UPDATE="(L"+SERVICE+";Lnet/minecraft/server/level/ServerLevel;JILnet/minecraft/world/phys/Vec3;Ljava/util/List;)V";

    public static void main(String[] args) throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("escort|hunters|damage input.class output.class");
        String op=args[0];
        Path input=Path.of(args[1]), output=Path.of(args[2]);
        var reader=new ClassReader(Files.readAllBytes(input));
        var node=new ClassNode();reader.accept(node,0);
        switch(op) {
            case "escort" -> {
                must(node.name.equals("me/copimine/fabric/event/WaveOneRitual"),"wrong class");
                replaceCount(node,"begin",BEGIN,"escortCount","escorts",0);
            }
            case "hunters" -> {
                must(node.name.equals("me/copimine/fabric/event/ChargePursuit"),"wrong class");
                replaceCount(node,"update",UPDATE,"huntCount","hunters",1);
            }
            case "damage" -> {
                must(node.name.equals("me/copimine/fabric/RiftServer"),"wrong class");
                removeDamageInterrupt(node);
            }
            default -> throw new IllegalArgumentException(op);
        }
        // Inserted operand is entirely consumed before any frame boundary.
        // Preserve existing frames and compute only maximals; no unrelated transformations.
        var writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);node.accept(writer);
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.write(output,writer.toByteArray());
        System.out.println("PATCHED "+op+" "+node.name);
    }

    static void replaceCount(ClassNode node,String method,String desc,String old,String replacement,int serviceLocal) {
        int hits=0, methods=0;
        for(var m:node.methods) if(m.name.equals(method)&&m.desc.equals(desc)){
            methods++;
            for(var i:m.instructions.toArray()) if(i instanceof MethodInsnNode x
                &&x.getOpcode()==INVOKESTATIC&&x.owner.equals(SCENE)&&x.name.equals(old)&&x.desc.equals("(II)I")){
                m.instructions.insertBefore(x,new VarInsnNode(ALOAD,serviceLocal));
                x.owner=HELPER;x.name=replacement;x.desc="(IIL"+SERVICE+";)I";hits++;
            }
        }
        must(methods==1&&hits==1, "ABI mismatch "+method+" matches="+methods+" calls="+hits);
    }
    // ONLY the after-damage listener's explicit touch of chargeHold is removed.
    // Disconnect still calls RiftService.interruptChargeDelivery, and tickChargeDeliveries
    // still enforces a living participant, same genuine item, holding it and valid range.
    static void removeDamageInterrupt(ClassNode node) {
        String desc="(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;FFZ)V";
        int hits=0,methods=0;
        for(var m:node.methods) if(m.name.equals("lambda$onInitializeServer$2")&&m.desc.equals(desc)){
            methods++;
            for(var i:m.instructions.toArray()) if(i instanceof MethodInsnNode x && x.getOpcode()==INVOKEVIRTUAL
                &&x.owner.equals(SERVICE)&&x.name.equals("interruptChargeDelivery")
                &&x.desc.equals("(Lnet/minecraft/server/level/ServerPlayer;)V")){
                var prev=x.getPrevious();var get=prev.getPrevious();
                must(prev instanceof VarInsnNode v && v.getOpcode()==ALOAD&&v.var==5,"damage player ABI");
                must(get instanceof MethodInsnNode y&&y.getOpcode()==INVOKESTATIC&&y.owner.equals(SERVICE)
                    && y.name.equals("get")&&y.desc.equals("()L"+SERVICE+";"),"damage service ABI");
                m.instructions.remove(get);m.instructions.remove(prev);m.instructions.remove(x);hits++;
            }
        }
        must(methods==1&&hits==1,"damage ABI mismatch methods="+methods+" calls="+hits);
    }
    static void must(boolean condition,String message){if(!condition)throw new IllegalStateException(message);}
}
