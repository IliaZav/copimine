import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class PatchSimpleBrew implements Opcodes {
 static final String B="me/copimine/fabric/brew/",C="me/copimine/client/brew/",N="me/copimine/fabric/narcotics/",S=B+"SimpleBrewModule";
 static VarInsnNode a(int n){return new VarInsnNode(ALOAD,n);}
 static MethodInsnNode call(String owner,String name,String desc){return new MethodInsnNode(INVOKESTATIC,owner,name,desc,false);}
 static InsnList seq(AbstractInsnNode... ns){var x=new InsnList();for(var n:ns)x.add(n);return x;}
 static void replace(MethodNode m,AbstractInsnNode... ns){
   m.instructions.clear();m.tryCatchBlocks.clear();m.localVariables=null;m.visibleLocalVariableAnnotations=null;m.invisibleLocalVariableAnnotations=null;
   m.instructions.add(seq(ns));
 }
 static void guardTrue(MethodNode m,String owner,String name,String type,AbstractInsnNode... args){
   var go=new LabelNode();var list=seq(args);list.add(call(owner,name,type));list.add(new JumpInsnNode(IFEQ,go));list.add(new InsnNode(ICONST_1));list.add(new InsnNode(IRETURN));list.add(go);m.instructions.insertBefore(m.instructions.getFirst(),list);
 }
 static AbstractInsnNode prev(AbstractInsnNode n){do{n=n.getPrevious();}while(n!=null&&n.getOpcode()<0);return n;}
 static AbstractInsnNode next(AbstractInsnNode n){do{n=n.getNext();}while(n!=null&&n.getOpcode()<0);return n;}
 static AbstractInsnNode literal(MethodNode m,String v){for(var n:m.instructions)if(n instanceof LdcInsnNode x&&v.equals(x.cst))return n;return null;}
 static AbstractInsnNode requireLiteral(MethodNode m,String v){var n=literal(m,v);if(n==null)throw new IllegalStateException(m.name+" missing "+v);return n;}
 static void rename(MethodNode m,String from,String to){var n=(LdcInsnNode)requireLiteral(m,from);n.cst=to;}
 static void skip(MethodNode m,AbstractInsnNode from,LabelNode to){m.instructions.insertBefore(from,new JumpInsnNode(GOTO,to));}
 static void removeRange(MethodNode m,AbstractInsnNode from,AbstractInsnNode through){for(var n=from;;){var nx=n.getNext();m.instructions.remove(n);if(n==through)break;n=nx;}}
 static void removeRegistration(MethodNode m,String owner){
    for(var n=m.instructions.getFirst();n!=null;n=n.getNext())if(n instanceof FieldInsnNode f&&f.owner.equals(owner)&&f.name.equals("ID")){
       var end=n;while(end!=null&&end.getOpcode()!=POP)end=end.getNext();if(end==null)throw new IllegalStateException(owner);removeRange(m,n,end);return;
    }throw new IllegalStateException("missing registration "+owner);
 }
 static void skipBlueprintList(MethodNode m){
    var n=requireLiteral(m,"Чертёж · Основа");var first=n;while(first!=null&&first.getOpcode()!=ANEWARRAY)first=prev(first);
    if(first==null||prev(first).getOpcode()!=ICONST_4)throw new IllegalStateException("blueprint array");
    var target=n;while(target!=null&&(!(target instanceof TypeInsnNode a)||target.getOpcode()!=NEW||!a.desc.equals("java/util/ArrayList")))target=next(target);
    if(target==null)throw new IllegalStateException("blueprint list end");var label=new LabelNode();m.instructions.insertBefore(target,label);skip(m,prev(first),label);
 }
 static void patch(ClassNode n){
   String cl=n.name.substring(n.name.lastIndexOf('/')+1);int c=0;
   for(var m:n.methods){
     switch(cl){
     case "BrewLabModule":
       if(m.name.equals("onInitializeServer")){
         replace(m,a(0),new FieldInsnNode(PUTSTATIC,n.name,"INSTANCE","L"+n.name+";"),a(0),call(S,"start","(L"+n.name+";)V"),new InsnNode(RETURN));c++;
       }else if(Set.of("getOrCreateStill","getOrCreateStillForGolem","previewAt").contains(m.name)){
         replace(m,new InsnNode(ACONST_NULL),new InsnNode(ARETURN));c++;
       }break;
     case "BrewEngineering":
       if(m.name.equals("onInitialize")){replace(m,new InsnNode(RETURN));c++;}
       else if(m.name.equals("mayUse")){replace(m,new InsnNode(ICONST_0),new InsnNode(IRETURN));c++;}
       else if(m.name.equals("give")){replace(m,a(0),call(S,"factoryPaused","(Lnet/minecraft/server/level/ServerPlayer;)V"),new InsnNode(ICONST_0),new InsnNode(IRETURN));c++;}
       else if(m.name.equals("issue")){replace(m,new FieldInsnNode(GETSTATIC,"net/minecraft/world/item/ItemStack","EMPTY","Lnet/minecraft/world/item/ItemStack;"),new InsnNode(ARETURN));c++;}
       break;
     case "BrewBlueprintModule":
       if(m.name.equals("onInitializeServer")){replace(m,new InsnNode(RETURN));c++;}
       else if(m.name.equals("createBlueprintItem")){replace(m,new FieldInsnNode(GETSTATIC,"net/minecraft/world/item/ItemStack","EMPTY","Lnet/minecraft/world/item/ItemStack;"),new InsnNode(ARETURN));c++;}break;
     case "BrewEngineerClient":
       if(m.name.equals("onInitializeClient")){replace(m,new InsnNode(RETURN));c++;}
       else if(m.name.equals("held")||m.name.equals("allowed")){replace(m,new InsnNode(ICONST_0),new InsnNode(IRETURN));c++;}break;
     case "AdminEngineerMenuMixin":
       if(m.name.equals("cm$engineer")){replace(m,new InsnNode(RETURN));c++;}break;
     case "Laboratory":
       if(m.name.equals("lambda$register$6")){replace(m,new FieldInsnNode(GETSTATIC,"net/minecraft/world/InteractionResult","PASS","Lnet/minecraft/world/InteractionResult$Pass;"),new InsnNode(ARETURN));c++;}
       else if(m.name.equals("start")||m.name.equals("startAt")){replace(m,a(1),call(S,"factoryPaused","(Lnet/minecraft/server/level/ServerPlayer;)V"),new InsnNode(ICONST_0),new InsnNode(IRETURN));c++;}
       else if(m.name.equals("physicalAction")||m.name.equals("openRecipes")){replace(m,a(1),call(S,"guide","(Lnet/minecraft/server/level/ServerPlayer;)V"),new InsnNode(RETURN));c++;}
       else if(m.name.equals("lambda$register$7")){replace(m,new InsnNode(RETURN));c++;}
       else if(m.name.equals("step")){replace(m,a(1),call(S,"guide","(Lnet/minecraft/server/level/ServerPlayer;)V"),new InsnNode(ICONST_0),new InsnNode(IRETURN));c++;}
       break;
     case "BrewContracts":
       if(m.name.equals("select")){replace(m,new InsnNode(ICONST_0),new InsnNode(IRETURN));c++;}
       else if(m.name.equals("lambda$onInitialize$0")){replace(m,new InsnNode(RETURN));c++;}break;
     case "FactoryFittings":
       if(m.name.equals("register")){replace(m,new InsnNode(RETURN));c++;}break;
     case "BrewLabClient":
       if(m.name.equals("onInitializeClient")){
           for(String owner:List.of("BrewWire$RoomFrame","FactoryFittings$Frame","BrewWire$BranchFrame","BrewWire$BankFrame","BrewWire$StillFrame","BrewWire$EventFrame"))removeRegistration(m,B+owner);
           c++;
       }break;
     case "AdminHubScreen":
       if(m.name.equals("caption")){
           int labels=0;for(var x:m.instructions)if(x instanceof InvokeDynamicInsnNode dyn)for(int i=0;i<dyn.bsmArgs.length;i++)if(dyn.bsmArgs[i] instanceof String v&&v.startsWith("Активных цехов варки")){
               dyn.bsmArgs[i]=v.replace("Активных цехов варки","Варочных котлов");labels++;
           }if(labels!=1)throw new IllegalStateException("brew caption");c++;
       }
       if(literal(m,"Чертёж · Основа")!=null){
           skipBlueprintList(m);rename(m,"Полный комплект для постройки завода варки","Котлы, костры, вода, железные слитки и палки");
           rename(m,"варка завод котел","варка котёл алхимия");c++;
       }
       if(m.name.equals("content")&&literal(m,"Сборка и разборка цеха: железный слиток + Shift + ПКМ по котлу или люку.")!=null){
           rename(m,"Сборка и разборка цеха: железный слиток + Shift + ПКМ по котлу или люку.","Котёл + тепло + вода. Железо — активировать или соединить; ингредиенты — ПКМ/Q; палка — помешать.");
           rename(m,"Статус цехов","Статус варочных котлов");rename(m,"Статус цехов варки","Статус варочных котлов");rename(m,"Проверить все активные заводы","Проверить сохранённые варочные котлы");
           var help=(LdcInsnNode)requireLiteral(m,"К ближайшему цеху");help.cst="Как варить";
           ((LdcInsnNode)next(help)).cst="brew_cmd";((LdcInsnNode)next(next(help))).cst="help";
           var old=requireLiteral(m,"Охладить все цехи");var after=old;
           while(after!=null&&after.getOpcode()!=IF_ICMPGE)after=next(after);
           if(!(after instanceof JumpInsnNode jump))throw new IllegalStateException("brew blueprint end");
           skip(m,prev(old),jump.label);c++;
       }break;
     case "AdminHubServer":
       if(m.name.equals("grantBrewKit")){replace(m,a(0),call(S,"adminKit","(Lnet/minecraft/server/level/ServerPlayer;)V"),new InsnNode(RETURN));c++;}
       else if(m.name.equals("performApproved")){
           rename(m,"Набор завода варки","Набор варочного котла");rename(m,"Выдан полный комплект деталей для завода варки.","Выдан комплект для простого варочного котла.");
           var old=requireLiteral(m,"blueprint [0-3]");((LdcInsnNode)old).cst="(?!)";
           for(var x:m.instructions)if(x instanceof LdcInsnNode v&&"cool".equals(v.cst)&&next(v) instanceof LdcInsnNode w&&"wash".equals(w.cst)){v.cst="help";w.cst="recipes";break;}
           var pass=new LabelNode();m.instructions.insertBefore(m.instructions.getFirst(),seq(new LdcInsnNode("brew_tp_nearest"),a(3),new MethodInsnNode(INVOKEVIRTUAL,"java/lang/String","equalsIgnoreCase","(Ljava/lang/String;)Z",false),new JumpInsnNode(IFEQ,pass),call(S,"blockedLegacyAdmin","()Lme/copimine/fabric/admin/AdminHubServer$Result;"),new InsnNode(ARETURN),pass));
           c++;
       }else if(m.name.equals("buildSnapshot")){
           int hits=0;for(var x:m.instructions)if(x instanceof MethodInsnNode v&&v.owner.equals(B+"BrewLabModule")&&v.name.equals("activeStillCount")){m.instructions.insertBefore(v,new InsnNode(POP));m.instructions.set(v,call(S,"adminCount","()I"));hits++;break;}
           if(hits!=1)throw new IllegalStateException("admin counts");c++;
       }break;
     case "AppealBridgeServer":
       for(var x:m.instructions)if(x instanceof MethodInsnNode v&&v.owner.equals(B+"BrewLabModule")&&v.name.equals("activeStillCount")){
          m.instructions.insertBefore(v,new InsnNode(POP));m.instructions.set(v,call(S,"adminCount","()I"));c++;break;
       }break;
     case "AdminBridgeOps":
       if(m.name.equals("<clinit>")){
           rename(m,"Производство","Простая варка");rename(m,"status|cool|wash","status|help|recipes");
           for(String dead:List.of("brew_blueprint","brew_tp_nearest")){var first=requireLiteral(m,dead);var end=first;while(end!=null&&(!(end instanceof MethodInsnNode call)||!call.name.equals("op")))end=end.getNext();if(end==null)throw new IllegalStateException(dead);removeRange(m,first,end);}
           c++;
       }break;
     case "BrewGolemManager":
       if(m.name.equals("busy")){guardTrue(m,S,"workerBusy","(Lnet/minecraft/world/entity/animal/golem/CopperGolem;)Z",a(1));c++;}break;
     case "FactorySkin":
       if(m.name.equals("hide")){guardTrue(m,C+"SimpleBrewClient","hide","(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",a(0),a(1),a(2));c++;}break;
     }
   }
   int expected=switch(cl){case "BrewLabModule"->4;case "Laboratory"->7;case "BrewEngineering"->4;case "BrewEngineerClient","AdminHubServer","AdminHubScreen"->3;case "BrewBlueprintModule","BrewContracts"->2;case "BrewGolemManager","FactorySkin","AdminEngineerMenuMixin","FactoryFittings","BrewLabClient","AdminBridgeOps","AppealBridgeServer"->1;default->-1;};
   if(c!=expected)throw new IllegalStateException(cl+" expected "+expected+" hooks, got "+c);
   System.out.println(cl+" hooks="+c);
 }
 public static void main(String[] args)throws Exception{
    for(int i=1;i<args.length;i++){var file=Path.of(args[0],args[i]+".class");var n=new ClassNode();new ClassReader(Files.readAllBytes(file)).accept(n,0);patch(n);var out=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);n.accept(out);Files.write(file,out.toByteArray());}
 }
}
