import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * R107 surgical ASM binder operating on verified CopiMine-R106.jar.
 * Wires:
 *  1. AdminHubWire.register() in Protocol.onInitialize()
 *  2. AdminHubServer.init() in RiftServer.onInitializeServer()
 *  3. AdminHubClient.init() in RiftClient.onInitializeClient()
 *  4. AdminModule.openConsole(CommandSourceStack) -> if (AdminHubServer.openHub(source, 0)) return 1;
 *  5. WorldModule.openForOperator(CommandSourceStack, boolean) -> if (AdminHubServer.openHub(source, 2)) return 1;
 */
public class Bind107 implements Opcodes {
    private static int edits;

    public static void main(String[] args) throws Exception {
        try (var z = new ZipFile(args[0])) {
            for (String path : List.of(
                    "me/copimine/fabric/Protocol",
                    "me/copimine/fabric/RiftServer",
                    "me/copimine/fabric/RiftClient",
                    "me/copimine/fabric/admin/AdminModule",
                    "me/copimine/fabric/world/WorldModule")) {
                var node = new ClassNode();
                new ClassReader(z.getInputStream(z.getEntry(path + ".class"))).accept(node, 0);

                for (var m : node.methods) {
                    if (path.equals("me/copimine/fabric/Protocol")
                            && m.name.equals("onInitialize") && m.desc.equals("()V")) {
                        var ins = new InsnList();
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/admin/AdminHubWire", "register", "()V", false));
                        m.instructions.insert(ins);
                        edits++;
                    }
                    if (path.equals("me/copimine/fabric/RiftServer")
                            && m.name.equals("onInitializeServer") && m.desc.equals("()V")) {
                        var ins = new InsnList();
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/admin/AdminHubServer", "init", "()V", false));
                        m.instructions.insert(ins);
                        edits++;
                    }
                    if (path.equals("me/copimine/fabric/RiftClient")
                            && m.name.equals("onInitializeClient") && m.desc.equals("()V")) {
                        var ins = new InsnList();
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/client/admin/AdminHubClient", "init", "()V", false));
                        m.instructions.insert(ins);
                        edits++;
                    }
                    if (path.equals("me/copimine/fabric/admin/AdminModule")
                            && m.name.equals("openConsole")
                            && m.desc.equals("(Lnet/minecraft/commands/CommandSourceStack;)I")) {
                        var ins = new InsnList();
                        var cont = new LabelNode();
                        ins.add(new VarInsnNode(ALOAD, 0));
                        ins.add(new InsnNode(ICONST_0));
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/admin/AdminHubServer", "openHub",
                            "(Lnet/minecraft/commands/CommandSourceStack;I)Z", false));
                        ins.add(new JumpInsnNode(IFEQ, cont));
                        ins.add(new InsnNode(ICONST_1));
                        ins.add(new InsnNode(IRETURN));
                        ins.add(cont);
                        m.instructions.insert(ins);
                        edits++;
                    }
                    if (path.equals("me/copimine/fabric/world/WorldModule")
                            && m.name.equals("openForOperator")
                            && m.desc.equals("(Lnet/minecraft/commands/CommandSourceStack;Z)I")) {
                        var ins = new InsnList();
                        var cont = new LabelNode();
                        ins.add(new VarInsnNode(ALOAD, 0));
                        ins.add(new InsnNode(ICONST_2));
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/admin/AdminHubServer", "openHub",
                            "(Lnet/minecraft/commands/CommandSourceStack;I)Z", false));
                        ins.add(new JumpInsnNode(IFEQ, cont));
                        ins.add(new InsnNode(ICONST_1));
                        ins.add(new InsnNode(IRETURN));
                        ins.add(cont);
                        m.instructions.insert(ins);
                        edits++;
                    }
                }

                // Recompute frames cleanly on methods with new branches (AdminModule, WorldModule)
                int flags = (path.endsWith("AdminModule") || path.endsWith("WorldModule"))
                    ? ClassWriter.COMPUTE_FRAMES : ClassWriter.COMPUTE_MAXS;
                var w = new ClassWriter(flags) {
                    @Override
                    protected String getCommonSuperClass(String type1, String type2) {
                        return "java/lang/Object";
                    }
                };
                node.accept(w);
                Path f = Path.of(args[1], path + ".class");
                Files.createDirectories(f.getParent());
                Files.write(f, w.toByteArray());
            }
            if (edits != 5) {
                throw new AssertionError("Unexpected Bind107 sites: " + edits + " (expected 5)");
            }
            System.out.println("BIND107_OK edits=" + edits);
        }
    }
}
