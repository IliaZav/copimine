import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class PatchQuality implements Opcodes {
 static final String P="me/copimine/fabric/narcotics/",N=P+"NarcoticsModule",Q=P+"QualityBalance",T=N+"$Trip";
 static final String S="net/minecraft/server/level/ServerPlayer",E="net/minecraft/world/effect/MobEffectInstance";
 static VarInsnNode a(int n){return new VarInsnNode(ALOAD,n);}
 static VarInsnNode i(int n){return new VarInsnNode(ILOAD,n);}
 static MethodInsnNode call(String owner,String name,String desc){return new MethodInsnNode(INVOKESTATIC,owner,name,desc,false);}
 static InsnList seq(AbstractInsnNode... ns){var x=new InsnList();for(var n:ns)x.add(n);return x;}
 static void replace(MethodNode m,AbstractInsnNode... ns){m.instructions.clear();m.tryCatchBlocks.clear();m.localVariables=null;m.visibleLocalVariableAnnotations=null;m.invisibleLocalVariableAnnotations=null;m.instructions.add(seq(ns));}
 static AbstractInsnNode prev(AbstractInsnNode n){do{n=n.getPrevious();}while(n!=null&&n.getOpcode()<0);return n;}
 static AbstractInsnNode next(AbstractInsnNode n){do{n=n.getNext();}while(n!=null&&n.getOpcode()<0);return n;}
 static void removeRange(MethodNode m,AbstractInsnNode first,AbstractInsnNode last){for(var n=first;;){var nx=n.getNext();m.instructions.remove(n);if(n==last)break;n=nx;}}
 static boolean rename(MethodNode m,String oldPart,String replacement){
   for(var x:m.instructions)if(x instanceof LdcInsnNode ld&&ld.cst instanceof String value&&value.contains(oldPart)){ld.cst=replacement;return true;}return false;
 }
 static void patch(ClassNode n){
   int count=0;
   for(var m:n.methods){
     if(n.name.equals(P+"ElixirQuality")&&m.name.equals("life")&&m.desc.equals("(I)F")){
        replace(m,i(0),call(Q,"life","(I)F"),new InsnNode(FRETURN));count++;
     }
     if(n.name.equals(N+"$DrugItem")&&m.name.equals("appendHoverText")){
       replace(m,a(0),new FieldInsnNode(GETFIELD,n.name,"id","Ljava/lang/String;"),a(0),new FieldInsnNode(GETFIELD,n.name,"type","L"+N+"$Narcotic;"),a(1),a(4),call(Q,"tooltip","(Ljava/lang/String;L"+N+"$Narcotic;Lnet/minecraft/world/item/ItemStack;Ljava/util/function/Consumer;)V"),new InsnNode(RETURN));count++;
     }
     if(!n.name.equals(N))continue;
     switch(m.name){
       case "grantRaw" -> {
         m.instructions.insertBefore(m.instructions.getFirst(),seq(a(1),a(2),call(Q,"enhance","(L"+T+";L"+E+";)L"+E+";"),new VarInsnNode(ASTORE,2)));count++;
       }
       case "startTripInternal" -> {
         boolean was=false;
         for(var first:m.instructions)if(first.getOpcode()==ICONST_4){
            var x=next(first);if(!(x instanceof VarInsnNode a)||x.getOpcode()!=ALOAD||a.var!=0)continue;
            var get=next(x);if(!(get instanceof MethodInsnNode g)||!g.owner.equals(S)||!g.name.equals("getRandom"))continue;
            var three=next(get);var rand=next(three);var add=next(rand);
            if(three.getOpcode()!=ICONST_3||!(rand instanceof MethodInsnNode r)||!r.name.equals("nextInt")||add.getOpcode()!=IADD)continue;
            m.instructions.insertBefore(first,seq(i(5),a(0),new MethodInsnNode(INVOKEVIRTUAL,S,"getRandom","()Lnet/minecraft/util/RandomSource;",false),call(Q,"badPhaseCount","(ILnet/minecraft/util/RandomSource;)I")));
            removeRange(m,first,add);was=true;break;
         }
         if(!was)throw new IllegalStateException("roulette count anchor");
         // Existing bad-dose length remains count*100. Null phases tells the ordinary visual lease updater to send remaining whole-dose time.
         boolean phaseNull=false,removedText=false;
         for(var x:m.instructions.toArray())if(x instanceof MethodInsnNode construct&&construct.owner.equals(T)&&construct.name.equals("<init>")&&construct.desc.equals("(L"+S+";I[IL"+N+"$Narcotic;II)V")){
             var phase=prev(prev(prev(prev(x))));
             if(phase instanceof VarInsnNode v&&v.getOpcode()==ALOAD&&v.var==8){m.instructions.set(phase,new InsnNode(ACONST_NULL));phaseNull=true;break;}
         }
         for(var x:m.instructions.toArray())if(x instanceof LdcInsnNode ld&&ld.cst instanceof String t&&t.contains("Безумная алхимическая рулетка")){
             var first=prev(x);var end=next(next(next(x)));
             if(!(first instanceof VarInsnNode v)||v.var!=0||!(end instanceof MethodInsnNode call)||!call.name.equals("sendSystemMessage"))throw new IllegalStateException("bad text anchor");
             removeRange(m,first,end);removedText=true;break;
         }
         if(!phaseNull||!removedText)throw new IllegalStateException("whole-dose visual lease/text anchors");
         count++;
       }
       case "surgeMode" -> {
         replace(m,new LdcInsnNode("ZHUZEVO"),new InsnNode(ARETURN));count++;
       }
       case "surge" -> {
         replace(m,
           new FieldInsnNode(GETSTATIC,N,"trips","Ljava/util/Map;"),a(0),new MethodInsnNode(INVOKEVIRTUAL,S,"getUUID","()Ljava/util/UUID;",false),
           new MethodInsnNode(INVOKEINTERFACE,"java/util/Map","get","(Ljava/lang/Object;)Ljava/lang/Object;",true),new TypeInsnNode(CHECKCAST,T),new VarInsnNode(ASTORE,2),
           a(0),new LdcInsnNode("ZHUZEVO"),a(0),a(2),call(Q,"remaining","(L"+S+";L"+T+";)I"),new InsnNode(ICONST_1),call(N,"sendTripVisual","(L"+S+";Ljava/lang/String;IZ)V"),new InsnNode(RETURN));
         count++;
       }
       case "tickElixirQuirk" -> {
         var old=new LabelNode();var loop=new LabelNode();var done=new LabelNode();int arr=m.maxLocals,idx=arr+1;
         m.instructions.insertBefore(m.instructions.getFirst(),seq(a(2),new FieldInsnNode(GETSTATIC,N+"$Narcotic","ZHUZEVO","L"+N+"$Narcotic;"),new JumpInsnNode(IF_ACMPNE,old),
             a(0),a(1),i(3),call(Q,"tickBad","(L"+S+";L"+T+";I)[L"+E+";"),new VarInsnNode(ASTORE,arr),new InsnNode(ICONST_0),new VarInsnNode(ISTORE,idx),
             loop,i(idx),a(arr),new InsnNode(ARRAYLENGTH),new JumpInsnNode(IF_ICMPGE,done),a(0),a(1),a(arr),i(idx),new InsnNode(AALOAD),call(N,"grantRaw","(L"+S+";L"+T+";L"+E+";)V"),new IincInsnNode(idx,1),new JumpInsnNode(GOTO,loop),done,new InsnNode(RETURN),old));
         count++;
       }
       case "clearTrip" -> {
         m.instructions.insertBefore(m.instructions.getFirst(),seq(a(2),call(Q,"forgetBad","(L"+T+";)V")));count++;
       }
       case "perkSummary" -> {if(!rename(m,"Алхимическая рулетка: шанс джекпота","Только отрицательные состояния. Полезных эффектов нет."))throw new IllegalStateException("old jackpot tooltip");count++;}
       case "tripSummary" -> {if(!rename(m,"Свернувшаяся бурда","Непредсказуемая негативная рулетка · тревожная иллюзия · случайные фазы"))throw new IllegalStateException("old roulette tooltip");count++;}
     }
   }
   int expected=n.name.equals(N)?8:1;if(count!=expected)throw new IllegalStateException(n.name+" expected "+expected+" hooks got "+count);
   System.out.println(n.name+" hooks="+count);
 }
 public static void main(String[] args)throws Exception{
    for(int i=1;i<args.length;i++){var file=Path.of(args[0],args[i]+".class");var n=new ClassNode();new ClassReader(Files.readAllBytes(file)).accept(n,0);patch(n);var out=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);n.accept(out);Files.write(file,out.toByteArray());}
 }
}
