import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
public class BossReviewBind implements Opcodes{
    static final String E="me/copimine/fabric/event/", H=E+"EarlyCombat",S=E+"GuardianDirector$Skill";
    static final String[] targets={E+"GuardianDirector",E+"GuardianDirector$Cast",E+"GuardianStrikes"};
    static void patch(ClassNode c){
        int f=0,walk=0,damage=0,recover=0,magic=0,admin=0;
        for(var m:c.methods){
            for(var i:m.instructions.toArray()){
                if(i instanceof FieldInsnNode x&&x.getOpcode()==GETFIELD&&x.owner.equals(S)&&Set.of("ticks","impact").contains(x.name)){
                    m.instructions.set(i,new MethodInsnNode(INVOKESTATIC,H,x.name,"(L"+S+";)I",false));f++;
                }
                if(i instanceof MethodInsnNode x&&x.getOpcode()==INVOKESTATIC&&x.owner.equals(E+"CalderaDuel")&&x.name.equals("walk")&&m.name.equals("move")){
                    x.owner=H;walk++;
                }
                if(i instanceof MethodInsnNode x&&x.getOpcode()==INVOKESTATIC&&x.owner.equals(E+"GuardianCadence")&&x.desc.equals("(JJI)J")&&Set.of("recover","magic").contains(x.name)){
                    x.owner=H;if(x.name.equals("magic"))magic++;else recover++;
                }
            }
            if(c.name.equals(E+"RiftService")&&m.name.equals("damage")&&m.desc.equals("(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/Entity;D)Z")){
                var p=new InsnList();p.add(new VarInsnNode(DLOAD,3));p.add(new VarInsnNode(ALOAD,2));
                p.add(new MethodInsnNode(INVOKESTATIC,H,"outgoing","(DLnet/minecraft/world/entity/Entity;)D",false));p.add(new VarInsnNode(DSTORE,3));m.instructions.insert(p);m.maxStack=Math.max(3,m.maxStack);damage++;
            }
            if(c.name.equals(E+"EventAdminCommands")&&m.name.equals("cmdDamage")&&m.desc.equals("(Lnet/minecraft/commands/CommandSourceStack;F)I")){
                var p=new InsnList();var l=new LabelNode();p.add(new VarInsnNode(ALOAD,0));p.add(new VarInsnNode(FLOAD,1));p.add(new MethodInsnNode(INVOKESTATIC,H,"adminFinal",m.desc,false));p.add(new InsnNode(DUP));p.add(new JumpInsnNode(IFLT,l));p.add(new InsnNode(IRETURN));p.add(l);p.add(new FrameNode(F_SAME1,0,null,1,new Object[]{INTEGER}));p.add(new InsnNode(POP));m.instructions.insert(p);m.maxStack=Math.max(2,m.maxStack);admin++;
            }
        }
        var shape=List.of(f,walk,damage,recover,magic,admin);
        var expected=Map.of(E+"RiftService",List.of(7,1,1,0,0,0),E+"EventAdminCommands",List.of(0,0,0,0,0,1),E+"GuardianDirector",List.of(3,0,0,1,2,0),E+"GuardianDirector$Cast",List.of(1,0,0,0,0,0),E+"GuardianStrikes",List.of(11,0,0,0,0,0));
        ReviewBind.require(shape.equals(expected.get(c.name)),"wrong baseline "+c.name+" "+shape);
    }
}
