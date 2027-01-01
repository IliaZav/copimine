import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class PatchLegacyRoutes implements Opcodes {
    private static MethodNode exact(ClassNode node, String name, String descriptor) {
        return node.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(descriptor)).findFirst().orElseThrow();
    }
    private static void requiresNew(MethodNode m,String type) {
        long count=Arrays.stream(m.instructions.toArray()).filter(i->i instanceof TypeInsnNode t && t.getOpcode()==NEW && t.desc.equals(type)).count();
        if(count!=1)throw new IllegalStateException("R133 legacy route changed: "+m.name+" count="+count);
    }
    private static void clearCode(MethodNode m){
        m.instructions.clear();m.tryCatchBlocks.clear();m.localVariables=null;
        m.visibleLocalVariableAnnotations=null;m.invisibleLocalVariableAnnotations=null;
    }
    public static void main(String[] args)throws Exception{
        Path in=Path.of(args[0]),out=Path.of(args[1]);
        var reader=new ClassReader(Files.readAllBytes(in));
        var node=new ClassNode();reader.accept(node,0);
        if(node.name.equals("me/copimine/fabric/admin/AdminModule")){
            var m=exact(node,"openConsole","(Lnet/minecraft/commands/CommandSourceStack;)I");
            requiresNew(m,"me/copimine/fabric/Protocol$AdminFrame");
            clearCode(m);
            m.instructions.add(new VarInsnNode(ALOAD,0));
            m.instructions.add(new InsnNode(ICONST_0));
            m.instructions.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/admin/AdminHubRoute","open","(Lnet/minecraft/commands/CommandSourceStack;I)I",false));
            m.instructions.add(new InsnNode(IRETURN));
            m.maxStack=2;m.maxLocals=1;
            System.out.println("PATCH AdminModule.openConsole -> AdminHubRoute.open (no old frame)");
        }else if(node.name.equals("me/copimine/fabric/RiftClient")){
            // Keep the old wire receiver registered for compatibility, but never construct AdminScreen.
            // Separate WorldScreen and all other receivers remain unchanged.
            var m=exact(node,"lambda$onInitializeClient$20","(Lme/copimine/fabric/Protocol$AdminFrame;Lnet/fabricmc/fabric/api/client/networking/v1/ClientPlayNetworking$Context;)V");
            requiresNew(m,"me/copimine/client/AdminScreen");
            clearCode(m);m.instructions.add(new InsnNode(RETURN));m.maxStack=0;
            System.out.println("PATCH RiftClient legacy AdminFrame receiver -> ignore");
        }else throw new IllegalStateException("unexpected input class: "+node.name);
        var writer=new ClassWriter(reader,0);node.accept(writer);
        Files.createDirectories(out.getParent());Files.write(out,writer.toByteArray());
    }
}

