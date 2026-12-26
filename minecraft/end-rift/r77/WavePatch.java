import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/**
 * Surgical ASM bytecode patches for CopiMine R77 waves (applied on top of CopiMine-R76.jar).
 * Usage: java -cp ... WavePatch <baseJar> <outClassesDir>
 * Asserts exact match counts and verifies every patched class with ASM BasicVerifier.
 */
public final class WavePatch implements Opcodes {
    private static final String RAM_RHYTHM = "me/copimine/fabric/RamRhythm";
    private static final String RAM_BEAT = "me/copimine/fabric/RamRhythm$Beat";
    private static final String SIEGE_ENC = "me/copimine/fabric/SiegeEncounter";
    private static final String SIEGE_IMPACT = "me/copimine/fabric/SiegeDrive$Impact";
    private static final String SIEGE_DRIVE = "me/copimine/fabric/SiegeDrive";
    private static final String RIFT_RAM = "me/copimine/fabric/RiftMobs$Ram";
    private static final String RIFT_SOUNDS = "me/copimine/fabric/RiftSounds";
    private static final String MOB_EFFECTS = "net/minecraft/world/effect/MobEffects";
    private static final String MOB_EFFECT_INST = "net/minecraft/world/effect/MobEffectInstance";
    private static final String ECHO_DUEL = "me/copimine/fabric/event/EchoDuel";
    private static final String ECHO_READ = "me/copimine/fabric/event/EchoTacticalRead";
    private static final String ECHO_LOADOUT = "me/copimine/fabric/event/EchoLoadoutNative";
    private static final String WAVE4_ENC = "me/copimine/fabric/event/WaveFourEncounter";
    private static final String SOUND_EVENTS = "net/minecraft/sounds/SoundEvents";

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: java -cp ... WavePatch <baseJar> <outClassesDir>");
        }
        Path baseJar = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        if (!Files.isRegularFile(baseJar)) {
            throw new FileNotFoundException("Base jar not found: " + baseJar);
        }

        // Index bytecode resources from baseJar + classpath jars so COMPUTE_FRAMES never initializes MC classes.
        try (var zf = new ZipFile(baseJar.toFile()); var lookup = new BytecodeLookup(zf)) {
            patchAndWrite(zf, lookup, outDir, RAM_RHYTHM + ".class", WavePatch::patchRamRhythm);
            patchAndWrite(zf, lookup, outDir, SIEGE_ENC + ".class", WavePatch::patchSiegeEncounter);
            patchAndWrite(zf, lookup, outDir, ECHO_DUEL + ".class", WavePatch::patchEchoDuel);
            patchAndWrite(zf, lookup, outDir, WAVE4_ENC + ".class", WavePatch::patchWaveFourEncounter);
        }
    }

    @FunctionalInterface
    interface Patcher {
        String apply(ClassNode cn);
    }

    private static void patchAndWrite(ZipFile zf, BytecodeLookup lookup, Path outDir, String entry, Patcher patcher)
            throws Exception {
        ZipEntry ze = zf.getEntry(entry);
        if (ze == null) throw new AssertionError("Missing entry in base jar: " + entry);
        byte[] original;
        try (InputStream in = zf.getInputStream(ze)) {
            original = in.readAllBytes();
        }
        ClassReader cr = new ClassReader(original);
        ClassNode cn = new ClassNode();
        cr.accept(cn, 0);

        String summary = patcher.apply(cn);

        ClassWriter cw = new SafeClassWriter(lookup, ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        byte[] patched = cw.toByteArray();

        int verified = verify(patched);
        Path target = outDir.resolve(entry);
        Files.createDirectories(target.getParent());
        Files.write(target, patched);
        System.out.printf("WAVE_PATCH OK %s [%s] verifiedMethods=%d bytes=%d->%d%n",
                entry, summary, verified, original.length, patched.length);
    }

    private static int verify(byte[] bytes) throws AnalyzerException {
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, 0);
        Analyzer<BasicValue> analyzer = new Analyzer<>(new BasicVerifier());
        for (MethodNode mn : cn.methods) {
            analyzer.analyze(cn.name, mn);
        }
        return cn.methods.size();
    }

    private static void assertEq(String what, int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError(what + ": expected " + expected + " but got " + actual);
        }
    }

    private static AbstractInsnNode nextReal(AbstractInsnNode n) {
        n = n.getNext();
        while (n != null && (n.getOpcode() < 0)) n = n.getNext();
        return n;
    }

    private static AbstractInsnNode prevReal(AbstractInsnNode n) {
        n = n.getPrevious();
        while (n != null && (n.getOpcode() < 0)) n = n.getPrevious();
        return n;
    }

    private static boolean isIntPush(AbstractInsnNode n, int value) {
        if (n instanceof IntInsnNode ii && (ii.getOpcode() == BIPUSH || ii.getOpcode() == SIPUSH)) {
            return ii.operand == value;
        }
        if (n instanceof InsnNode i && value >= -1 && value <= 5) {
            return i.getOpcode() == ICONST_0 + value;
        }
        return false;
    }

    private static boolean isField(AbstractInsnNode n, int opcode, String owner, String name, String desc) {
        return n instanceof FieldInsnNode fi && fi.getOpcode() == opcode
                && fi.owner.equals(owner) && fi.name.equals(name) && fi.desc.equals(desc);
    }

    private static boolean isMethod(AbstractInsnNode n, int opcode, String owner, String name, String desc) {
        return n instanceof MethodInsnNode mi && mi.getOpcode() == opcode
                && mi.owner.equals(owner) && mi.name.equals(name) && mi.desc.equals(desc);
    }

    private static String patchRamRhythm(ClassNode cn) {
        int methods = 0;
        int replaced = 0;
        Map<Integer, Integer> map = Map.of(
                800, 360,
                1200, 420,
                1600, 480,
                2000, 540,
                2400, 600
        );
        Set<Integer> seen = new HashSet<>();
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("interval") || !m.desc.equals("(I)I")) continue;
            methods++;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (n instanceof IntInsnNode ii && ii.getOpcode() == SIPUSH && map.containsKey(ii.operand)) {
                    if (!seen.add(ii.operand)) {
                        throw new AssertionError("Duplicate interval constant: " + ii.operand);
                    }
                    ii.operand = map.get(ii.operand);
                    replaced++;
                }
            }
        }
        assertEq("RamRhythm.interval methods", 1, methods);
        assertEq("RamRhythm.interval constants", 5, replaced);
        return "interval=360/420/480/540/600";
    }

    private static String patchSiegeEncounter(ClassNode cn) {
        int blind = 0, slow = 0, wallRefund = 0, motionCleared = 0, motionKeptTower = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("advance") || !m.desc.equals("(Ljava/util/List;)Z")) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                // 1) BLINDNESS 40t -> 20t
                if (isField(n, GETSTATIC, MOB_EFFECTS, "BLINDNESS", "Lnet/minecraft/core/Holder;")) {
                    AbstractInsnNode dur = nextReal(n);
                    AbstractInsnNode init = dur == null ? null : nextReal(dur);
                    if (isIntPush(dur, 40) && isMethod(init, INVOKESPECIAL, MOB_EFFECT_INST, "<init>",
                            "(Lnet/minecraft/core/Holder;I)V")) {
                        ((IntInsnNode) dur).operand = 20;
                        blind++;
                    }
                }
                // 2) SLOWNESS 100t amp 6 -> 60t amp 2 (3-arg constructor only)
                if (isField(n, GETSTATIC, MOB_EFFECTS, "SLOWNESS", "Lnet/minecraft/core/Holder;")) {
                    AbstractInsnNode dur = nextReal(n);
                    AbstractInsnNode amp = dur == null ? null : nextReal(dur);
                    AbstractInsnNode init = amp == null ? null : nextReal(amp);
                    if (isIntPush(dur, 100) && isIntPush(amp, 6) && isMethod(init, INVOKESPECIAL, MOB_EFFECT_INST, "<init>",
                            "(Lnet/minecraft/core/Holder;II)V")) {
                        ((IntInsnNode) dur).operand = 60;
                        ((IntInsnNode) amp).operand = 2;
                        slow++;
                    }
                }
                // 3) Wall impact: refund 50% of RamRhythm charge tempo so wall whiffs don't cause full lockout.
                if (isField(n, GETSTATIC, SIEGE_IMPACT, "WALL", "L" + SIEGE_IMPACT + ";")) {
                    AbstractInsnNode finish = nextReal(n);
                    AbstractInsnNode pop = finish == null ? null : nextReal(finish);
                    if (isMethod(finish, INVOKEVIRTUAL, SIEGE_DRIVE, "finish", "(L" + SIEGE_IMPACT + ";)Z")
                            && pop != null && pop.getOpcode() == POP) {
                        InsnList ins = new InsnList();
                        ins.add(new VarInsnNode(ALOAD, 0));
                        ins.add(new FieldInsnNode(GETFIELD, SIEGE_ENC, "ram", "L" + RIFT_RAM + ";"));
                        ins.add(new MethodInsnNode(INVOKESTATIC, RAM_RHYTHM, "state",
                                "(L" + RIFT_RAM + ";)L" + RAM_BEAT + ";", false));
                        ins.add(new InsnNode(DUP));
                        ins.add(new FieldInsnNode(GETFIELD, RAM_BEAT, "step", "I"));
                        ins.add(new MethodInsnNode(INVOKESTATIC, RAM_RHYTHM, "interval", "(I)I", false));
                        ins.add(new InsnNode(ICONST_2));
                        ins.add(new InsnNode(IDIV));
                        ins.add(new FieldInsnNode(PUTFIELD, RAM_BEAT, "elapsed", "I"));
                        m.instructions.insert(pop, ins);
                        wallRefund++;
                    }
                }
                // 4) Non-tower motion(4) -> motion(0) (keep motion(4) strictly on tower armor-plate break).
                if (isMethod(n, INVOKEVIRTUAL, RIFT_RAM, "motion", "(I)V")) {
                    AbstractInsnNode arg = prevReal(n);
                    if (isIntPush(arg, 4)) {
                        boolean towerBreak = false;
                        AbstractInsnNode cursor = arg;
                        for (int back = 0; back < 8 && cursor != null; back++) {
                            cursor = prevReal(cursor);
                            if (isField(cursor, GETSTATIC, RIFT_SOUNDS, "RAM_PLATE_BREAK", "Lnet/minecraft/sounds/SoundEvent;")) {
                                towerBreak = true;
                                break;
                            }
                        }
                        if (towerBreak) {
                            motionKeptTower++;
                        } else {
                            m.instructions.set(arg, new InsnNode(ICONST_0));
                            motionCleared++;
                        }
                    }
                }
            }
        }
        assertEq("SiegeEncounter BLINDNESS 40->20", 1, blind);
        assertEq("SiegeEncounter SLOWNESS 100/6->60/2", 1, slow);
        assertEq("SiegeEncounter WALL tempo refund", 2, wallRefund);
        assertEq("SiegeEncounter kept tower motion(4)", 1, motionKeptTower);
        assertEq("SiegeEncounter cleared non-tower motion(4)", 5, motionCleared);
        return "blind=20t slow=60t/amp2 wallRefund=2 motionKept=1 motionCleared=5";
    }

    private static String patchEchoDuel(ClassNode cn) {
        int guardHook = 0, stepRetry = 0, stepCommit = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("tick") || !m.desc.equals("(Lme/copimine/fabric/RiftMobs$Echo;Lnet/minecraft/server/level/ServerPlayer;)V")) {
                continue;
            }
            for (AbstractInsnNode n : m.instructions.toArray()) {
                // 1) Gate EchoTacticalRead parry telegraph strictly on EchoDuel's actual guard eligibility.
                if (isMethod(n, INVOKESTATIC, ECHO_READ, "sense",
                        "(L" + ECHO_DUEL + ";Lme/copimine/fabric/RiftMobs$Echo;Lnet/minecraft/server/level/ServerPlayer;J)V")) {
                    AbstractInsnNode pNow = prevReal(n);
                    AbstractInsnNode pPlayer = pNow == null ? null : prevReal(pNow);
                    AbstractInsnNode pEcho = pPlayer == null ? null : prevReal(pPlayer);
                    AbstractInsnNode pThis = pEcho == null ? null : prevReal(pEcho);
                    if (!(pThis instanceof VarInsnNode v0 && v0.getOpcode() == ALOAD && v0.var == 0)
                            || !(pEcho instanceof VarInsnNode v1 && v1.getOpcode() == ALOAD && v1.var == 1)
                            || !(pPlayer instanceof VarInsnNode v2 && v2.getOpcode() == ALOAD && v2.var == 2)
                            || !(pNow instanceof VarInsnNode v4 && v4.getOpcode() == LLOAD && v4.var == 4)) {
                        throw new AssertionError("Unexpected argument sequence before EchoTacticalRead.sense");
                    }
                    LabelNode noGuard = new LabelNode();
                    LabelNode callSet = new LabelNode();
                    InsnList ins = new InsnList();
                    // clear && d >= 2.4 && d <= 4.2 && now >= nextGuard && now >= guardDisabled && kit.has(7)
                    ins.add(new VarInsnNode(ILOAD, 12));
                    ins.add(new JumpInsnNode(IFEQ, noGuard));
                    ins.add(new VarInsnNode(DLOAD, 7));
                    ins.add(new LdcInsnNode(2.4d));
                    ins.add(new InsnNode(DCMPL));
                    ins.add(new JumpInsnNode(IFLT, noGuard));
                    ins.add(new VarInsnNode(DLOAD, 7));
                    ins.add(new LdcInsnNode(4.2d));
                    ins.add(new InsnNode(DCMPG));
                    ins.add(new JumpInsnNode(IFGT, noGuard));
                    ins.add(new VarInsnNode(LLOAD, 4));
                    ins.add(new VarInsnNode(ALOAD, 0));
                    ins.add(new FieldInsnNode(GETFIELD, ECHO_DUEL, "nextGuard", "J"));
                    ins.add(new InsnNode(LCMP));
                    ins.add(new JumpInsnNode(IFLT, noGuard));
                    ins.add(new VarInsnNode(LLOAD, 4));
                    ins.add(new VarInsnNode(ALOAD, 0));
                    ins.add(new FieldInsnNode(GETFIELD, ECHO_DUEL, "guardDisabled", "J"));
                    ins.add(new InsnNode(LCMP));
                    ins.add(new JumpInsnNode(IFLT, noGuard));
                    ins.add(new VarInsnNode(ALOAD, 0));
                    ins.add(new FieldInsnNode(GETFIELD, ECHO_DUEL, "kit", "L" + ECHO_LOADOUT + ";"));
                    ins.add(new IntInsnNode(BIPUSH, 7));
                    ins.add(new MethodInsnNode(INVOKEVIRTUAL, ECHO_LOADOUT, "has", "(I)Z", false));
                    ins.add(new JumpInsnNode(GOTO, callSet));
                    ins.add(noGuard);
                    ins.add(new InsnNode(ICONST_0));
                    ins.add(callSet);
                    ins.add(new MethodInsnNode(INVOKESTATIC, ECHO_READ, "setGuardEligible", "(Z)V", false));
                    m.instructions.insertBefore(pThis, ins);
                    guardHook++;
                }
                // 2) Don't consume full 39t sidestep cooldown when safeStep/begin fails (retry in 8t; commit 39t on success).
                if (isField(n, PUTFIELD, ECHO_DUEL, "nextStep", "J")) {
                    AbstractInsnNode add = prevReal(n);
                    AbstractInsnNode ldc = add == null ? null : prevReal(add);
                    if (add != null && add.getOpcode() == LADD
                            && ldc instanceof LdcInsnNode li && Long.valueOf(39L).equals(li.cst)) {
                        li.cst = 8L;
                        stepRetry++;
                        AbstractInsnNode scan = nextReal(n);
                        boolean sawSafe = false;
                        boolean sawBegin = false;
                        for (int fwd = 0; fwd < 50 && scan != null; fwd++, scan = nextReal(scan)) {
                            if (isMethod(scan, INVOKESTATIC, ECHO_DUEL, "safeStep",
                                    "(Lme/copimine/fabric/event/RiftService;Lnet/minecraft/server/level/ServerLevel;Lme/copimine/fabric/RiftMobs$Echo;Lnet/minecraft/world/phys/Vec3;I)Z")) {
                                sawSafe = true;
                            } else if (sawSafe && isMethod(scan, INVOKEVIRTUAL, ECHO_DUEL, "begin",
                                    "(Lme/copimine/fabric/event/RiftService;Lme/copimine/fabric/RiftMobs$Echo;Lnet/minecraft/server/level/ServerPlayer;IILnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;IZLjava/util/List;J)Z")) {
                                sawBegin = true;
                            } else if (sawBegin && scan.getOpcode() == RETURN) {
                                InsnList commit = new InsnList();
                                commit.add(new VarInsnNode(ALOAD, 0));
                                commit.add(new VarInsnNode(LLOAD, 4));
                                commit.add(new LdcInsnNode(39L));
                                commit.add(new InsnNode(LADD));
                                commit.add(new FieldInsnNode(PUTFIELD, ECHO_DUEL, "nextStep", "J"));
                                m.instructions.insertBefore(scan, commit);
                                stepCommit++;
                                break;
                            }
                        }
                    }
                }
            }
        }
        assertEq("EchoDuel guardEligible hook", 1, guardHook);
        assertEq("EchoDuel nextStep retry=8L", 1, stepRetry);
        assertEq("EchoDuel nextStep commit=39L", 1, stepCommit);
        return "guardEligible=1 nextStep=8L/39L";
    }

    private static String patchWaveFourEncounter(ClassNode cn) {
        int swapped = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("credit")) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (isField(n, GETSTATIC, SOUND_EVENTS, "ARMOR_STAND_BREAK", "Lnet/minecraft/sounds/SoundEvent;")) {
                    AbstractInsnNode vol = nextReal(n);
                    AbstractInsnNode pitch = vol == null ? null : nextReal(vol);
                    if (vol instanceof LdcInsnNode vl && Float.valueOf(1.1f).equals(vl.cst)
                            && pitch instanceof LdcInsnNode pl && Float.valueOf(0.78f).equals(pl.cst)) {
                        ((FieldInsnNode) n).name = "WITHER_BREAK_BLOCK";
                        vl.cst = 0.85f;
                        pl.cst = 0.72f;
                        swapped++;
                    }
                }
            }
        }
        assertEq("WaveFourEncounter obelisk break sound", 1, swapped);
        return "obeliskSound=WITHER_BREAK_BLOCK(0.85,0.72)";
    }

    private static final class SafeClassWriter extends ClassWriter {
        private final BytecodeLookup lookup;
        SafeClassWriter(BytecodeLookup lookup, int flags) {
            super(flags);
            this.lookup = lookup;
        }
        @Override
        protected String getCommonSuperClass(String type1, String type2) {
            if (type1.equals(type2)) return type1;
            if ("java/lang/Object".equals(type1) || "java/lang/Object".equals(type2)) return "java/lang/Object";
            try {
                if (lookup.isAssignableFrom(type1, type2)) return type1;
                if (lookup.isAssignableFrom(type2, type1)) return type2;
                if (lookup.isInterface(type1) || lookup.isInterface(type2)) return "java/lang/Object";
                String cur = type1;
                do {
                    cur = lookup.superName(cur);
                    if (cur == null) return "java/lang/Object";
                } while (!lookup.isAssignableFrom(cur, type2));
                return cur;
            } catch (IOException e) {
                return "java/lang/Object";
            }
        }
    }

    private static final class BytecodeLookup implements Closeable {
        private final ZipFile baseJar;
        private final List<ZipFile> extraJars = new ArrayList<>();
        private final Map<String, ClassInfo> cache = new HashMap<>();

        record ClassInfo(boolean isInterface, String superName, String[] interfaces) {}

        BytecodeLookup(ZipFile baseJar) {
            this.baseJar = baseJar;
            String cp = System.getProperty("java.class.path", "");
            for (String item : cp.split(File.pathSeparator)) {
                if (item.isEmpty()) continue;
                Path p = Path.of(item);
                if (Files.isRegularFile(p) && item.endsWith(".jar")) {
                    try {
                        extraJars.add(new ZipFile(p.toFile()));
                    } catch (IOException ignored) {}
                }
            }
        }

        private byte[] readBytes(String internalName) throws IOException {
            String path = internalName + ".class";
            ZipEntry e = baseJar.getEntry(path);
            if (e != null) try (InputStream in = baseJar.getInputStream(e)) { return in.readAllBytes(); }
            for (ZipFile zf : extraJars) {
                e = zf.getEntry(path);
                if (e != null) try (InputStream in = zf.getInputStream(e)) { return in.readAllBytes(); }
            }
            try (InputStream in = ClassLoader.getSystemResourceAsStream(path)) {
                if (in != null) return in.readAllBytes();
            }
            return null;
        }

        private ClassInfo info(String name) throws IOException {
            ClassInfo cached = cache.get(name);
            if (cached != null) return cached;
            byte[] data = readBytes(name);
            ClassInfo ci;
            if (data == null) {
                ci = new ClassInfo(false, "java/lang/Object".equals(name) ? null : "java/lang/Object", new String[0]);
            } else {
                ClassReader cr = new ClassReader(data);
                ci = new ClassInfo((cr.getAccess() & ACC_INTERFACE) != 0, cr.getSuperName(), cr.getInterfaces());
            }
            cache.put(name, ci);
            return ci;
        }

        boolean isInterface(String name) throws IOException { return info(name).isInterface; }
        String superName(String name) throws IOException { return info(name).superName; }

        boolean isAssignableFrom(String target, String candidate) throws IOException {
            if (target.equals(candidate) || "java/lang/Object".equals(target)) return true;
            Deque<String> queue = new ArrayDeque<>();
            Set<String> seen = new HashSet<>();
            queue.add(candidate);
            while (!queue.isEmpty()) {
                String cur = queue.removeFirst();
                if (!seen.add(cur)) continue;
                ClassInfo ci = info(cur);
                if (ci.superName != null) {
                    if (target.equals(ci.superName)) return true;
                    queue.add(ci.superName);
                }
                for (String itf : ci.interfaces) {
                    if (target.equals(itf)) return true;
                    queue.add(itf);
                }
            }
            return false;
        }

        @Override
        public void close() throws IOException {
            for (ZipFile zf : extraJars) zf.close();
        }
    }
}
