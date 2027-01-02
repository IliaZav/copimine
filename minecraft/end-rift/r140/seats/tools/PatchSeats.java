import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class PatchSeats implements Opcodes {
 static final String E="me/copimine/fabric/event/", C=E+"CmEndCommands", S=E+"CoreSeats", P=E+"DungeonRiftEntry$Plan", W="net/minecraft/server/level/ServerLevel", A=E+"ArenaConfig", R=E+"RiftService";
 static VarInsnNode a(int n){return new VarInsnNode(ALOAD,n);}
 static MethodInsnNode call(String name,String desc){return new MethodInsnNode(INVOKESTATIC,S,name,desc,false);}
 static InsnList seq(AbstractInsnNode... ns){var x=new InsnList();for(var n:ns)x.add(n);return x;}
 static void ok(boolean b,Object s){if(!b)throw new IllegalStateException(String.valueOf(s));}
 static void patch(ClassNode n){
   String cl=n.name.substring(n.name.lastIndexOf('/')+1);int c=0;
   for(var m:n.methods){
     if(cl.equals("CmEndCommands")&&(m.name.equals("set")||m.name.equals("delete"))){m.instructions.insertBefore(m.instructions.getFirst(),call("begin","()V"));c++;}
     if(cl.equals("InitialRuneMarkers")&&m.name.equals("ensure")){
       var go=new LabelNode();m.instructions.insertBefore(m.instructions.getFirst(),seq(a(0),call("canMark","(L"+W+";)Z"),new JumpInsnNode(IFNE,go),new InsnNode(ICONST_0),new InsnNode(IRETURN),go));c++;
     }
     for(var i:m.instructions.toArray()){
       if(cl.equals("CmEndCommands")){
         if(m.name.equals("register")&&i instanceof IntInsnNode v&&v.operand==64){v.operand=10;c++;}
         if(m.name.equals("maintain")&&i instanceof MethodInsnNode k&&k.name.equals("setup")&&k.owner.equals(C)){
           m.instructions.insertBefore(i,seq(a(1),call("syncUsed","(L"+R+";)V")));c++;
         }
         if(m.name.equals("lambda$help$0")&&i instanceof LdcInsnNode l&&l.cst instanceof String t&&t.contains("/cmend core set <1..64>")){
           l.cst=t.replace("/cmend core set <1..64>","/cmend core set <1..10>");c++;
         }
         if(m.name.equals("set")&&i instanceof MethodInsnNode k&&k.name.equals("arenaFile")&&k.owner.equals(C)){
           // Actual authenticated command, after all existing signed arena/preflight checks,
           // before writing any changed arena/setup data. Preserve old save rollback.
           m.instructions.insertBefore(i,seq(a(3),a(6),a(9),new VarInsnNode(ILOAD,1),call("prepare","(L"+R+";L"+W+";L"+A+";I)V")));c++;
         }
         if(m.name.equals("save")&&i instanceof MethodInsnNode k&&k.name.equals("store")&&k.owner.equals("java/util/Properties")){
           m.instructions.insertBefore(i,seq(a(4),call("store","(Ljava/util/Properties;)V")));c++;
         }
         if(m.name.equals("save")&&i.getOpcode()==RETURN){m.instructions.insertBefore(i,call("complete","()V"));c++;}
         if(m.name.equals("onStartReturn")&&i instanceof MethodInsnNode k&&k.name.equals("onStarted")){
           m.instructions.insert(i,seq(a(1),call("markUsed","(L"+R+";)V")));c++;
         }
         if(m.name.equals("info")&&i instanceof MethodInsnNode k&&k.name.equals("sendSuccess")){m.instructions.insert(i,seq(a(0),call("report","(Lnet/minecraft/commands/CommandSourceStack;)V")));c++;}
       }
       if(cl.equals("InitialRuneMarkers")&&i instanceof MethodInsnNode k&&k.name.equals("seals")&&k.owner.equals(P)){
         m.instructions.insert(i,call("effective","(Ljava/util/List;)Ljava/util/List;"));c++;
       }
       if(cl.equals("DungeonRiftEntry")&&Set.of("onSeal","jumpedOnSeal","tick").contains(m.name)&&i instanceof FieldInsnNode f&&f.owner.equals(P)&&f.name.equals("seals")){
         m.instructions.insert(i,call("effective","(Ljava/util/List;)Ljava/util/List;"));c++;
       }
       if(cl.equals("DungeonRiftEntry")&&m.name.equals("tick")&&i instanceof TypeInsnNode t&&i.getOpcode()==NEW&&t.desc.equals("java/util/TreeSet")){
         var pass=new LabelNode();
         m.instructions.insertBefore(i,seq(a(4),a(1),call("qualifies","(Ljava/util/List;L"+W+";)Z"),new JumpInsnNode(IFNE,pass),new InsnNode(RETURN),pass));c++;
       }
     }
   }
   int expected=switch(cl){case "CmEndCommands"->10;case "InitialRuneMarkers"->6;case "DungeonRiftEntry"->4;default->-1;};
   ok(c==expected,cl+": expected "+expected+" anchors, got "+c);
   System.out.println(cl+" seats hooks="+c);
 }
 public static void main(String[] args)throws Exception{
    for(int i=1;i<args.length;i++){var file=Path.of(args[0],args[i]+".class");var n=new ClassNode();new ClassReader(Files.readAllBytes(file)).accept(n,0);patch(n);var out=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);n.accept(out);Files.write(file,out.toByteArray());}
 }
}
