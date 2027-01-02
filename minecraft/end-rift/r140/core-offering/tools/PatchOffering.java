import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
public final class PatchOffering implements Opcodes{
 static final String E="me/copimine/fabric/event/",O=E+"CoreOffering",W="net/minecraft/server/level/ServerLevel",P="net/minecraft/server/level/ServerPlayer",R="net/minecraft/world/InteractionResult",S="net/minecraft/server/MinecraftServer";
 static MethodInsnNode call(String n,String d){return new MethodInsnNode(INVOKESTATIC,O,n,d,false);}
 static VarInsnNode a(int i){return new VarInsnNode(ALOAD,i);}
 static InsnList seq(AbstractInsnNode...ns){var l=new InsnList();for(var n:ns)l.add(n);return l;}
 public static void main(String[] args)throws Exception{
  var root=Path.of(args[0]);int count=0;
  for(int j=1;j<args.length;j++){Path p=root.resolve(args[j]+".class");var c=new ClassNode();new ClassReader(Files.readAllBytes(p)).accept(c,0);
   for(var m:c.methods){String k=c.name+"."+m.name;
    if(k.equals(E+"DungeonRiftEntry.lambda$onInitializeServer$1")){
     for(var i:m.instructions.toArray())if(i instanceof FieldInsnNode f&&f.name.equals("stages")&&f.getOpcode()==GETSTATIC){
      // These locals are cast by the existing callback, after main hand, world, mapped, before, distance-independent native altar, eligibility.
      var go=new LabelNode();m.instructions.insertBefore(i,seq(a(4),a(5),call("interact","(L"+W+";L"+P+";)L"+R+";"),new InsnNode(DUP),new JumpInsnNode(IFNULL,go),new InsnNode(ARETURN),go,new InsnNode(POP)));count++;break;
     }
    }
    if(k.equals("me/copimine/client/CoreVoxelVisual.submit")){
     var go=new LabelNode();m.instructions.insert(seq(a(0),new MethodInsnNode(INVOKESTATIC,"me/copimine/client/OfferingSkin","owns","(Lme/copimine/client/RiftStructures$StructureState;)Z",false),new JumpInsnNode(IFEQ,go),new InsnNode(RETURN),go));count++;
    }
    if(k.equals(E+"DungeonRiftEntry.tick")){m.instructions.insert(seq(a(0),call("tick","(L"+S+";)V")));count++;}
    if(k.equals(E+"CoreSeats.qualifies")){var go=new LabelNode();m.instructions.insert(seq(a(1),call("allow","(L"+W+";)Z"),new JumpInsnNode(IFNE,go),new InsnNode(ICONST_0),new InsnNode(IRETURN),go));count++;}
    if(k.equals(E+"InitialRuneMarkers.light")){
     // Keep authored floor runes dim, including extinguishing any old lit marker.
     var go=new LabelNode();m.instructions.insert(seq(a(0),call("ready","(L"+W+";)Z"),new JumpInsnNode(IFNE,go),new MethodInsnNode(INVOKESTATIC,"java/util/List","of","()Ljava/util/List;",true),new VarInsnNode(ASTORE,1),go));count++;}
   }
   var w=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);c.accept(w);Files.write(p,w.toByteArray());
  }
  if(count!=5)throw new IllegalStateException("unexpected hook shape "+count);
 }
}
