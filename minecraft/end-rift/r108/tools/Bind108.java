import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class Bind108 implements Opcodes {
    static final String E="me/copimine/fabric/event/", C=E+"CmEndCommands", R=E+"RiftService", P="net/minecraft/server/level/ServerPlayer", S="me/copimine/fabric/RiftMobs$Structure", CORE="me/copimine/fabric/RiftMobs$Core", RESULT="net/minecraft/world/InteractionResult";
    static MethodInsnNode call(String name,String desc){return new MethodInsnNode(INVOKESTATIC,C,name,desc,false);}
    static MethodNode method(ClassNode n,String name,String desc){var list=n.methods.stream().filter(m->m.name.equals(name)&&(desc==null||m.desc.equals(desc))).toList();if(list.size()!=1)throw new IllegalStateException(n.name+" "+name+" "+list.size());return list.getFirst();}
    static void guard(MethodNode m,InsnList load,String name,String desc){var l=new LabelNode();load.add(call(name,desc));load.add(new JumpInsnNode(IFNE,l));load.add(new InsnNode(ICONST_0));load.add(new InsnNode(IRETURN));load.add(l);load.add(new FrameNode(F_SAME,0,null,0,null));m.instructions.insert(load);}
    static void scaleRoster(MethodNode m,int count){int n=0;for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode mi && mi.owner.equals("java/util/LinkedHashSet")&&mi.name.equals("size")&&mi.desc.equals("()I")){var prev=i.getPrevious();while(prev!=null&&prev.getOpcode()<0)prev=prev.getPrevious();if(prev instanceof FieldInsnNode f&&f.name.equals("roster")){m.instructions.insert(i,call("planned","(I)I"));n++;}}if(n!=count)throw new IllegalStateException(m.name+" roster sites="+n);}
    static void scaleField(MethodNode m,String field,int count){int n=0;for(var i:m.instructions.toArray())if(i instanceof FieldInsnNode f&&f.getOpcode()==GETFIELD&&f.name.equals(field)&&f.desc.equals("I")){m.instructions.insert(i,call("planned","(I)I"));n++;}if(n!=count)throw new IllegalStateException(m.name+" field sites="+n);}
    static ClassNode read(ZipFile zip,String n)throws Exception{var c=new ClassNode();new ClassReader(zip.getInputStream(zip.getEntry(n+".class"))).accept(c,0);return c;}
    static void write(Path out,ClassNode n)throws Exception{ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);n.accept(w);Path p=out.resolve(n.name+".class");Files.createDirectories(p.getParent());Files.write(p,w.toByteArray());System.out.println("PATCH "+n.name);}
    public static void main(String[] args)throws Exception{Path out=Path.of(args[1]);try(var z=new ZipFile(args[0])){
        ClassNode pre=read(z,E+"CombatStartPreflight");var m=method(pre,"canStart","(L"+R+";L"+P+";)Z");var l=new InsnList();l.add(new VarInsnNode(ALOAD,0));l.add(new VarInsnNode(ALOAD,1));guard(m,l,"canStart","(L"+R+";L"+P+";)Z");write(out,pre);
        ClassNode route=read(z,E+"DungeonRiftEntry");guard(method(route,"before","()Z"),new InsnList(),"routeEnabled","()Z");write(out,route);
        ClassNode r=read(z,R);m=method(r,"tickStructure","(L"+S+";)V");l=new InsnList();l.add(new VarInsnNode(ALOAD,0));l.add(new VarInsnNode(ALOAD,1));l.add(call("idleTick","(L"+R+";L"+S+";)V"));m.instructions.insert(l);
        for(String n:List.of("start","startEmpty")){m=method(r,n,null);for(var i:m.instructions.toArray())if(i.getOpcode()==IRETURN){l=new InsnList();l.add(new VarInsnNode(ALOAD,0));l.add(call("onStartReturn","(IL"+R+";)I"));m.instructions.insertBefore(i,l);}}
        for(String n:List.of("spawnWaveTwoGroup","tickGarrison","spawnRam","spawnBoss","targetFor"))scaleRoster(method(r,n,null),1);write(out,r);
        ClassNode core=read(z,CORE);m=method(core,"interact",null);l=new InsnList();l.add(new VarInsnNode(ALOAD,0));l.add(new VarInsnNode(ALOAD,1));l.add(new VarInsnNode(ALOAD,2));l.add(call("idleInteract","(L"+CORE+";Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)L"+RESULT+";"));l.add(new InsnNode(DUP));var fall=new LabelNode();l.add(new JumpInsnNode(IFNULL,fall));l.add(new InsnNode(ARETURN));l.add(fall);l.add(new FrameNode(F_SAME1,0,null,1,new Object[]{RESULT}));l.add(new InsnNode(POP));m.instructions.insert(l);write(out,core);
        ClassNode one=read(z,E+"WaveOneRitual");scaleRoster(method(one,"begin",null),1);write(out,one);
        ClassNode three=read(z,E+"WaveThreePortalEncounter");scaleField(method(three,"restoreDebts",null),"rosterSize",1);scaleField(method(three,"admitOne",null),"rosterSize",1);write(out,three);
        ClassNode bridge=read(z,E+"ArenaPhaseBridge");m=method(bridge,"beforeTick",null);int waitSites=0;
        for(var i:m.instructions.toArray())if(i instanceof LdcInsnNode ldc && "outer chunk lease timed out".equals(ldc.cst)){
            var j=i.getNext();while(j!=null&&j.getOpcode()<0)j=j.getNext();
            if(!(j instanceof MethodInsnNode mi)||!mi.owner.equals(bridge.name)||!mi.name.equals("ok"))throw new IllegalStateException("bridge lease validation site");
            j=j.getNext();while(j!=null&&j.getOpcode()<0)j=j.getNext();
            if(j==null||j.getOpcode()!=ICONST_1)throw new IllegalStateException("bridge success return");
            l=new InsnList();l.add(new FieldInsnNode(GETSTATIC,bridge.name,"active","L"+bridge.name+";"));l.add(new FieldInsnNode(GETFIELD,bridge.name,"ready","Z"));l.add(new VarInsnNode(ALOAD,0));l.add(call("bridgeMayTick","(ZL"+R+";)Z"));
            m.instructions.insertBefore(j,l);m.instructions.remove(j);waitSites++;
        }
        if(waitSites!=1)throw new IllegalStateException("bridge wait sites="+waitSites);write(out,bridge);
        ClassNode four=read(z,E+"WaveFourEncounter"); // third roster use is diagnostic only; patch only the two actual rule calls.
        int n=0;m=method(four,"open",null);for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode mi&&mi.owner.equals("me/copimine/fabric/WaveFourRules")&&(mi.name.equals("count")||mi.name.equals("liveLimit"))){m.instructions.insertBefore(i,call("planned","(I)I"));n++;}if(n!=2)throw new IllegalStateException("wave4 sites "+n);write(out,four);
    }}
}
