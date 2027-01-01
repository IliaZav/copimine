import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Pinned R134 method-scoped patch. Only WaveOneRitual.tick is changed, never roster/damage/custody. */
public final class PatchWaveOneVisual implements Opcodes {
    static final String SCENE="me/copimine/fabric/event/WaveOneRitual$Scene";
    static final String RITUAL="me/copimine/fabric/event/WaveOneRitual";
    static final String FX="me/copimine/fabric/event/WaveOneImpactFx";
    static final String VEC="Lnet/minecraft/world/phys/Vec3;";
    static final String PARTICLES="net/minecraft/core/particles/ParticleTypes";
    static AbstractInsnNode prev(AbstractInsnNode p){do p=p.getPrevious();while(p!=null&&p.getOpcode()<0);return p;}
    static AbstractInsnNode next(AbstractInsnNode p){do p=p.getNext();while(p!=null&&p.getOpcode()<0);return p;}
    static boolean var(AbstractInsnNode n,int op,int id){return n instanceof VarInsnNode v&&v.getOpcode()==op&&v.var==id;}
    static boolean num(AbstractInsnNode n,int x){return n instanceof IntInsnNode i&&i.operand==x;}
    static boolean ldc(AbstractInsnNode n,double x){return n instanceof LdcInsnNode l&&l.cst instanceof Double d&&d==x;}
    static boolean field(AbstractInsnNode n,String name){return n instanceof FieldInsnNode f&&f.getOpcode()==GETSTATIC&&f.owner.equals(PARTICLES)&&f.name.equals(name);}
    static boolean call(AbstractInsnNode n,String method){return n instanceof MethodInsnNode m&&m.getOpcode()==INVOKESTATIC&&m.owner.equals(RITUAL)&&m.name.equals(method);}
    static void req(boolean b,String m){if(!b)throw new IllegalStateException(m);}
    static void mainPatch(Path input,Path output)throws Exception{
        ClassReader cr=new ClassReader(Files.readAllBytes(input));ClassNode cn=new ClassNode();cr.accept(cn,0);
        req(cn.name.equals(RITUAL),"Unexpected class");
        MethodNode tick=cn.methods.stream().filter(m->m.name.equals("tick")&&m.desc.equals("(L"+SCENE+";Lme/copimine/fabric/event/RiftService;)V")).findFirst().orElseThrow();
        int burst=0,puff=0,scale=0;
        for(var n:tick.instructions.toArray()){
            if(field(n,"REVERSE_PORTAL")&&var(next(n),ALOAD,3)&&num(next(next(n)),44)){
                var start=prev(n);var load=next(n);var count=next(load);var spread=next(count);var speed=next(spread);var stop=next(speed);
                req(var(start,ALOAD,0)&&ldc(spread,.65)&&ldc(speed,.14)&&call(stop,"particles"),"R134 impact sequence drift");
                var list=new InsnList();
                list.add(new VarInsnNode(ALOAD,0));
                list.add(new FieldInsnNode(GETFIELD,SCENE,"world","Lnet/minecraft/server/level/ServerLevel;"));
                list.add(new VarInsnNode(ALOAD,3));
                list.add(new VarInsnNode(ALOAD,0));
                list.add(new FieldInsnNode(GETFIELD,SCENE,"core",VEC));
                list.add(new VarInsnNode(ALOAD,0));
                list.add(new FieldInsnNode(GETFIELD,SCENE,"cycle","I"));
                list.add(new MethodInsnNode(INVOKESTATIC,FX,"burst","(Lnet/minecraft/server/level/ServerLevel;"+VEC+VEC+"I)V",false));
                tick.instructions.insertBefore(start,list);
                for(AbstractInsnNode cur=start;cur!=null;){var after=cur.getNext();tick.instructions.remove(cur);if(cur==stop)break;cur=after;}
                burst++;
            }else if(field(n,"PORTAL")){
                // Existing repeated post-impact cloud used 81..157; shorten *only* its upper limit.
                AbstractInsnNode q=n;
                for(int i=0;i<13&&q!=null;i++,q=prev(q)){
                    if(num(q,157)&&next(q) instanceof JumpInsnNode j&&j.getOpcode()==IF_ICMPGE){
                        ((IntInsnNode)q).operand=100;puff++;break;
                    }
                }
            }else if(ldc(n,60.0)){
                req(next(n).getOpcode()==DDIV&&next(next(n)) instanceof MethodInsnNode m&&m.owner.equals("me/copimine/fabric/WaveOneScene")&&m.name.equals("ease"),"Growth curve ABI drift");
                ((LdcInsnNode)n).cst=18.0;scale++;
            }
        }
        req(burst==1&&puff==1&&scale==1,"Patch counts "+burst+"/"+puff+"/"+scale);
        ClassWriter wr=new ClassWriter(cr,ClassWriter.COMPUTE_MAXS);cn.accept(wr);Files.write(output,wr.toByteArray());
        System.out.println("W1_VISUAL_PATCH burst=1 decay=1 scale=1; original shared scene ages preserved");
    }
    public static void main(String[] args)throws Exception {mainPatch(Path.of(args[0]),Path.of(args[1]));}
}
