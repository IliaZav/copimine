import java.util.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
final class BrewReviewBind implements Opcodes{
 static final String B="me/copimine/fabric/brew/",H=B+"ProductLook",S="net/minecraft/world/item/ItemStack";
 static final String[] targets={B+"BrewLabModule"};
 static void discard(MethodNode m,MethodInsnNode x,int operands){var a=new InsnList();for(int i=0;i<operands;i++)a.add(new InsnNode(POP));m.instructions.insertBefore(x,a);m.instructions.remove(x);}
 static void patch(ClassNode c){
  int count=0,sounds=0,stokeSounds=0,hints=0;boolean fuel=false;
  for(var m:c.methods){for(var ins:m.instructions.toArray()){
   if(m.name.equals("buildProductStack")&&ins.getOpcode()==ARETURN){m.instructions.insertBefore(ins,new MethodInsnNode(INVOKESTATIC,H,"finish","(L"+S+";)L"+S+";",false));count++;}
   if(!(ins instanceof MethodInsnNode x))continue;
   if(m.name.equals("commissionStill")){
    if(x.name.equals("playSound")&&++sounds>1)discard(m,x,7);
    if(x.name.equals("sendHint")){ReviewBind.require(x.getOpcode()==INVOKESTATIC,"commission hint");discard(m,x,2);count++;}
    if(x.name.equals("sendSystemMessage")){discard(m,x,3);count++;}
   }
   if(m.name.equals("stoke")){
    if(x.name.equals("playSound")){discard(m,x,7);stokeSounds++;}
    if(x.name.equals("sendEvent")){ReviewBind.require(!fuel,"double fuel");fuel=true;m.instructions.set(x,new MethodInsnNode(INVOKESTATIC,H,"fuel","(L"+c.name+";"+x.desc.substring(1),false));count++;}
    if(x.name.equals("sendHint")){hints++;if(fuel){discard(m,x,2);count++;}}
   }
  }}
  ReviewBind.require(count==5&&sounds==3&&stokeSounds==2&&hints==3&&fuel,"brew shape "+List.of(count,sounds,stokeSounds,hints));
 }
}
