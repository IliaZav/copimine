import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
public final class BytecodeCheck {
 public static void main(String[] args) throws Exception {
  int methods=0;
  var links=new TreeMap<String,Integer>();
  try(var z=new ZipFile(args.length>0?args[0]:"CopiMine-R104.jar");var old=new ZipFile("CopiMine-R83.jar")){
   var targets=new TreeSet<>(Files.readAllLines(Path.of("release102/overlay.txt")));
   for(var entry:Collections.list(z.entries())){
    String n=entry.getName();
    if(!n.endsWith(".class"))continue;
    var prior=old.getEntry(n);
    if(prior==null||!Arrays.equals(z.getInputStream(entry).readAllBytes(),old.getInputStream(prior).readAllBytes()))targets.add(n);
    if(n.matches(".*/(OverloadSceneRenderer|SealSceneCamera|SiegeEncounter|SealArenaPresentation|Cinema|ArenaCrown|GuardianMotion|RamRhythm|EchoDuel|Laboratory|ChainDynamics|KilnMotion|WaveFourEncounter)[.]class")) targets.add(n);
   }
   for(String n:targets){
    var c=new ClassNode();
    new ClassReader(z.getInputStream(z.getEntry(n))).accept(c,ClassReader.EXPAND_FRAMES);
    for(MethodNode m:c.methods){
     if((m.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
     for(var ins:m.instructions)if(ins instanceof MethodInsnNode call){
      String edge=c.name.substring(c.name.lastIndexOf('/')+1)+"->"+call.owner.substring(call.owner.lastIndexOf('/')+1)+"."+call.name;
      if(Set.of("ArenaSpectacle->InfernalCourt.furnace","ArenaSpectacle->InfernalCourt.cast","RiftVisuals->InfernalCourt.eclipse",
        "FinaleCoda->InfernalCourt.eclipse","ArenaSpectacle->GuardianRegalia.emit","ArenaSpectacle->Meridian.emit","ArenaSpectacle->AstralVault.architecture",
        "ArenaResonance->ServerPlayer.heal").contains(edge))throw new AssertionError("Rejected path "+edge);
      if(Set.of("SealSceneCamera->Procession.blend","SealSceneCamera->Procession.sample",
        "EchoDuel->EchoTacticalRead.flank","RamRhythm->SiegeCraft.runup","SiegeEncounter->SiegeCraft.emit",
        "ArenaSpectacle->InfernalCourt.shackles","ArenaSpectacle->Sovereign.sectors",
        "AstralVault->Sovereign.mantle","RiftVisuals->AstralVault.facet").contains(edge))
        links.merge(edge,1,Integer::sum);
     }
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
   if(links.size()!=9||links.get("RamRhythm->SiegeCraft.runup")!=2)throw new AssertionError(links);
   System.out.println("R82_LINKS PASS paths="+links.size());
   System.out.println("ASM PASS BasicVerifier+SimpleVerifier classes="+targets.size()+" methods="+methods+" clientLaunched=false");
  }
 }
}
