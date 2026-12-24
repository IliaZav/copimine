package me.copimine.waves.build;

import java.io.*;import java.nio.file.*;import java.time.*;import java.util.*;import java.util.zip.*;import java.security.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import static org.objectweb.asm.Opcodes.*;

/**
 * Offline linker for a separately named LAB copy, never an installer or server command. The admissible inputs are the owner's exact R1 LAB core and the independently audited universal production-input SHA 539acc...; no unknown base. All hooks are named, audited and matched once.
 * Legacy v1 trials keep their original code, actors and receipt verification.
 */
public final class CoreWeaver {
 static final String P="me/copimine/fabric/", E=P+"event/",H=E+"RiftService",R=E+"WaveSevenReceipt",S=E+"RunState",C=E+"WaveSevenEncounter", N=E+"EchoNative", V=E+"EchoEnvelope", Echo=P+"RiftMobs$Echo",M="net/minecraft/world/entity/Mob", Actor=P+"RiftMobs$Actor", L="net/minecraft/server/level/ServerLevel",Player="net/minecraft/server/level/ServerPlayer",U="java/util/UUID";
 static String o(String internal){return "L"+internal+";";}
 static InsnNode op(int opcode){return new InsnNode(opcode);} static VarInsnNode a(int i){return new VarInsnNode(ALOAD,i);}
 static FieldInsnNode field(String cls,String field,String desc){return new FieldInsnNode(GETFIELD,cls,field,desc);}
 static MethodInsnNode call(String cls,String n,String d){return new MethodInsnNode(INVOKESTATIC,cls,n,d,false);}
 static InsnList ins(Object... atoms){InsnList l=new InsnList();for(var a:atoms){if(a instanceof InsnList old)l.add(old);else l.add((AbstractInsnNode)a);}return l;}
 static MethodNode m(ClassNode c,String name){var all=c.methods.stream().filter(x->x.name.equals(name)).toList();if(all.size()!=1)throw new IllegalStateException(c.name+"."+name+": "+all.size()+" matches");return all.get(0);}
 static InsnList host(){return ins(a(0),field(C,"host",o(H)));}
 static void handled(ClassNode c,String name,InsnList when,InsnList body){
  var orig=new LabelNode();m(c,name).instructions.insert(ins(when,new JumpInsnNode(IFEQ,orig),body,orig));
 }
 static void inEncounter(ClassNode c,String name,InsnList body){handled(c,name,ins(host(),call(N,"mine","("+o(H)+")Z")),body);}
 static void check(int got,int wanted,String detail){if(got!=wanted)throw new IllegalStateException(detail+": expected "+wanted+", got "+got);}
 static byte[] patch(String which,byte[] old){
  ClassNode c=new ClassNode();new ClassReader(old).accept(c,0);
  switch(which){
   case C->{
    handled(c,"tick",ins(host(),a(0),field(C,"scenes",o(E+"WaveSevenScenes")),a(1),call(N,"tick","("+o(H)+o(E+"WaveSevenScenes")+o(L)+")Z")),ins(op(RETURN)));
    inEncounter(c,"alive",ins(host(),a(1),call(N,"alive","("+o(H)+o(M)+")Z"),op(IRETURN)));
    inEncounter(c,"victim",ins(host(),a(1),a(2),call(N,"victim","("+o(H)+o(M)+o(Player)+")Z"),op(IRETURN)));
    inEncounter(c,"death",ins(host(),a(1),a(2),call(N,"death","("+o(H)+o("net/minecraft/world/entity/LivingEntity")+o("net/minecraft/world/damagesource/DamageSource")+")V"),op(RETURN)));
    inEncounter(c,"cleared",ins(host(),a(1),call(N,"cleared","("+o(H)+o(U)+")Z"),op(IRETURN)));
    inEncounter(c,"armed",ins(host(),a(1),call(N,"armed","("+o(H)+o(U)+")"+o(M)),op(ARETURN)));
    inEncounter(c,"remaining",ins(host(),call(N,"remaining","("+o(H)+")I"),op(IRETURN)));
    inEncounter(c,"tickEcho",ins(op(RETURN)));inEncounter(c,"echoChanged",ins(op(RETURN)));
    inEncounter(c,"requestReturn",ins(host(),a(1),call(N,"requestReturn","("+o(H)+o(Player)+")I"),op(IRETURN)));
    inEncounter(c,"beforeStop",ins(host(),call(N,"beforeStop","("+o(H)+")V"),op(RETURN)));
    m(c,"clear").instructions.insert(ins(host(),call(N,"clear","("+o(H)+")V")));
   }
   case R->{
    handled(c,"encode",ins(a(0),call(V,"owns","("+o(R)+")Z")),ins(a(0),call(V,"store","("+o(R)+")Ljava/lang/String;"),op(ARETURN)));
    handled(c,"decode",ins(a(0),call(V,"recognizes","(Ljava/lang/String;)Z")),ins(a(0),call(V,"read","(Ljava/lang/String;)"+o(R)),op(ARETURN)));
    handled(c,"certified",ins(a(0),call(V,"owns","("+o(R)+")Z")),ins(a(0),new VarInsnNode(LLOAD,1),a(3),new VarInsnNode(ILOAD,4),new VarInsnNode(ILOAD,5),new VarInsnNode(ILOAD,6),
       call(V,"confirmed","("+o(R)+"JLjava/util/Collection;III)Z"),op(IRETURN)));
   }
   case S->{
    var out=new LabelNode();m(c,"waveObjectiveComplete").instructions.insert(ins(a(0),field(S,"wave","I"),new IntInsnNode(BIPUSH,7),new JumpInsnNode(IF_ICMPNE,out),
       a(0),field(S,"waveSeven",o(R)),new JumpInsnNode(IFNONNULL,out),op(ICONST_0),op(IRETURN),out));
   }
   case H->{
    m(c,"recordParticipantDeath").instructions.insert(ins(a(0),a(1),call(N,"participantDeath","("+o(H)+o(Player)+")V")));
    int n=0;var original=m(c,"trialHurtAllowed");
    for(var i:original.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals(C)&&x.name.equals("victim")){
     original.instructions.set(x,call(N,"incoming","("+o(C)+o(M)+o(Player)+")Z"));n++;
    }check(n,1,"original incoming owner/rescue gate");
   }
   case Actor->{
    var arm=c.methods.stream().filter(x->x.name.equals("armour")&&x.desc.equals("(I)V")).findFirst().orElseThrow();
    int n=0;for(var i:arm.instructions.toArray())if(i instanceof IntInsnNode v&&v.getOpcode()==BIPUSH&&v.operand==7){
     arm.instructions.insertBefore(i,ins(a(0),new VarInsnNode(ILOAD,1),call(N,"markerLimit","("+o(Actor)+"I)I")));arm.instructions.remove(i);n++;
    }check(n,1,"Echo-only intro clock, original armour cap preserved for other actors");
   }
   case Echo->{
    for(String method:List.of("broadcastToPlayer","hurtServer")){
     var body=m(c,method);int n=0;for(var i:body.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals(U)&&x.name.equals("equals")){
       body.instructions.insertBefore(x,ins(a(0),call(N,"scope","("+o(U)+"Ljava/lang/Object;"+o(Echo)+")Z")));body.instructions.remove(x);n++;}
     check(n,1,"Echo."+method);
    }
   }
   default->throw new IllegalArgumentException(which);
  }
  var writer=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);c.accept(writer);return writer.toByteArray();
 }
 static String hash(Path p)throws Exception{var md=MessageDigest.getInstance("SHA-256");try(var in=Files.newInputStream(p)){byte[] b=new byte[65536];for(int n;(n=in.read(b))>=0;)md.update(b,0,n);}return HexFormat.of().formatHex(md.digest());}
 static void put(ZipOutputStream zip,String n,byte[] bytes)throws IOException{var e=new ZipEntry(n);e.setTimeLocal(LocalDateTime.of(2026,1,1,0,0));zip.putNextEntry(e);zip.write(bytes);zip.closeEntry();}
 public static void main(String[] args)throws Exception{
  if(args.length!=3)throw new IllegalArgumentException("Expected unmodified core-r1.jar, compiled own classes DIRECTORY, NEW-output.jar");
  Path original=Path.of(args[0]),classes=Path.of(args[1]),out=Path.of(args[2]);
  String inputSha=hash(original);
  if(!Set.of("9a052455d11e8e5c6bb658350e4c6365ce074da5dfbc6cfaadb5eb2557c9b5d0","539acc3dabd4e5bd0ccb95f3eee1063214d3963721434057c4a8f82b43da84bb").contains(inputSha))
      throw new IllegalStateException("No verified base; nothing written");
  if(Files.exists(out))throw new IllegalArgumentException("Output exists; use a new name");
  var changes=new TreeMap<String,byte[]>();try(var stream=Files.walk(classes)){for(Path p:stream.filter(Files::isRegularFile).toList()){
   String n=classes.relativize(p).toString().replace('\\','/');if(!n.endsWith(".class")||!n.startsWith("me/copimine/"))throw new IllegalStateException("Unexpected file "+n);changes.put(n,Files.readAllBytes(p));}}
  var hooks=Set.of(C,R,S,H,Echo,Actor);Path staging=Files.createTempFile(out.toAbsolutePath().getParent(),"core-weave-", ".tmp");
  try(var z=new ZipFile(original.toFile())){
   for(String k:hooks){String n=k+".class";changes.put(n,patch(k,z.getInputStream(z.getEntry(n)).readAllBytes()));}
   try(var dest=new ZipOutputStream(Files.newOutputStream(staging))){dest.setLevel(6);
    for(var en:Collections.list(z.entries()).stream().sorted(Comparator.comparing(ZipEntry::getName)).toList()){
      if(en.isDirectory()||changes.containsKey(en.getName()))continue;
      if(en.getName().matches("META-INF/[^/]+\\.(SF|RSA|DSA)"))throw new IllegalStateException("Cannot rewrite a signed JAR");
      try(var input=z.getInputStream(en)){put(dest,en.getName(),input.readAllBytes());}
    }for(var en:changes.entrySet())put(dest,en.getKey(),en.getValue());
   }Files.move(staging,out);
  }finally{Files.deleteIfExists(staging);}
  System.out.println("Wove "+hooks.size()+" audited class sites; "+changes.size()+" total class entries. Candidate SHA-256 "+hash(out));
 }
}
