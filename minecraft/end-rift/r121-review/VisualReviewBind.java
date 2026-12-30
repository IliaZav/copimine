import java.util.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
final class VisualReviewBind implements Opcodes{
 static final String C="me/copimine/client/",F="me/copimine/fabric/event/ArenaFrame",L=C+"ArenaSpectacle$Lease",H=C+"PresentationTime";
 static final String[] targets={C+"AbyssalSpecialRenderer",C+"LivingGrip",C+"ArenaSpectacle","me/copimine/fabric/event/RaidHands"};
 static void patch(ClassNode c){
  int discarded=0,cross=0,ring=0,clocks=0;boolean limb=c.name.endsWith("/LivingGrip"), spectacle=c.name.endsWith("/ArenaSpectacle");
  for(var m:c.methods){int prec=0,delta=0;
   if(c.name.endsWith("/RaidHands")&&m.name.equals("towardCenter")){
    int ct=0;for(var i:m.instructions.toArray())if(i.getOpcode()==ARETURN){var zz=new InsnList();for(int k=0;k<4;k++)zz.add(new VarInsnNode(ALOAD,k));
      zz.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/event/PermittedThrows","fallback","("+m.desc.substring(m.desc.indexOf(')')+1)+m.desc.substring(1),false));m.instructions.insertBefore(i,zz);ct++;}
    ReviewBind.require(ct==2,"original two throw returns");m.maxStack+=4;return;
   }
   if(limb&&m.name.equals("adapt")&&m.desc.contains("Z)")||spectacle&&m.name.equals("lambda$onInitializeClient$4")){
    for(var i:m.instructions.toArray())if(i.getOpcode()==L2F){
     var q=i.getNext();while(q!=null&&q.getOpcode()!=FADD&&!(q instanceof JumpInsnNode))q=q.getNext();
     if(q==null||q.getOpcode()!=FADD||q.getNext().getOpcode()!=F2D)continue;
     // Keep the entire world clock as a double. Converting to float before adding
     // a sub-tick clamped active animations to 20/10/5 fps in old worlds.
     m.instructions.set(i,new InsnNode(L2D));m.instructions.insertBefore(q,new InsnNode(F2D));
     m.instructions.remove(q.getNext());m.instructions.set(q,new InsnNode(DADD));m.maxStack+=2;prec++;
    }
    ReviewBind.require(prec==(limb?2:1),"partial world time "+c.name+" "+prec);clocks+=prec;
    if(limb)for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode op&&op.owner.equals(L)&&op.name.equals("received")&&i.getNext().getOpcode()==L2D){
     var a=i.getNext();var b=a.getNext();var d=b.getNext();var e=d.getNext();var f=e.getNext();
     if(b.getOpcode()!=DSUB||d.getOpcode()!=DCONST_0||!(e instanceof LdcInsnNode x)||!Double.valueOf(4).equals(x.cst)||!(f instanceof MethodInsnNode mn)||!mn.name.equals("clamp"))continue;
     var n=new InsnList();n.add(new VarInsnNode(ALOAD,9));n.add(new MethodInsnNode(INVOKEVIRTUAL,F,"tick","()J",false));
     if(delta==0){n.add(new VarInsnNode(ALOAD,9));n.add(new MethodInsnNode(INVOKEVIRTUAL,F,"age","()I",false));n.add(new MethodInsnNode(INVOKESTATIC,H,"scene","(DJJI)D",false));}
     else{n.add(new InsnNode(ICONST_0));n.add(new MethodInsnNode(INVOKESTATIC,H,"delta","(DJJZ)D",false));}
     m.instructions.insert(i,n);for(var del:List.of(a,b,d,e,f))m.instructions.remove(del);delta++;m.maxStack+=4;
    }
    if(limb){ReviewBind.require(delta==4,"limb frame deltas "+delta);clocks+=delta;}
   }
   if(c.name.endsWith("/AbyssalSpecialRenderer")){
    boolean x=m.name.equals("drawCrossRibbons"),r=m.name.equals("drawImplosionRibbons");
    if(x||r)for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode op&&op.owner.equals(C+"AstralVault")&&op.name.equals("line")){
     int idx=x?cross++:ring++;
     // The actual coloured damage footprint and its outside edges remain; the
     // decorative ring, duplicate white outlines, caps and 16 rotating arrows do not.
     if(x&&idx!=1&&idx!=2||r&&idx==2){
       var a=new InsnList();for(int k:new int[]{POP,POP2,POP2,POP,POP,POP})a.add(new InsnNode(k));
       m.instructions.insertBefore(i,a);m.instructions.remove(i);discarded++;
     }
    }
    if(m.name.equals("draw"))for(var i:m.instructions.toArray())if(i instanceof LdcInsnNode x4&&Double.valueOf(4).equals(x4.cst)&&i.getNext().getOpcode()==DLOAD&&i.getNext().getNext() instanceof MethodInsnNode op&&op.name.equals("min")){
      // The caller supplies relative-to-receipt dt; derive the same shared clock as the limbs.
      x4.cst=8.;clocks++;
    }
   }
   if(spectacle&&m.name.equals("draw"))for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode op&&op.owner.equals(C+"AbyssalSpecialRenderer")&&op.name.equals("draw")){
    var ld=i.getPrevious();ReviewBind.require(ld instanceof VarInsnNode v&&v.var==10&&v.getOpcode()==DLOAD,"caller dt");
    var n=new InsnList();n.add(new VarInsnNode(DLOAD,2));n.add(new VarInsnNode(ALOAD,6));n.add(new MethodInsnNode(INVOKEVIRTUAL,L,"received","()J",false));n.add(new VarInsnNode(ALOAD,7));n.add(new MethodInsnNode(INVOKEVIRTUAL,F,"tick","()J",false));n.add(new InsnNode(ICONST_0));n.add(new MethodInsnNode(INVOKESTATIC,H,"delta","(DJJZ)D",false));m.instructions.insertBefore(ld,n);m.instructions.remove(ld);m.maxStack+=5;clocks++;
   }
  }
  if(c.name.endsWith("/AbyssalSpecialRenderer"))ReviewBind.require(cross==9&&ring==3&&discarded==8&&clocks==1,"warnings/clock shape");
  else ReviewBind.require(clocks==(limb?6:2),"limb/clock shape");
 }
}
