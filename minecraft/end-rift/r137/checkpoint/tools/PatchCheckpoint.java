import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class PatchCheckpoint implements Opcodes {
    static final String SERVICE="me/copimine/fabric/event/RiftService";
    static final String CHANNEL="me/copimine/fabric/event/ChargeChannel";
    static final String SERVER="me/copimine/fabric/event/CheckpointServer";
    static final String PLAYER="net/minecraft/server/level/ServerPlayer";
    static final String WORLD="net/minecraft/server/level/ServerLevel";
    static final String PHASE="me/copimine/endevent/domain/EventPhase";
    static final String STATE="me/copimine/fabric/Protocol$State";
    static final String LOCAL="net/minecraft/client/player/LocalPlayer";
    static final String HUD="me/copimine/client/CheckpointHud";
    static final String UUID="Ljava/util/UUID;";
    static final String HOLDARGS="("+UUID+"Ljava/lang/String;";
    static String obj(String c){return "L"+c+";";}
    static void req(boolean b,String why){if(!b)throw new IllegalStateException(why);}
    static MethodNode method(ClassNode n,String name,String desc){
        var matches=n.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).toList();
        req(matches.size()==1,name+" ABI");return matches.getFirst();
    }
    static MethodInsnNode call(MethodNode m,String owner,String name,String desc){
        var list=java.util.Arrays.stream(m.instructions.toArray()).filter(i->i instanceof MethodInsnNode x&&x.owner.equals(owner)&&x.name.equals(name)&&x.desc.equals(desc)).map(i->(MethodInsnNode)i).toList();
        req(list.size()==1,m.name+" calls "+name+" "+list.size());return list.getFirst();
    }
    static VarInsnNode aload(int var){return new VarInsnNode(ALOAD,var);}
    static FieldInsnNode field(String n,String d){return new FieldInsnNode(GETFIELD,SERVICE,n,d);}
    static void addCore(InsnList a){a.add(aload(0));a.add(field("coreId",UUID));a.add(aload(0));a.add(field("generation","J"));}
    static InsnList sync(int local){var a=new InsnList();a.add(aload(0));a.add(aload(local));a.add(new InsnNode(ICONST_0));a.add(new MethodInsnNode(INVOKEVIRTUAL,SERVICE,"state","("+obj(PLAYER)+"Z)V",false));return a;}
    static InsnList prune(){
        var a=new InsnList();a.add(aload(0));a.add(field("chargeHold",obj(CHANNEL)));a.add(aload(0));a.add(aload(1));addCore(a);
        a.add(new MethodInsnNode(INVOKESTATIC,SERVER,"prune","("+obj(CHANNEL)+obj(SERVICE)+obj(WORLD)+UUID+"J)V",false));return a;
    }
    static AbstractInsnNode prev(AbstractInsnNode x){do{x=x.getPrevious();}while(x!=null&&x.getOpcode()<0);return x;}
    static AbstractInsnNode next(AbstractInsnNode x){do{x=x.getNext();}while(x!=null&&x.getOpcode()<0);return x;}
    static boolean var(AbstractInsnNode x,int op,int v){return x instanceof VarInsnNode n&&n.getOpcode()==op&&n.var==v;}
    static void service(ClassNode c){
        req(c.name.equals(SERVICE),"service class");
        var begin=method(c,"beginChargeDelivery","("+obj(PLAYER)+"Lnet/minecraft/world/InteractionHand;)I");
        var start=call(begin,CHANNEL,"start",HOLDARGS+")V");
        var target=new InsnList();addCore(target);begin.instructions.insertBefore(start,target);start.desc=HOLDARGS+UUID+"J)V";
        begin.instructions.insert(start,sync(1));

        var cancel=method(c,"cancelChargeDelivery","("+obj(PLAYER)+")V");
        var remove=call(cancel,CHANNEL,"remove","("+UUID+")Z");
        remove.name="pause";
        var pop=next(remove);req(pop.getOpcode()==POP,"cancel pop ABI");
        var j=java.util.Arrays.stream(cancel.instructions.toArray()).filter(x->x.getOpcode()==IFNULL).map(x->(JumpInsnNode)x).findFirst().orElse(null);
        // Original null check is IFNULL or IFNONNULL with short return. Reuse its target when it is the return.
        if(j==null){
            j=java.util.Arrays.stream(cancel.instructions.toArray()).filter(x->x.getOpcode()==IFNONNULL).map(x->(JumpInsnNode)x).findFirst().orElseThrow();
            req(next(j.label).getOpcode()==RETURN,"cancel existing return target");
        }
        req(next(j.label).getOpcode()==RETURN,"cancel return ABI");
        var check=new InsnList();check.add(new JumpInsnNode(IFEQ,j.label));check.add(sync(1));
        cancel.instructions.insertBefore(pop,check);cancel.instructions.remove(pop);

        var tick=method(c,"tickChargeDeliveries","("+obj(WORLD)+")V");
        var players=call(tick,CHANNEL,"players","()Ljava/util/Set;");
        var get=prev(players);req(get instanceof FieldInsnNode f&&f.name.equals("chargeHold")&&var(prev(get),ALOAD,0),"players receiver");
        tick.instructions.insertBefore(prev(get),prune());
        var pause=call(tick,CHANNEL,"remove","("+UUID+")Z");
        pause.name="pause";
        var after=next(pause);req(after.getOpcode()==POP,"tick pause pop");
        tick.instructions.insert(after,prune());
        var advance=call(tick,CHANNEL,"advance",HOLDARGS+")"+obj(CHANNEL+"$Progress"));
        var ctx=new InsnList();addCore(ctx);tick.instructions.insertBefore(advance,ctx);
        advance.desc=HOLDARGS+UUID+"J)"+obj(CHANNEL+"$Progress");
        // HOLDING path starts immediately after CANCELLED branch's GOTO and target label.
        var cancelled=java.util.Arrays.stream(tick.instructions.toArray()).filter(x->x instanceof FieldInsnNode f&&f.owner.equals(CHANNEL+"$Progress")&&f.name.equals("CANCELLED")).findFirst().orElseThrow();
        var branch=next(cancelled);req(branch instanceof JumpInsnNode&&branch.getOpcode()==IF_ACMPNE,"holding branch");
        var holding=((JumpInsnNode)branch).label;
        var first=next(holding);req(var(first,ALOAD,0),"holding tick ABI");
        tick.instructions.insertBefore(first,sync(4));

        var death=method(c,"recordParticipantDeath","("+obj(PLAYER)+")V");
        var clear=new InsnList();clear.add(aload(0));clear.add(field("chargeHold",obj(CHANNEL)));clear.add(aload(1));clear.add(new MethodInsnNode(INVOKEVIRTUAL,PLAYER,"getUUID","()"+UUID,false));clear.add(new MethodInsnNode(INVOKEVIRTUAL,CHANNEL,"remove","("+UUID+")Z",false));clear.add(new InsnNode(POP));
        death.instructions.insertBefore(death.instructions.getFirst(),clear);

        var state=method(c,"state","("+obj(PLAYER)+"Z)V");
        var ctor=call(state,STATE,"<init>","(JLjava/lang/String;ILjava/lang/String;Ljava/lang/String;IIFLjava/lang/String;Ljava/lang/String;IJ)V");
        AbstractInsnNode flags=prev(ctor);
        while(flags!=null&&!var(flags,ILOAD,5))flags=prev(flags);
        req(flags!=null,"flags local ABI");
        var encode=new InsnList();encode.add(aload(0));encode.add(field("chargeHold",obj(CHANNEL)));encode.add(aload(1));encode.add(aload(0));encode.add(field("phase",obj(PHASE)));
        encode.add(new MethodInsnNode(INVOKESTATIC,SERVER,"flags","(I"+obj(CHANNEL)+obj(PLAYER)+obj(PHASE)+")I",false));
        state.instructions.insert(flags,encode);
    }
    static void hud(ClassNode c){
        req(c.name.equals("me/copimine/client/EventHud"),"hud class");
        var methods=c.methods.stream().filter(m->java.util.Arrays.stream(m.instructions.toArray()).anyMatch(x->x instanceof MethodInsnNode a&&a.owner.equals(LOCAL)&&a.name.equals("getTicksUsingItem"))).toList();
        req(methods.size()==1,"hud use ticks method");var m=methods.getFirst();
        var use=call(m,LOCAL,"isUsingItem","()Z");
        var ticks=call(m,LOCAL,"getTicksUsingItem","()I");
        req(var(prev(use),ALOAD,10)&&var(prev(ticks),ALOAD,10),"hud local ABI");
        var b1=next(use);req(b1 instanceof JumpInsnNode&&b1.getOpcode()==IFEQ,"hud first gate");
        var load=next(b1);req(var(load,ALOAD,10),"hud item load");
        var item=next(load);req(item instanceof MethodInsnNode i&&i.owner.equals(LOCAL)&&i.name.equals("getUseItem"),"hud use item gate");
        var charge=next(item);req(charge instanceof FieldInsnNode f&&f.name.equals("CHARGE"),"hud charge gate");
        var is=next(charge);req(is instanceof MethodInsnNode i&&i.name.equals("is"),"hud item is gate");
        var b2=next(is);req(b2 instanceof JumpInsnNode&&b2.getOpcode()==IFEQ&&((JumpInsnNode)b1).label==((JumpInsnNode)b2).label,"hud second gate target");
        m.instructions.insertBefore(use,aload(5));use.setOpcode(INVOKESTATIC);use.owner=HUD;use.name="visible";use.desc="("+obj(LOCAL)+obj(STATE)+")Z";
        // Removing the CHARGE test switches to the common helper; no frame boundary lies inside this sequence.
        for(AbstractInsnNode x=load;;){var n=x.getNext();req(x.getOpcode()>=0,"unexpected hud frame/label");m.instructions.remove(x);if(x==b2)break;x=n;}
        m.instructions.insertBefore(ticks,aload(5));ticks.setOpcode(INVOKESTATIC);ticks.owner=HUD;ticks.name="ticks";ticks.desc="("+obj(LOCAL)+obj(STATE)+")I";
    }
    public static void main(String[] args)throws Exception{
        req(args.length==3,"service|hud input output");
        var reader=new ClassReader(Files.readAllBytes(Path.of(args[1])));var c=new ClassNode();reader.accept(c,0);
        if(args[0].equals("service"))service(c);else if(args[0].equals("hud"))hud(c);else throw new IllegalArgumentException(args[0]);
        var writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);c.accept(writer);
        Files.write(Path.of(args[2]),writer.toByteArray());
        System.out.println("PATCHED "+args[0]);
    }
}
