import java.nio.file.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Pinned R117 surgery; only structure marker routing and two renderer bodies. */
public final class Bind118 implements Opcodes {
 static final String E="me/copimine/fabric/event/", C="me/copimine/client/", R=E+"RiftService";
 static final String STRUCT="me/copimine/fabric/RiftMobs$Structure";
 static final String SUBMIT="(L"+C+"RiftStructures$StructureState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";
 static ClassNode read(ZipFile z,String n)throws Exception{
    var c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(n+".class"))).accept(c,0);return c;
 }
 static MethodNode only(ClassNode c,String name,String desc){
    var a=c.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).toList();
    if(a.size()!=1)throw new IllegalStateException(c.name+" "+name+" "+a.size());
    return a.getFirst();
 }
 static void write(Path out,ClassNode n)throws Exception{
    ClassWriter cw=new ClassWriter(ClassWriter.COMPUTE_MAXS);n.accept(cw);Path f=out.resolve(n.name+".class");
    Files.createDirectories(f.getParent());Files.write(f,cw.toByteArray());
 }
 static void renderer(ZipFile z,Path out,String type,String helper)throws Exception{
    ClassNode c=read(z,C+"RiftStructures$"+type+"Renderer");MethodNode m=only(c,"submit",SUBMIT);
    m.instructions.clear();m.localVariables=null;m.tryCatchBlocks.clear();
    m.visibleLocalVariableAnnotations=null;m.invisibleLocalVariableAnnotations=null;
    for(int i=1;i<=4;i++)m.instructions.add(new VarInsnNode(ALOAD,i));
    m.instructions.add(new MethodInsnNode(INVOKESTATIC,C+helper,"submit",SUBMIT,false));
    m.instructions.add(new InsnNode(RETURN));write(out,c);
 }
 public static void main(String[] args)throws Exception{
    Path out=Path.of(args[1]);
    try(var z=new ZipFile(args[0])){
       ClassNode r=read(z,R);MethodNode m=only(r,"tickStructure","(L"+STRUCT+";)V");
       if(java.util.Arrays.stream(m.instructions.toArray()).noneMatch(i->i instanceof MethodInsnNode x&&x.owner.equals(E+"CmEndCommands")&&x.name.equals("idleTick")))throw new IllegalStateException("R108 binding missing");
       var l=new InsnList();var next=new LabelNode();l.add(new VarInsnNode(ALOAD,1));
       l.add(new MethodInsnNode(INVOKESTATIC,E+"InitialRuneMarkers","tick","(L"+STRUCT+";)Z",false));
       l.add(new JumpInsnNode(IFEQ,next));l.add(new InsnNode(RETURN));l.add(next);l.add(new FrameNode(F_SAME,0,null,0,null));
       m.instructions.insert(l);write(out,r);
       renderer(z,out,"Seal","RuneFloorVisual");renderer(z,out,"Core","CoreVoxelVisual");
       // Previous W1 renderer cancellation concealed the existing entity. Preserve actual server receiver.
       ClassNode mix=read(z,"me/copimine/w1vanilla/client/VanillaCoreRendererMixin");
       m=only(mix,"cmW1$vanillaReceiverOwnsVisual","(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V");
       if(java.util.Arrays.stream(m.instructions.toArray()).noneMatch(i->i instanceof MethodInsnNode x&&x.name.equals("cancel")))throw new IllegalStateException("old cancellation missing");
       m.instructions.clear();m.localVariables=null;m.tryCatchBlocks.clear();
       m.instructions.add(new InsnNode(RETURN));write(out,mix);
    }
 }
}
