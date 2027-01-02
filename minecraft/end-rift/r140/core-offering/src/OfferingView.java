package me.copimine.fabric.event;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.util.Brightness;
import net.minecraft.ChatFormatting;

final class OfferingView {
 static final Method ITEM=m(Display.ItemDisplay.class,"setItemStack",ItemStack.class), CTX=m(Display.ItemDisplay.class,"setItemTransform",ItemDisplayContext.class),
  TEXT=m(Display.TextDisplay.class,"setText",Component.class), LINE=m(Display.TextDisplay.class,"setLineWidth",int.class), BG=m(Display.TextDisplay.class,"setBackgroundColor",int.class),
  BILL=m(Display.class,"setBillboardConstraints",Display.BillboardConstraints.class), RANGE=m(Display.class,"setViewRange",float.class), LIGHT=m(Display.class,"setBrightnessOverride",Brightness.class);
 static Method m(Class<?> c,String n,Class<?> p){try{var m=c.getDeclaredMethod(n,p);m.setAccessible(true);return m;}catch(ReflectiveOperationException e){throw new ExceptionInInitializerError(e);}}
 static void set(Method m,Object o,Object v){try{m.invoke(o,v);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
 // Ephemeral visual projections: cannot pollute saves, clone on reload, cover another lodestone, or intercept clicks.
 static class Stone extends Display.ItemDisplay{Stone(ServerLevel w){super(EntityTypes.ITEM_DISPLAY,w);}@Override public boolean shouldBeSaved(){return false;}}
 static class Label extends Display.TextDisplay{Label(ServerLevel w){super(EntityTypes.TEXT_DISPLAY,w);}@Override public boolean shouldBeSaved(){return false;}}
 static Stone stone;static Label label;static BlockPos here;static ServerLevel world;static int state=-1,glyph=-1;
 static void hideText(){if(label!=null&&!label.isRemoved())label.discard();label=null;glyph=-1;}
 static void clear(){hideText();if(stone!=null&&!stone.isRemoved())stone.discard();stone=null;world=null;here=null;state=-1;}
 static void show(ServerLevel w,BlockPos a,OfferingJournal b){
  if(w!=world||!a.equals(here)){clear();world=w;here=a.immutable();}
  if(stone==null||stone.isRemoved()){
   stone=new Stone(w);state=-1;stone.setPos(a.getX()+.5,a.getY()+.5,a.getZ()+.5);
   set(CTX,stone,ItemDisplayContext.FIXED);set(RANGE,stone,.65f);stone.addTag("copimine.cmend.offering_stone");
   if(!w.addFreshEntity(stone)){stone=null;return;}
  }
  int mode=b.phase==2?1:0;
  if(mode!=state){
   ItemStack stack=new ItemStack(Items.PAPER);stack.set(DataComponents.ITEM_MODEL,Identifier.fromNamespaceAndPath("copimine",mode==1?"awakened_core":"slumbering_core"));
   set(ITEM,stone,stack);set(LIGHT,stone,new Brightness(mode==1?15:10,mode==1?15:8));state=mode;
  }
  if(b.phase!=0){hideText();return;}
  if(label==null||label.isRemoved()){
   label=new Label(w);glyph=-1;label.setPos(a.getX()+.5,a.getY()+2.1,a.getZ()+.5);
   set(BILL,label,Display.BillboardConstraints.CENTER);set(RANGE,label,.40f);set(BG,label,0x95151a2d);set(LINE,label,280);set(LIGHT,label,new Brightness(14,14));
   label.addTag("copimine.cmend.offering_label");if(!w.addFreshEntity(label)){label=null;return;}
  }
  int digest=Arrays.hashCode(b.got);if(glyph!=digest){
   var c=Component.literal("✧ Ядро Разлома ✧").withStyle(ChatFormatting.LIGHT_PURPLE,ChatFormatting.BOLD);
   var all=Component.empty().append(c);
   for(int i=0;i<4;i++){var line=Component.literal("\n"+CoreOffering.NAMES[i]+"   "+b.got[i]+" / "+OfferingJournal.COST[i]);
    all.append(line.withStyle(b.got[i]==OfferingJournal.COST[i]?ChatFormatting.AQUA:ChatFormatting.WHITE));}
   all.append(Component.literal("\nПКМ материалом по ядру").withStyle(ChatFormatting.GRAY));set(TEXT,label,all);glyph=digest;
  }
 }
 static double[] point(int t,int i){double f=(t+.5)/OfferingJournal.TICKS,ang=i*Math.TAU/4+t*.16,rad=1.6*(1-f)+.14;
  return new double[]{Math.cos(ang)*rad,.35+1.35*Math.sin(f*Math.PI*.72),Math.sin(ang)*rad};}
 static void animate(ServerLevel w,BlockPos a,int t){
  if(t<0||t>=OfferingJournal.TICKS||t%2!=0)return;
  for(int i=0;i<4;i++){double[] p=point(t,i);w.sendParticles(i%2==0?ParticleTypes.END_ROD:ParticleTypes.REVERSE_PORTAL,a.getX()+.5+p[0],a.getY()+p[1],a.getZ()+.5+p[2],1,.015,.025,.015,0);}
 }
 static void pulse(ServerLevel w,BlockPos a,List<BlockPos> seats){
  for(int i=0;i<32;i++){double ang=i*Math.TAU/32;w.sendParticles(ParticleTypes.END_ROD,a.getX()+.5+Math.cos(ang)*1.25,a.getY()+.8,a.getZ()+.5+Math.sin(ang)*1.25,1,.02,.08,.02,.015);}
  for(BlockPos s:seats)w.sendParticles(ParticleTypes.ENCHANT,s.getX()+.5,s.getY()+.25,s.getZ()+.5,8,.35,.15,.35,.05);
 }
}
