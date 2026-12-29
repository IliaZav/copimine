package me.copimine.fabric.anticheat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import me.copimine.client.anticheat.ClientGuiScaleDefault;
import me.copimine.fabric.anticheat.BlacklistRules.Finding;
import me.copimine.fabric.anticheat.BlacklistRules.Severity;

public final class AntiCheatCheck {
    private static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static byte[] zip(String... pairs) throws Exception {
        var baos = new ByteArrayOutputStream();
        try (var zos = new ZipOutputStream(baos)) {
            for (int i = 0; i < pairs.length; i += 2) {
                zos.putNextEntry(new ZipEntry(pairs[i]));
                zos.write(pairs[i + 1].getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }

    private static void writeZip(Path p, Object... pairs) throws Exception {
        try (var zos = new ZipOutputStream(Files.newOutputStream(p))) {
            for (int i = 0; i < pairs.length; i += 2) {
                zos.putNextEntry(new ZipEntry((String) pairs[i]));
                Object v = pairs[i + 1];
                byte[] b = v instanceof byte[] raw ? raw : ((String) v).getBytes(StandardCharsets.UTF_8);
                zos.write(b);
                zos.closeEntry();
            }
        }
    }

    private static byte[] png(int argb) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) img.setRGB(x, y, argb);
        var baos = new ByteArrayOutputStream();
        ImageIO.write(img, "PNG", baos);
        return baos.toByteArray();
    }

    private static boolean hasSeverity(List<Finding> list, Severity sev) {
        return list.stream().anyMatch(f -> f.severity() == sev);
    }

    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("cm-ac-check-");
        try {
            // 1. Legit mod names must NOT false-positive
            for (String legit : List.of(
                    "sodium-fabric-0.6.jar", "iris-fabric-1.8.jar", "lithium-fabric-0.14.jar",
                    "krypton-0.2.8.jar", "appleskin-fabric-3.0.jar", "xaeros-minimap.jar",
                    "litematica-fabric-0.21.jar", "modmenu-13.0.jar", "voicechat-fabric-2.6.28.jar",
                    "CopiMine-0.15.2-rift-R105-26.4.jar")) {
                ok(BlacklistRules.matchText(legit, "MOD_FILENAME", legit) == null, "false positive: " + legit);
            }

            // 2. Renamed severe cheat JAR caught via fabric.mod.json entrypoints
            Path j1 = tmp.resolve("fps-boost-1.jar");
            writeZip(j1, "fabric.mod.json",
                "{\"id\":\"fpsboost\",\"name\":\"FPS Boost\",\"entrypoints\":{\"client\":[\"net.wurstclient.WurstInitializer\"]}}");
            ok(hasSeverity(BlacklistRules.inspectJar(j1), Severity.SEVERE_CHEAT), "missed entrypoint wurst");

            // 3. Renamed severe cheat JAR caught via mixin JSON package even with spoofed allowlisted id
            Path j2 = tmp.resolve("fps-boost-2.jar");
            writeZip(j2,
                "fabric.mod.json", "{\"id\":\"sodium\",\"name\":\"Sodium\",\"mixins\":[\"fps.mixins.json\"]}",
                "fps.mixins.json", "{\"package\":\"ru.nursultan.mixin\",\"client\":[\"MixinClient\"]}");
            ok(hasSeverity(BlacklistRules.inspectJar(j2), Severity.SEVERE_CHEAT), "missed mixin package nursultan");

            // 4. Renamed severe cheat JAR caught via class package with spoofed sodium id
            Path j3 = tmp.resolve("sodium-fake.jar");
            writeZip(j3,
                "fabric.mod.json", "{\"id\":\"sodium\",\"name\":\"Sodium\"}",
                "meteordevelopment/meteorclient/MeteorClient.class", new byte[]{(byte)0xCA, (byte)0xFE, (byte)0xBA, (byte)0xBE});
            ok(hasSeverity(BlacklistRules.inspectJar(j3), Severity.SEVERE_CHEAT), "missed class pkg meteor");

            // 5. Standalone module class filename
            Path j4 = tmp.resolve("helper.jar");
            writeZip(j4,
                "fabric.mod.json", "{\"id\":\"helper\",\"name\":\"Helper\"}",
                "x/y/z/KillAura.class", new byte[]{(byte)0xCA, (byte)0xFE, (byte)0xBA, (byte)0xBE});
            ok(hasSeverity(BlacklistRules.inspectJar(j4), Severity.SEVERE_CHEAT), "missed KillAura.class");

            // 6. Nested JiJ JAR
            Path j5 = tmp.resolve("bundle.jar");
            byte[] inner = zip("net/xolt/freecam/Freecam.class", "CAFE");
            writeZip(j5,
                "fabric.mod.json", "{\"id\":\"bundle\",\"name\":\"Bundle\"}",
                "META-INF/jars/hidden.jar", inner);
            ok(hasSeverity(BlacklistRules.inspectJar(j5), Severity.BLOCKED_MOD), "missed nested freecam");

            // 7. Wiped fabric.mod.json + bytecode marker scan
            Path j6 = tmp.resolve("unknown.jar");
            writeZip(j6, "a/b/Entry.class", "CAFE....ThunderHack....");
            ok(hasSeverity(BlacklistRules.inspectJar(j6), Severity.SEVERE_CHEAT), "missed bytecode ThunderHack");

            // 8. Clean legit JAR
            Path jClean = tmp.resolve("appleskin-clean.jar");
            writeZip(jClean,
                "fabric.mod.json", "{\"id\":\"appleskin\",\"name\":\"AppleSkin\",\"description\":\"Shows food saturation\"}",
                "squeek/appleskin/AppleSkin.class", new byte[]{(byte)0xCA, (byte)0xFE, (byte)0xBA, (byte)0xBE});
            ok(BlacklistRules.inspectJar(jClean).isEmpty(), "false positive on clean appleskin JAR");

            // 9. Renamed X-Ray resourcepacks (meta, empty model, transparent stone PNG) vs clean pack
            Path rp1 = tmp.resolve("cute-1.zip");
            writeZip(rp1, "pack.mcmeta", "{\"pack\":{\"pack_format\":34,\"description\":\"Best X-Ray pack\"}}");
            ok(hasSeverity(BlacklistRules.inspectResourcePack(rp1), Severity.BLOCKED_MOD), "missed rp meta xray");

            Path rp2 = tmp.resolve("cute-2.zip");
            writeZip(rp2,
                "pack.mcmeta", "{\"pack\":{\"pack_format\":34,\"description\":\"Normal\"}}",
                "assets/minecraft/models/block/stone.json", "{\"elements\":[]}");
            ok(hasSeverity(BlacklistRules.inspectResourcePack(rp2), Severity.BLOCKED_MOD), "missed rp empty stone model");

            Path rp3 = tmp.resolve("cute-3.zip");
            writeZip(rp3,
                "pack.mcmeta", "{\"pack\":{\"pack_format\":34,\"description\":\"Normal\"}}",
                "assets/minecraft/textures/block/stone.png", png(0x00000000));
            ok(hasSeverity(BlacklistRules.inspectResourcePack(rp3), Severity.BLOCKED_MOD), "missed rp transparent stone png");

            Path rpClean = tmp.resolve("clean.zip");
            writeZip(rpClean,
                "pack.mcmeta", "{\"pack\":{\"pack_format\":34,\"description\":\"Faithful UI\"}}",
                "assets/minecraft/models/block/stone.json", "{\"parent\":\"minecraft:block/cube_all\"}",
                "assets/minecraft/textures/block/stone.png", png(0xFF7A7A7A));
            ok(BlacklistRules.inspectResourcePack(rpClean).isEmpty(), "false positive on clean RP");

            // 10. JVM args check
            ok(hasSeverity(BlacklistRules.inspectJvmArgs(List.of("-Xmx6G", "-javaagent:cheat.jar")), Severity.SEVERE_CHEAT),
                "missed -javaagent");
            ok(BlacklistRules.inspectJvmArgs(List.of("-Xmx6G", "-XX:+UseG1GC")).isEmpty(),
                "false positive on normal JVM args");

            // 11. HMAC sign/verify
            UUID uid = UUID.randomUUID();
            List<String> fList = List.of("SEVERE|CLASS_PKG|a.jar|net/wurstclient");
            String sig = AntiCheatWire.sign(new byte[32], 42L, uid, 5, "2.0.14", "abcdef0123456789", fList, List.of());
            ok(AntiCheatWire.verify(new byte[32], 42L, uid, 5, "2.0.14", "abcdef0123456789", fList, List.of(), sig), "valid HMAC failed");
            ok(!AntiCheatWire.verify(new byte[32], 43L, uid, 5, "2.0.14", "abcdef0123456789", fList, List.of(), sig), "tampered nonce passed");
            ok(!AntiCheatWire.verify(new byte[32], 42L, uid, 5, "2.0.14", "abcdef0123456789", List.of(), List.of(), sig), "tampered findings passed");

            // 12. ClientGuiScaleDefault: first launch 0 -> 2, subsequent user change (0 or 3) preserved forever
            Path gdir = tmp.resolve("mc-profile");
            AtomicInteger scale = new AtomicInteger(0);
            AtomicInteger saves = new AtomicInteger(0);
            ok(ClientGuiScaleDefault.applyIfNeeded(gdir, scale::get, scale::set, saves::incrementAndGet), "first run should set 2");
            ok(scale.get() == 2 && saves.get() == 1, "expected scale=2 saves=1");
            scale.set(0); // user manually changed back to Auto
            ok(!ClientGuiScaleDefault.applyIfNeeded(gdir, scale::get, scale::set, saves::incrementAndGet), "second run must respect user");
            ok(scale.get() == 0 && saves.get() == 1, "user choice overwritten");

            Path gdir3 = tmp.resolve("mc-profile-3");
            AtomicInteger scale3 = new AtomicInteger(3);
            AtomicInteger saves3 = new AtomicInteger(0);
            ok(!ClientGuiScaleDefault.applyIfNeeded(gdir3, scale3::get, scale3::set, saves3::incrementAndGet), "pre-existing 3 must stay");
            ok(scale3.get() == 3 && saves3.get() == 0, "existing 3 overwritten");

            System.out.println("ANTICHEAT_CHECK PASS all=12 clientLaunched=false");
        } finally {
            try (var walk = Files.walk(tmp)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                });
            }
        }
    }
}
