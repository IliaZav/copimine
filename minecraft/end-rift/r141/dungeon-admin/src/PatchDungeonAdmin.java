import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.Textifier;
import org.objectweb.asm.util.TraceMethodVisitor;
import java.io.*;

// Method-local UI and allow-list patch. The previous R140 route patch and other
// independent changes remain in the composed input.
public final class PatchDungeonAdmin implements Opcodes {
 static ClassNode read(JarFile jar,String name) throws Exception {
   var n=new ClassNode();
   try(var in=jar.getInputStream(jar.getJarEntry(name+".class"))){new ClassReader(in.readAllBytes()).accept(n,0);}
   return n;
 }
 static MethodNode method(ClassNode n,String name,String desc) {
   var list=n.methods.stream().filter(m->m.name.equals(name)&&(desc==null||m.desc.equals(desc))).toList();
   if(list.size()!=1)throw new IllegalArgumentException(n.name+" "+name+" "+list.size()); return list.getFirst();
 }
 static LdcInsnNode anchor(MethodNode m,String value) {
   var list=new ArrayList<LdcInsnNode>();
   for(var n:m.instructions)if(n instanceof LdcInsnNode l && value.equals(l.cst))list.add(l);
   if(list.size()!=1)throw new IllegalArgumentException(m.name+" anchor "+value+" count "+list.size());return list.getFirst();
 }
 static void replace(MethodNode m,String old,String value) {anchor(m,old).cst=value;}
 static void write(Path dir,ClassNode n)throws Exception{
   var f=dir.resolve(n.name+".class");Files.createDirectories(f.getParent());
   var writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);n.accept(writer);Files.write(f,writer.toByteArray());
 }
 static String trace(MethodNode m) {
    var t=new Textifier();m.accept(new TraceMethodVisitor(t));
    var buffer=new StringWriter();t.print(new PrintWriter(buffer));
    return buffer.toString().lines().filter(line -> !line.contains("MAXSTACK") && !line.contains("MAXLOCALS"))
      .reduce("",(a,b)->a+b+"\n");
 }
 static void verifyUntouched(JarFile original,Path out,ClassNode updated,Set<String> changed)throws Exception{
    ClassNode before=read(original,updated.name),after=new ClassNode();
    new ClassReader(Files.readAllBytes(out.resolve(updated.name+".class"))).accept(after,0);
    if(before.methods.size()!=after.methods.size())throw new IllegalStateException("method count changed");
    int count=0;
    for(MethodNode bm:before.methods){
      MethodNode am=method(after,bm.name,bm.desc);
      if(!changed.contains(bm.name)){
        if(!trace(bm).equals(trace(am)))throw new IllegalStateException("unrelated method changed "+updated.name+"."+bm.name+bm.desc);
        count++;
      }
    }
    System.out.println("R141_METHOD_PRESERVATION "+updated.name+" untouched="+count+" changed="+changed);
 }
 public static void main(String[] args)throws Exception{
   try(var jar=new JarFile(args[0])){
    Path out=Path.of(args[1]);
    // The BuilderScreen full source is byte-identical to pre-R140 except the route label.
    // The caller compiles its reviewed replacement separately.
    ClassNode module=read(jar,"me/copimine/fabric/dungeon/DungeonModule");
    MethodNode edit=method(module,"edit",null);
    var removed=new ArrayList<MethodInsnNode>();
    for(var n:edit.instructions)if(n instanceof MethodInsnNode m&&m.owner.equals("me/copimine/fabric/dungeon/DungeonLayout")&&m.name.equals("remove"))removed.add(m);
    if(removed.size()!=1)throw new IllegalStateException("unknown native remove path");
    var save=removed.getFirst().getNext();
    while(save!=null&&save.getOpcode()<0)save=save.getNext();
    if(!(save instanceof MethodInsnNode sm)||!sm.owner.equals(module.name)||!sm.name.equals("save"))throw new IllegalStateException("remove is not followed by native save");
    var clean=new InsnList();clean.add(new VarInsnNode(ALOAD,6));clean.add(new VarInsnNode(ALOAD,1));
    clean.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/dungeon/DungeonLogicEngine","afterAreaRemoved","(Lme/copimine/fabric/dungeon/DungeonLayout$Area;Lnet/minecraft/server/level/ServerPlayer;)V",false));
    edit.instructions.insert(save,clean);write(out,module);verifyUntouched(jar,out,module,Set.of("edit"));
    ClassNode ui=read(jar,"me/copimine/client/admin/AdminHubScreen");
    MethodNode content=method(ui,"content","()V");
    replace(content,"Сводка и преграды","Сводка и преграды арены");
    replace(content,"Продолжить","Продолжить сохранённую попытку");
    replace(content,"Остановить и вернуть арену","Остановить и восстановить арену");
    replace(content,"Завершить попытку и восстановить блоки арены","Отменить попытку и восстановить блоки по журналу");
    replace(content,"Убрать мобов волн","Убрать мобов (не сброс волны)");
    replace(content,"Босс R131","Босс");
    replace(content,"boss_awakening boss_rift boss_overload boss_last_seal victory stop","awakening rift overload last_seal victory stop");
    // This old button listed registered blocks; it never opened an audit panel.
    // Reuse the current safe preview screen, without changing the existing command.
    var classic=anchor(content,"Классик-аудит блоков");
    var tip=anchor(content,"Открыть старую панель /cmadmin blocks");
    var command=anchor(content,"cmadmin blocks");
    AbstractInsnNode code=tip.getNext();
    while(code!=null&&code.getOpcode()<0)code=code.getNext();
    AbstractInsnNode argument=code==null?null:code.getNext();
    while(argument!=null&&argument.getOpcode()<0)argument=argument.getNext();
    if(!(code instanceof LdcInsnNode legacy)||!"server_cmd".equals(legacy.cst)||argument!=command)
      throw new IllegalStateException("unknown classic audit action tuple");
    classic.cst="Восстановление зоны";
    tip.cst="Открыть шкалу истории и безопасный предпросмотр восстановления";
    legacy.cst="grief_zone_ui";command.cst="";
    var a=anchor(content,"Принудит. старт");var before=a.getPrevious();
    if(!(before instanceof VarInsnNode vi)||vi.getOpcode()!=ALOAD||vi.var!=0)throw new IllegalStateException("unknown UI anchor");
    var add=new InsnList();
    add.add(new VarInsnNode(ALOAD,0));
    add.add(new LdcInsnNode("Сбросить текущую волну"));
    add.add(new LdcInsnNode("wave clear"));add.add(new InsnNode(ICONST_1));
    add.add(new MethodInsnNode(INVOKEVIRTUAL,ui.name,"ev","(Ljava/lang/String;Ljava/lang/String;Z)V",false));
    add.add(new VarInsnNode(ALOAD,0));
    add.add(new LdcInsnNode("Сброс волны не восстанавливает арену."));
    add.add(new IntInsnNode(SIPUSH,-14474));
    add.add(new MethodInsnNode(INVOKEVIRTUAL,ui.name,"info","(Ljava/lang/String;I)V",false));
    content.instructions.insertBefore(before,add);write(out,ui);verifyUntouched(jar,out,ui,Set.of("content"));
    ClassNode server=read(jar,"me/copimine/fabric/admin/AdminHubServer");
    MethodNode actions=method(server,"performApproved",null);
    replace(actions,"wave [1-6]|phase [1-4]|core set ([1-9]|[1-5][0-9]|6[0-4])","wave clear|wave [1-6]|phase [1-4]|core set ([1-9]|[1-5][0-9]|6[0-4])");
    for(String key:List.of("awakening","rift","overload","last_seal"))replace(actions,"music boss_"+key,"music "+key);
    write(out,server);verifyUntouched(jar,out,server,Set.of("performApproved"));
   }
 }
}
