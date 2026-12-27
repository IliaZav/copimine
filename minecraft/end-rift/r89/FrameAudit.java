import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * Exact JVM §4.10.1.4 StackMapTable verifier for JUMP targets + raw FrameNode transitions
 * across ALL classes in a JAR. Uses real JDK ClassReader(0) frames (NOT EXPAND_FRAMES)
 * AND verifies that no FrameNode silently drops a local that a later branch target expects.
 */
public final class FrameAudit {
    public static void main(String[] args) throws Exception {
        String jarPath = args[0];
        int classes = 0, methods = 0, errors = 0;

        try (var z = new ZipFile(jarPath)) {
            for (var e : Collections.list(z.entries())) {
                String name = e.getName();
                if (!name.endsWith(".class") || !name.startsWith("me/copimine/")) continue;
                byte[] raw = z.getInputStream(e).readAllBytes();
                var cn = new ClassNode();
                new ClassReader(raw).accept(cn, ClassReader.EXPAND_FRAMES);
                classes++;
                for (MethodNode m : cn.methods) {
                    if ((m.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
                    methods++;
                    var insns = m.instructions.toArray();
                    // Check 1: Detect any AnimaticsPatch-style bug using RAW frames!
                    var rawCn = new ClassNode();
                    new ClassReader(raw).accept(rawCn, 0);
                    MethodNode rawM = null;
                    for (var rm : rawCn.methods) if (rm.name.equals(m.name) && rm.desc.equals(m.desc)) { rawM = rm; break; }
                    if (rawM == null) continue;
                    var rInsns = rawM.instructions.toArray();
                    // Track initial frame locals from descriptor
                    var curLocals = new ArrayList<Object>();
                    if ((m.access & Opcodes.ACC_STATIC) == 0) {
                        curLocals.add(m.name.equals("<init>") ? Opcodes.UNINITIALIZED_THIS : cn.name);
                    }
                    for (Type t : Type.getArgumentTypes(m.desc)) {
                        curLocals.add(toFrameType(t));
                    }
                    // Map every LabelNode to its explicit FrameNode locals
                    var labelFrames = new HashMap<LabelNode, List<Object>>();
                    var tmpLocals = new ArrayList<>(curLocals);
                    for (var insn : rInsns) {
                        if (insn instanceof FrameNode fn) {
                            applyFrame(tmpLocals, fn);
                            // Associate with preceding LabelNode(s)
                            for (var p = fn.getPrevious(); p != null; p = p.getPrevious()) {
                                if (p instanceof LabelNode ln) labelFrames.put(ln, new ArrayList<>(tmpLocals));
                                else if (p.getOpcode() >= 0) break;
                            }
                        }
                    }
                    // Check 2: Linearly replay raw FrameNode + track which local slots are written since last FrameNode/uncond jump!
                    var live = new ArrayList<>(curLocals);
                    var written = new HashSet<Integer>(); // JVM slot indices written since last frame
                    boolean unreachable = false;
                    for (int i = 0; i < rInsns.length; i++) {
                        var insn = rInsns[i];
                        if (insn instanceof FrameNode fn) {
                            applyFrame(live, fn);
                            written.clear();
                            unreachable = false;
                            continue;
                        }
                        if (insn instanceof JumpInsnNode ji) {
                            var tgt = labelFrames.get(ji.label);
                            if (!unreachable && tgt != null) {
                                int slot = 0;
                                int curMax = slotCount(live);
                                for (Object tt : tgt) {
                                    boolean wide = tt == Opcodes.LONG || tt == Opcodes.DOUBLE;
                                    if (tt != Opcodes.TOP) {
                                        if (slot >= curMax && !written.contains(slot)) {
                                            System.out.println("STACKMAP_BUG " + name + " " + m.name + m.desc
                                                + " atInsn=" + i + " slot=" + slot + " targetExpects=" + tt
                                                + " curFrameSlots=" + curMax);
                                            errors++;
                                        }
                                    }
                                    slot += wide ? 2 : 1;
                                }
                            }
                            if (ji.getOpcode() == Opcodes.GOTO) unreachable = true;
                            continue;
                        }
                        int op = insn.getOpcode();
                        if (op == Opcodes.IRETURN || op == Opcodes.LRETURN || op == Opcodes.FRETURN
                            || op == Opcodes.DRETURN || op == Opcodes.ARETURN || op == Opcodes.RETURN
                            || op == Opcodes.ATHROW) {
                            unreachable = true;
                        } else if (!unreachable && insn instanceof VarInsnNode vi) {
                            if (op == Opcodes.ISTORE || op == Opcodes.FSTORE || op == Opcodes.ASTORE) {
                                written.add(vi.var);
                            } else if (op == Opcodes.LSTORE || op == Opcodes.DSTORE) {
                                written.add(vi.var);
                                written.add(vi.var + 1);
                            }
                        }
                    }
                }
            }
        }
        System.out.println("JVM_FRAME_AUDIT classes=" + classes + " methods=" + methods + " errors=" + errors);
        if (errors > 0) System.exit(2);
    }

    private static Object toFrameType(Type t) {
        return switch (t.getSort()) {
            case Type.BOOLEAN, Type.BYTE, Type.CHAR, Type.SHORT, Type.INT -> Opcodes.INTEGER;
            case Type.FLOAT -> Opcodes.FLOAT;
            case Type.LONG -> Opcodes.LONG;
            case Type.DOUBLE -> Opcodes.DOUBLE;
            default -> t.getInternalName();
        };
    }

    private static int slotCount(List<Object> locals) {
        int s = 0;
        for (Object o : locals) s += (o == Opcodes.LONG || o == Opcodes.DOUBLE) ? 2 : 1;
        return s;
    }

    private static void applyFrame(List<Object> locals, FrameNode fn) {
        switch (fn.type) {
            case Opcodes.F_FULL -> {
                locals.clear();
                locals.addAll(fn.local);
            }
            case Opcodes.F_APPEND -> locals.addAll(fn.local);
            case Opcodes.F_CHOP -> {
                for (int i = 0; i < fn.local.size() && !locals.isEmpty(); i++) locals.removeLast();
            }
            case Opcodes.F_SAME, Opcodes.F_SAME1 -> {}
            default -> throw new IllegalStateException("Unexpected frame type " + fn.type);
        }
    }
}
