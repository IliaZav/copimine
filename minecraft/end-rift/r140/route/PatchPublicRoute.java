import java.nio.file.*;import java.util.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Method-local changes only. Apply after other disjoint method overlays if necessary. */
public final class PatchPublicRoute implements Opcodes {
 static final String E="me/copimine/fabric/event/", R=E+"RiftService", P=E+"PublicWaveRoute", D="me/copimine/endevent/domain/", PH=D+"EventPhase", S="Ljava/lang/String;";
 static final String PLAYER="Lnet/minecraft/server/level/ServerPlayer;", WAVE_DESC="("+PLAYER+"I)I";
 static MethodInsnNode helper(String n,String d){return new MethodInsnNode(INVOKESTATIC,P,n,d,false);}
 static boolean call(AbstractInsnNode i,String owner,String name,String desc){return i instanceof MethodInsnNode m&&m.owner.equals(owner)&&m.name.equals(name)&&(desc==null||m.desc.equals(desc));}
 static boolean field(AbstractInsnNode i,String owner,String name){return i instanceof FieldInsnNode f&&f.owner.equals(owner)&&f.name.equals(name);}
 static boolean lit(AbstractInsnNode i,String s){return i instanceof LdcInsnNode l&&s.equals(l.cst);}
 static int intValue(AbstractInsnNode i){if(i instanceof IntInsnNode t)return t.operand;if(i instanceof InsnNode&&i.getOpcode()>=ICONST_M1&&i.getOpcode()<=ICONST_5)return i.getOpcode()-ICONST_0;if(i instanceof LdcInsnNode l&&l.cst instanceof Integer n)return n;return Integer.MIN_VALUE;}
 static AbstractInsnNode prev(AbstractInsnNode i){do{i=i.getPrevious();}while(i!=null&&i.getOpcode()<0);return i;}
 static AbstractInsnNode next(AbstractInsnNode i){do{i=i.getNext();}while(i!=null&&i.getOpcode()<0);return i;}
 static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
 static MethodInsnNode num(){return helper("number","(I)I");}
 static MethodInsnNode phaseLabel(){return helper("phase","(L"+PH+";)"+S);}
 static void count(Map<String,Integer> ct,String s){ct.merge(s,1,Integer::sum);}
 static void exact(Map<String,Integer> ct,String s,int n){need(ct.getOrDefault(s,0)==n,s+" found "+ct.getOrDefault(s,0)+", expected "+n);}
 static String label(String cn,String s){
  if(cn.endsWith("/CmEndCommands")||cn.endsWith("/EventAdminCommands")||cn.equals(R))
   s=s.replace("wave_1..wave_7","wave_1..wave_6").replace("wave_1..7","wave_1..6").replace("wave <1..7>","wave <1..6>").replace("волне 1–7","волне 1–6").replace("Волна 1..7","Волна 1..6").replace("Для седьмой волны","Для шестой волны").replace("Для седьмой волны","Для шестой волны").replace("после седьмой волны","после шестой волны").replace("SELFTEST OK: 7 waves","SELFTEST OK: 6 active waves");
  if(cn.endsWith("/EchoNative")||cn.endsWith("/EchoAftermath")||cn.endsWith("/PlayerHubClient$HubScreen"))
   if(s.chars().anyMatch(c->c>=0x410&&c<=0x44f))s=s.replace("VII","VI");
  if(cn.endsWith("/AdminHubScreen"))
   s=s.replace("1–5/7","1–6").replace("1–5 и 7","1–6").replace("Волна VI — архивная.","Волна VI — личное Эхо.");
  if(cn.endsWith("/AdminHubServer"))s=s.replace("wave [1-7]","wave [1-6]");
  if(cn.endsWith("/AdminBridgeOps")&&s.equals("1..7"))s="1..6";
  if(cn.endsWith("/BuilderScreen")&&s.equals("Волна 7 (Эхо)"))s="Волна 6 (Эхо)";
  return s;
 }
 public static void main(String[] args)throws Exception{
  var reader=new ClassReader(Files.readAllBytes(Path.of(args[0])));var cn=new ClassNode();reader.accept(cn,0);
  String c=cn.name;Map<String,Integer> ct=new LinkedHashMap<>();
  MethodNode originalWave=null;boolean frames=false;
  for(MethodNode m:cn.methods){
   String n=m.name;
   for(AbstractInsnNode i:m.instructions.toArray()){
    if(i instanceof LdcInsnNode l&&l.cst instanceof String old){String neo=label(c,old);if(!old.equals(neo)){l.cst=neo;count(ct,"labels");}}
    if(c.equals(R)){
     if(n.equals("wave")&&m.desc.equals(WAVE_DESC)||n.equals("afterIntermission")){
      if(call(i,D+"EndRiftObjective","title","(I)"+S)){
       var p=prev(i);var q=prev(p);
       need(p instanceof VarInsnNode v&&v.var==2&&v.getOpcode()==ILOAD&&q instanceof VarInsnNode w&&w.var==2&&w.getOpcode()==ILOAD,"wave announcement stack");
       m.instructions.insert(q,num());count(ct,n+"Label");
      }
     }
     if(n.equals("statusLine")){
      if(field(i,E+"RunState","wave")&&i.getOpcode()==GETFIELD){m.instructions.insert(i,num());count(ct,"statusNum");}
      if(field(i,R,"phase")&&i.getOpcode()==GETFIELD){m.instructions.insert(i,phaseLabel());count(ct,"statusPhase");}
     }
     if(n.equals("completeWave")||n.equals("finishVictory")){
      if(field(i,E+"RunState","wave")&&call(next(i),"java/lang/Integer","valueOf","(I)Ljava/lang/Integer;")){m.instructions.insert(i,num());count(ct,n+"FeedNum");}
      if(n.equals("completeWave")&&call(i,PH,"name","()"+S)){m.instructions.set(i,phaseLabel());count(ct,"feedPhase");}
     }
     if(n.equals("music")&&call(i,"java/lang/String","toLowerCase","(Ljava/util/Locale;)"+S)){m.instructions.insert(i,helper("musicInput","("+S+")"+S));count(ct,"music");}
     if(n.equals("runDiagnostic")&&i instanceof IincInsnNode v&&v.var==3&&v.incr==1&&ct.getOrDefault("diagnostic",0)==0){
      InsnList l=new InsnList();l.add(new VarInsnNode(ILOAD,3));l.add(new MethodInsnNode(INVOKESTATIC,E+"CompactFlow","next","(I)I",false));l.add(new VarInsnNode(ISTORE,3));m.instructions.insertBefore(i,l);m.instructions.remove(i);count(ct,"diagnostic");
     }
    }
    if(c.equals(E+"EventAdminCommands")){
     if(n.equals("registerRoot")&&call(i,"net/minecraft/commands/arguments/IntegerArgument","integer",null)&&intValue(prev(i))==7&&intValue(prev(prev(i)))==1&&lit(prev(prev(prev(i))),"wave")){
      m.instructions.set(prev(i),new IntInsnNode(BIPUSH,6));count(ct,"limit");}
     if(n.equals("cmdMusic")&&call(i,"java/lang/String","toLowerCase","(Ljava/util/Locale;)"+S)){m.instructions.insert(i,helper("musicInput","("+S+")"+S));count(ct,"music");}
     if(n.equals("lambda$cmdMusic$1")&&i instanceof VarInsnNode v&&v.getOpcode()==ALOAD&&v.var==0){m.instructions.insert(i,helper("musicLabel","("+S+")"+S));count(ct,"musicLabel");}
    }
    if(c.equals(E+"WaveClear")){
     if(n.equals("lambda$register$1")&&field(i,E+"RunState","wave")&&i.getOpcode()==GETFIELD){m.instructions.insert(i,num());count(ct,"compareAndLabel");}
     if(n.equals("lambda$clear$0")&&i instanceof VarInsnNode v&&v.getOpcode()==ILOAD&&v.var==0){m.instructions.insert(i,num());count(ct,"clearLabel");}
    }
    if(c.endsWith("/AdminHubScreen")&&n.equals("content")&&i.getOpcode()==IASTORE&&intValue(prev(i))==7&&intValue(prev(prev(i)))==5){
     m.instructions.set(prev(i),new IntInsnNode(BIPUSH,6));count(ct,"button");}
    if(c.endsWith("/ApiModule")&&n.equals("lambda$onInitializeServer$2")||c.endsWith("/NativeSiteModule")&&n.equals("snapshot")||c.endsWith("/AdminHubServer")&&n.equals("buildSnapshot")){
      if(call(i,R,"wave","()I")){m.instructions.insert(i,num());count(ct,"snapshotNum");}
      if(call(i,PH,"name","()"+S)){m.instructions.set(i,phaseLabel());count(ct,"snapshotPhase");}
    }
    if(c.equals(E+"RouteGuide")&&n.equals("next")&&i instanceof InvokeDynamicInsnNode d&&d.desc.equals("(I)"+S)&&Arrays.asList(d.bsmArgs).stream().anyMatch(v->v instanceof String h&&h.contains("волна"))){
      m.instructions.set(i,helper("routeHint","(I)"+S));count(ct,"guide");
    }
    if(c.equals(D+"EndRiftObjective")&&n.equals("title")&&i.getOpcode()==ARETURN){
      InsnList l=new InsnList();l.add(new VarInsnNode(ILOAD,0));l.add(new InsnNode(SWAP));l.add(helper("title","(I"+S+")"+S));m.instructions.insertBefore(i,l);count(ct,"title");
    }
   }
   if(c.equals(R)&&n.equals("wave")&&m.desc.equals(WAVE_DESC))originalWave=m;
  }
  if(c.equals(R)){
   need(originalWave!=null,"missing internal wave method");originalWave.name="r140$waveInternal";originalWave.access=(originalWave.access&~(ACC_PUBLIC|ACC_PROTECTED))|ACC_PRIVATE|ACC_SYNTHETIC;
   var m=new MethodNode(ACC_PUBLIC,"wave",WAVE_DESC,null,null);
   var ok=new LabelNode();m.instructions.add(new VarInsnNode(ILOAD,2));m.instructions.add(helper("command","(I)I"));m.instructions.add(new VarInsnNode(ISTORE,2));
   m.instructions.add(new VarInsnNode(ILOAD,2));m.instructions.add(new JumpInsnNode(IFGE,ok));m.instructions.add(new VarInsnNode(ALOAD,0));m.instructions.add(new VarInsnNode(ALOAD,1));m.instructions.add(new LdcInsnNode("Волна 1..6"));
   m.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,R,"fail","("+PLAYER+S+")I",false));m.instructions.add(new InsnNode(IRETURN));
   m.instructions.add(ok);m.instructions.add(new FrameNode(F_SAME,0,null,0,null));
   m.instructions.add(new VarInsnNode(ALOAD,0));m.instructions.add(new VarInsnNode(ALOAD,1));m.instructions.add(new VarInsnNode(ILOAD,2));m.instructions.add(new MethodInsnNode(INVOKESPECIAL,R,originalWave.name,WAVE_DESC,false));m.instructions.add(new InsnNode(IRETURN));
   m.maxLocals=3;m.maxStack=3;cn.methods.add(m);exact(ct,"waveLabel",1);exact(ct,"afterIntermissionLabel",1);exact(ct,"statusNum",1);exact(ct,"statusPhase",1);exact(ct,"completeWaveFeedNum",1);exact(ct,"finishVictoryFeedNum",1);exact(ct,"feedPhase",1);exact(ct,"music",1);exact(ct,"diagnostic",1);
  }else if(c.equals(E+"EventAdminCommands")){exact(ct,"limit",1);exact(ct,"music",1);exact(ct,"musicLabel",1);}
  else if(c.equals(E+"WaveClear")){exact(ct,"compareAndLabel",2);exact(ct,"clearLabel",2);}
  else if(c.endsWith("/AdminHubScreen")){exact(ct,"button",1);exact(ct,"labels",3);}
  else if(c.endsWith("/ApiModule")){exact(ct,"snapshotNum",1);exact(ct,"snapshotPhase",2);}
  else if(c.endsWith("/NativeSiteModule")||c.endsWith("/AdminHubServer")){exact(ct,"snapshotNum",1);exact(ct,"snapshotPhase",1);}
  else if(c.equals(E+"RouteGuide")){exact(ct,"guide",1);}
  else if(c.equals(D+"EndRiftObjective")){exact(ct,"title",1);}
  else need(ct.getOrDefault("labels",0)>0,"no requested labels for "+c);
  var w=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);cn.accept(w);Files.write(Path.of(args[1]),w.toByteArray());
  System.out.println(c+" "+ct);
 }
}
