package me.copimine.waves.build;
import java.util.*;import java.util.zip.*;import java.nio.file.*;import java.io.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import org.objectweb.asm.util.*;
/** Bytecode semantic comparison of the active original and a woven class. Ignore only debug and stack frame formatting. */
public final class MethodParity{
 static Map<String,String> methods(Path jar,String cls)throws Exception{try(var zip=new ZipFile(jar.toFile())){
  var c=new ClassNode();new ClassReader(zip.getInputStream(zip.getEntry(cls+".class"))).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
  var out=new TreeMap<String,String>();for(var m:c.methods){var tx=new Textifier();m.accept(new TraceMethodVisitor(tx));var s=new StringWriter();tx.print(new PrintWriter(s));out.put(m.name+m.desc,s.toString());}return out;
 }}
 public static void main(String[] args)throws Exception{
  var old=Path.of(args[0]);var changed=Path.of(args[1]);var cls="me/copimine/fabric/event/RiftService";var a=methods(old,cls);var b=methods(changed,cls);
  var keys=new TreeSet<String>();keys.addAll(a.keySet());keys.addAll(b.keySet());var diff=new TreeSet<String>();for(var k:keys)if(!Objects.equals(a.get(k),b.get(k)))diff.add(k);
  if(args.length>2&&args[2].equals("weave")){
   var got=diff.stream().map(k->k.substring(0,k.indexOf('('))).collect(java.util.stream.Collectors.toSet());
   if(!got.equals(Set.of("recordParticipantDeath","trialHurtAllowed")))throw new IllegalStateException("Unexpected altered methods "+got);
  }else if(diff.stream().anyMatch(k->k.startsWith("waveSeven")||k.startsWith("recordParticipantDeath")||k.startsWith("trialHurtAllowed")||k.startsWith("tickWave7")))throw new IllegalStateException("Relevant production ABI difference "+diff);
  System.out.println("RiftService identical methods "+(keys.size()-diff.size())+"/"+keys.size()+"; changed="+diff);
 }
}
