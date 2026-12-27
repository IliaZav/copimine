import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
public final class BytecodeCheck {
 public static void main(String[] args) throws Exception {
  int methods=0;
  try(var z=new ZipFile("CopiMine-R81.jar");var old=new ZipFile("CopiMine-R80.jar")){
   var targets=new TreeSet<>(Files.readAllLines(Path.of("release81/overlay.txt")));
   for(var entry:Collections.list(z.entries())){
    String n=entry.getName();
    if(!n.endsWith(".class"))continue;
    var prior=old.getEntry(n);
    if(prior==null||!Arrays.equals(z.getInputStream(entry).readAllBytes(),old.getInputStream(prior).readAllBytes()))targets.add(n);
    if(n.matches(".*/(SealArenaPresentation|Cinema|ArenaCrown|GuardianMotion|RamRhythm|EchoDuel|Laboratory|ChainDynamics|KilnMotion|WaveFourEncounter)[.]class")) targets.add(n);
   }
   for(String n:targets){
    var c=new ClassNode();
    new ClassReader(z.getInputStream(z.getEntry(n))).accept(c,ClassReader.EXPAND_FRAMES);
    for(MethodNode m:c.methods){
     if((m.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
     try {
      new Analyzer<>(new BasicVerifier()).analyze(c.name,m);
      var v=new SimpleVerifier(Type.getObjectType(c.name),Type.getObjectType(c.superName),
       c.interfaces.stream().map(Type::getObjectType).toList(),(c.access & Opcodes.ACC_INTERFACE)!=0);
      v.setClassLoader(BytecodeCheck.class.getClassLoader());
      new Analyzer<>(v).analyze(c.name,m);methods++;
     } catch(Throwable ex){throw new AssertionError(n+" "+m.name+m.desc,ex);}
    }
    Class.forName(c.name.replace('/','.'),false,BytecodeCheck.class.getClassLoader()).getDeclaredMethods();
   }
   System.out.println("ASM PASS BasicVerifier+SimpleVerifier classes="+targets.size()+" methods="+methods+" clientLaunched=false");
  }
 }
}
