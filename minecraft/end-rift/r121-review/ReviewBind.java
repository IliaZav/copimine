import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Three bounded repairs against an exact released class set. No registrations, auth or state formats change. */
public class ReviewBind implements Opcodes {
    static final String P="me/copimine/fabric/", PL="net/minecraft/server/players/PlayerList";
    static final String[] targets={P+"artifacts/Artifacts",P+"event/RiftService",P+"event/EventAdminCommands",P+"narcotics/ElixirTolerance"};
    static void require(boolean test,String what){if(!test)throw new IllegalStateException(what);}
    static void replace(ClassNode c,String method,Map<String,String> labels,Map<String,Integer> expected){
        var counts=new HashMap<String,Integer>();
        for(var m:c.methods){if(method!=null&&!method.equals(m.name))continue;
            for(var ins:m.instructions)if(ins instanceof LdcInsnNode x && x.cst instanceof String old && labels.containsKey(old)){
                x.cst=labels.get(old);counts.merge(old,1,Integer::sum);
            }
        }
        require(counts.equals(expected),"string baseline mismatch: "+counts);
    }
    static void guard(ClassNode c){
        MethodNode shutdown=c.methods.stream().filter(m->m.name.equals("shutdown")&&m.desc.equals("(Lnet/minecraft/server/MinecraftServer;)V")).findFirst().orElseThrow();
        int n=0;String desc="(L"+PL+";)Ljava/util/List;";
        for(var ins:shutdown.instructions)if(ins instanceof MethodInsnNode old &&old.getOpcode()==INVOKEVIRTUAL&&old.name.equals("getPlayers")&&old.owner.equals(PL)&&old.desc.equals("()Ljava/util/List;")){
            shutdown.instructions.set(old,new MethodInsnNode(INVOKESTATIC,c.name,"connectedAtShutdown",desc,false));n++;
        }
        require(n==1 && c.methods.stream().noneMatch(m->m.name.equals("connectedAtShutdown")),"unsafe guard shape");
        // Preserve the original per-player clear and all three unconditional map clears.
        MethodNode m=new MethodNode(ACC_PRIVATE|ACC_STATIC,"connectedAtShutdown",desc,null,null);
        Label ok=new Label();m.visitCode();m.visitVarInsn(ALOAD,0);m.visitJumpInsn(IFNONNULL,ok);
        m.visitMethodInsn(INVOKESTATIC,"java/util/List","of","()Ljava/util/List;",true);m.visitInsn(ARETURN);
        m.visitLabel(ok);m.visitFrame(F_SAME,0,null,0,null);m.visitVarInsn(ALOAD,0);m.visitMethodInsn(INVOKEVIRTUAL,PL,"getPlayers","()Ljava/util/List;",false);
        m.visitInsn(ARETURN);m.visitMaxs(1,1);m.visitEnd();c.methods.add(m);
    }
    public static void main(String[] args)throws Exception{
        try(ZipFile z=new ZipFile(args[0])){
            var all=new ArrayList<>(List.of(targets));all.addAll(List.of(NavigationBind.targets));all.addAll(List.of(ArtifactBind.targets));all.addAll(List.of(BossReviewBind.targets));all.addAll(List.of(SceneReviewBind.targets));
            all.addAll(List.of(BrewReviewBind.targets));all.addAll(List.of(VisualReviewBind.targets));all.addAll(List.of(WallReviewBind.targets));
            all.addAll(List.of(SceneProofBind.targets));all.addAll(List.of(ReferenceBind.targets));all.addAll(List.of(LoginPresentationBind.targets));for(String target:all){
                ClassReader r=new ClassReader(z.getInputStream(z.getEntry(target+".class")));ClassNode c=new ClassNode();r.accept(c,0);
                if(List.of(LoginPresentationBind.targets).contains(target)) LoginPresentationBind.patch(c);
                else if(List.of(ReferenceBind.targets).contains(target)) ReferenceBind.patch(c);
                else if(List.of(SceneProofBind.targets).contains(target)) SceneProofBind.patch(c);
                else if(List.of(WallReviewBind.targets).contains(target)) WallReviewBind.patch(c);
                else if(List.of(VisualReviewBind.targets).contains(target)) VisualReviewBind.patch(c);
                else if(List.of(BrewReviewBind.targets).contains(target)) BrewReviewBind.patch(c);
                else if(List.of(SceneReviewBind.targets).contains(target)) SceneReviewBind.patch(c);
                else if(List.of(BossReviewBind.targets).contains(target)) BossReviewBind.patch(c);
                else if(List.of(NavigationBind.targets).contains(target)) NavigationBind.patch(c);
                else if(List.of(ArtifactBind.targets).contains(target)) ArtifactBind.patch(c);
                else if(target.endsWith("/Artifacts")){
                    Map<String,String> map=Map.of("feta","Фета","kola","Кола","girion","Гирион","sbp","СБП","sos","СОС","drun","Друн","chups","Чупс","borshevik","Борщевик");
                    Map<String,String> names=new HashMap<>();Map<String,Integer> counts=new HashMap<>();
                    map.forEach((key,name)->{String k="Обрывок из книги рецептов • ";names.put(k+key,k+name);counts.put(k+key,1);});replace(c,"registerItems",names,counts);ArtifactBind.registry(c);
                }else if(target.endsWith("/RiftService")){
                    BossReviewBind.patch(c);
                    String a="Сначала /cmrift arena set <радиус>",b="Контрольная точка повреждена. Восстановите резервную копию или завершите попытку через /cmrift stop.",d="Сначала завершите повреждённую попытку через /cmrift stop.";
                    replace(c,null,Map.of(a,"Сначала наведитесь на блок ядра: /cmend core set <игроки>",b,b.replace("/cmrift stop","/cmend stop"),d,d.replace("/cmrift stop","/cmend stop")),Map.of(a,1,b,1,d,2));
                }else if(target.endsWith("/EventAdminCommands")){
                    BossReviewBind.patch(c);
                    int hits=0;for(var m:c.methods)for(var ins:m.instructions)if(ins instanceof LdcInsnNode x && x.cst instanceof String val && val.contains("/cmevent ")){
                        require(val.startsWith("Команду /cmevent ")||val.startsWith("§a[CopiMine Event]§r Команды управления ивентом"),"unexpected command instruction");
                        x.cst=val.replace("(/cmevent или /cmend)","(/cmend)").replace("/cmevent ","/cmend ");hits++;
                    }require(hits==3,"exact old help instruction count");
                }else guard(c);
                if(target.equals("me/copimine/client/SealSceneCamera"))SceneProofBind.camera(c);
                if(target.equals("me/copimine/client/ArenaSpectacle"))SceneProofBind.spectacle(c);
                ClassWriter w=new ClassWriter(r,0);c.accept(w);
                Path out=Path.of(args[1]).resolve(target+".class");Files.createDirectories(out.getParent());Files.write(out,w.toByteArray());
            }
        }
    }
}
