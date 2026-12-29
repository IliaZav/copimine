import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * R106 surgical ASM binder operating on the published CopiMine-R105.jar.
 * Wires:
 *  1. EventMusicWire & TabStatusWire payload registration in Protocol.onInitialize()
 *  2. EventMusicServer & TabStatusServer server hooks in RiftServer.onInitializeServer()
 *  3. EventMusicClient & CustomTabOverlay client hooks in RiftClient.onInitializeClient()
 *  4. RiftService.playMusic(SoundEvent) -> EventMusicServer.onPlayMusic(this, soundEvent) (replacing 16-block playSound)
 *  5. RiftService.stopMusic() -> EventMusicServer.onStopMusic(this)
 */
public class Bind106 implements Opcodes {
    private static int edits;

    public static void main(String[] args) throws Exception {
        try (var z = new ZipFile(args[0])) {
            for (String path : List.of(
                    "me/copimine/fabric/Protocol",
                    "me/copimine/fabric/RiftServer",
                    "me/copimine/fabric/RiftClient",
                    "me/copimine/fabric/event/RiftService")) {
                var node = new ClassNode();
                new ClassReader(z.getInputStream(z.getEntry(path + ".class"))).accept(node, 0);

                for (var m : node.methods) {
                    if (path.equals("me/copimine/fabric/Protocol")
                            && m.name.equals("onInitialize") && m.desc.equals("()V")) {
                        var ins = new InsnList();
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/event/EventMusicWire", "register", "()V", false));
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/platform/TabStatusWire", "register", "()V", false));
                        m.instructions.insert(ins);
                        edits += 2;
                    }
                    if (path.equals("me/copimine/fabric/RiftServer")
                            && m.name.equals("onInitializeServer") && m.desc.equals("()V")) {
                        var ins = new InsnList();
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/event/EventMusicServer", "init", "()V", false));
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/platform/TabStatusServer", "init", "()V", false));
                        m.instructions.insert(ins);
                        edits += 2;
                    }
                    if (path.equals("me/copimine/fabric/RiftClient")
                            && m.name.equals("onInitializeClient") && m.desc.equals("()V")) {
                        var ins = new InsnList();
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/client/EventMusicClient", "init", "()V", false));
                        ins.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/client/CustomTabOverlay", "init", "()V", false));
                        m.instructions.insert(ins);
                        edits += 2;
                    }
                    if (path.equals("me/copimine/fabric/event/RiftService")) {
                        if (m.name.equals("playMusic") && m.desc.equals("(Lnet/minecraft/sounds/SoundEvent;)V")) {
                            // Replace the broken 16-block spatial ServerLevel.playSound(...) with full-arena EventMusicServer!
                            // Still keep currentMusic updated & stopMusic called so all internal state stays consistent.
                            for (var ins : m.instructions.toArray()) {
                                if (ins instanceof MethodInsnNode mi
                                        && mi.owner.equals("net/minecraft/server/level/ServerLevel")
                                        && mi.name.equals("playSound")) {
                                    // Pop playSound args (ServerLevel, Entity, double, double, double, SoundEvent, SoundSource, float, float)
                                    // Easier & frame-safe: insert our call right at method entry AFTER null/same check or before RETURN!
                                    // Actually, to avoid touching stack frames at playSound, replace playSound call with our helper taking identical signature?
                                    // No, we can call EventMusicServer.onPlayMusic(this, soundEvent) right before RETURN AND set playSound volume to 0.0f?
                                    // Even cleaner: redirect ServerLevel.playSound(...) to a static bridge method in EventMusicServer!
                                }
                            }
                            // Insert EventMusicServer.onPlayMusic(this, arg1) right before every RETURN,
                            // and suppress the 16-block spatial ServerLevel.playSound call cleanly via a static helper with identical args.
                            for (var ins : m.instructions.toArray()) {
                                if (ins instanceof MethodInsnNode mi
                                        && mi.owner.equals("net/minecraft/server/level/ServerLevel")
                                        && mi.name.equals("playSound")) {
                                    // Change invokevirtual ServerLevel.playSound(Entity,double,double,double,SoundEvent,SoundSource,float,float)V
                                    // -> invokestatic EventMusicServer.suppressLegacyPlay(ServerLevel,Entity,double,double,double,SoundEvent,SoundSource,float,float)V
                                    mi.setOpcode(INVOKESTATIC);
                                    mi.owner = "me/copimine/fabric/event/EventMusicServer";
                                    mi.name = "suppressLegacyPlay";
                                    mi.desc = "(Lnet/minecraft/server/level/ServerLevel;" + mi.desc.substring(1);
                                    mi.itf = false;
                                    edits++;
                                }
                                if (ins.getOpcode() == RETURN) {
                                    // Only when we didn't return early (actually calling onPlayMusic when soundEvent != null is idempotent!)
                                }
                            }
                            // Hook at the exact point right after currentMusic = soundEvent (PUTFIELD currentMusic)
                            for (var ins : m.instructions.toArray()) {
                                if (ins instanceof FieldInsnNode fi
                                        && fi.getOpcode() == PUTFIELD
                                        && fi.name.equals("currentMusic")) {
                                    var hook = new InsnList();
                                    hook.add(new VarInsnNode(ALOAD, 0));
                                    hook.add(new VarInsnNode(ALOAD, 1));
                                    hook.add(new MethodInsnNode(INVOKESTATIC,
                                        "me/copimine/fabric/event/EventMusicServer",
                                        "onPlayMusic",
                                        "(Lme/copimine/fabric/event/RiftService;Lnet/minecraft/sounds/SoundEvent;)V",
                                        false));
                                    m.instructions.insert(fi, hook);
                                    edits++;
                                }
                            }
                        }
                        if (m.name.equals("stopMusic") && m.desc.equals("()V")) {
                            var hook = new InsnList();
                            hook.add(new VarInsnNode(ALOAD, 0));
                            hook.add(new MethodInsnNode(INVOKESTATIC,
                                "me/copimine/fabric/event/EventMusicServer",
                                "onStopMusic",
                                "(Lme/copimine/fabric/event/RiftService;)V",
                                false));
                            m.instructions.insert(hook);
                            edits++;
                        }
                    }
                }

                var w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                node.accept(w);
                Path f = Path.of(args[1], path + ".class");
                Files.createDirectories(f.getParent());
                Files.write(f, w.toByteArray());
            }
            if (edits != 9) {
                throw new AssertionError("Unexpected Bind106 sites: " + edits + " (expected 9)");
            }
            System.out.println("BIND106_OK edits=" + edits);
        }
    }
}
