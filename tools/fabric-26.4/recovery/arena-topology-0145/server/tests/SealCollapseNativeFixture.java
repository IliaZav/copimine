package me.copimine.fabric.event;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.RiftMobs;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;

public final class SealCollapseNativeFixture implements DedicatedServerModInitializer {
    private boolean ran;
    @Override public void onInitializeServer() {
        check(Boolean.getBoolean("copimine.test.collapseNative"), "explicit test opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private void tick(MinecraftServer server) {
        if (ran || server.getTickCount() < 12) return;
        ran = true;
        try {
            check(Files.readString(Path.of("loopback-fixture.marker")).equals("isolated-seal-test\n"), "loopback marker");
            var level = server.overworld();
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.getChunk(x, z);
            Class.forName(RiftService.class.getName(), false, getClass().getClassLoader());
            Class.forName("me.copimine.fabric.event.SealSceneDirector", false, getClass().getClassLoader());
            var cfg = new ArenaConfig("minecraft:overworld", .5, 72, .5, 16, .5, 72, .5);
            var vault = new SealVault();
            var journalPath = Path.of("temporary-vault.journal").toAbsolutePath();
            var journal = new BlockJournal(journalPath);
            var corridor = new BlockPos(15, 80, 2);
            level.setBlock(corridor, Blocks.DIAMOND_BLOCK.defaultBlockState(), 18);
            vault.install(level, cfg, journal, 84);
            check(Files.isRegularFile(journalPath), "durable journal");
            var field = SealVault.class.getDeclaredField("ribs");
            field.setAccessible(true);
            var ribs = (List<?>) field.get(vault);
            check(ribs.size() == 16 && ribs.getFirst() instanceof SealVaultRibCells, "real transformed ribs");
            var first = ((SealVaultRibCells) ribs.getFirst()).copimine$cells();
            check(first.size() > 2, "first fixture rib exists");
            int before = vault.blocks();
            try {
                vault.breakTo(level, new BlockJournal(Path.of("not-the-owner.journal")), 8, true);
                throw new AssertionError("incorrect owner reached mutation");
            } catch (IllegalStateException expected) {
                check(expected.getMessage().contains("outside loaded journal"), "preflight fired");
            }
            check(before == vault.blocks() && !level.getBlockState(first.getFirst()).isAir(), "no partial invalid collapse");
            var replaced = first.getFirst();
            level.setBlock(replaced, Blocks.GOLD_BLOCK.defaultBlockState(), 18);
            var anchors = vault.breakTo(level, journal, 1, true);
            check(anchors.size() == first.size() - 1, "anchors only for successful removals");
            check(level.getBlockState(replaced).is(Blocks.GOLD_BLOCK), "preserve unexpected state");
            for (var a : anchors) {
                var cell = new BlockPos(a.x(), a.y(), a.z());
                check(journal.owns(level, cell) && first.contains(cell) && level.getBlockState(cell).isAir(), "signed anchor");
            }
            check(vault.breakTo(level, journal, 1, true).isEmpty(), "idempotent repeated beat");
            check(vault.breakTo(level, journal, 8, true).size() == 32, "bounded batch has 32 anchors");
            journal.restore(level);
            check(Files.notExists(journalPath) && level.getBlockState(corridor).is(Blocks.DIAMOND_BLOCK)
                && level.getBlockState(replaced).is(Blocks.GOLD_BLOCK), "restore kept permanent blocks");
            var frame = new SealSceneFrame(1, 2, 300, 70, 5, SealSceneFrame.ACTIVE, true, .5, 72,
                .5, 16, 84, 9, .5, 72, .5, 75.9, .5, 72, .5, true, 2);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
                level.setBlock(new BlockPos(x, 112, z), (x == 0 && z == 0 ? Blocks.SEA_LANTERN : Blocks.DEEPSLATE_TILES).defaultBlockState(), 18);
            check(SealPresentationRoof.find(level, frame) == 111.915, "mapped high roof with a sea lantern");
            var visible = SealPresentationRoof.published(frame, SealPresentationRoof.find(level, frame));
            check(visible.ceilingY() == 111.915 && frame.ceilingY() == 84 && visible.liftY() == frame.liftY()
                && visible.age() == frame.age() && visible.locked() == frame.locked(), "visual anchor only");
            var director = new SealSceneDirector();
            var layout = Class.forName("me.copimine.fabric.event.SealSceneDirector$Layout");
            var makeLayout = layout.getDeclaredConstructor(Vec3.class, double.class, Vec3.class, double.class, boolean.class);
            makeLayout.setAccessible(true);
            var fixed = new Vec3(.5, 72, .5);
            var legacyLayout = makeLayout.newInstance(fixed, 75.9, fixed, 84.0, true);
            var prepare = SealSceneDirector.class.getDeclaredMethod("prepare", ServerLevel.class, ArenaConfig.class,
                RiftMobs.Guardian.class, long.class, layout, boolean.class);
            prepare.setAccessible(true);
            prepare.invoke(director, level, cfg, new RiftMobs.Guardian(RiftMobs.GUARDIAN, level), 2L, legacyLayout, true);
            var raw = SealSceneDirector.class.getDeclaredField("plan");
            raw.setAccessible(true);
            var gameplay = (SealSceneFrame) raw.get(director);
            check(gameplay.ceilingY() == 84 && director.frame().ceilingY() == 111.915
                && director.frame().liftY() == 75.9 && director.frame().compact() && director.age() == 0,
                "active native prepare published scene but left authoritative layout unchanged");
            testReceipts(server, level, director, gameplay.sceneId());
            director.clear();
            check(director.frame() == null, "native clear does not leak cached scene");
            level.setBlock(new BlockPos(1, 103, 1), Blocks.STONE.defaultBlockState(), 18);
            check(Double.isNaN(SealPresentationRoof.find(level, frame)), "partial foreground obstruction blocks search");
            check(SealPresentationRoof.published(frame, Double.NaN) == frame, "preserve old frame if unverified");
            check(level.getBlockState(new BlockPos(0, 112, 0)).is(Blocks.SEA_LANTERN), "roof unchanged");
            System.out.println("SEAL_COLLAPSE_NATIVE_PASS journalOwnerOnly=true batchPreflight=true anchorCountBounded=true replacementAndPermanentPreserved=true visualRoof111.915=true unchangedGameplayFrame=true activeDirectorPublication=true activeDecorClearReceipts=true");
        } catch (Throwable failure) {
            System.err.println("SEAL_COLLAPSE_NATIVE_FAIL");
            failure.printStackTrace();
        } finally {
            server.halt(false);
        }
    }

    private static void testReceipts(MinecraftServer server, ServerLevel level, SealSceneDirector director,
        long sceneId) throws Exception {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "CollapseFixture");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER, List.of(SealSceneFrame.ID.id()))));
        var audience = Class.forName("me.copimine.fabric.event.SealSceneDirector$Audience");
        var makeAudience = audience.getDeclaredConstructor(ServerPlayer.class, boolean.class);
        makeAudience.setAccessible(true);
        var receiver = makeAudience.newInstance(player, true);
        var receipt = SealSceneDirector.class.getDeclaredMethod("receipt", audience, int.class);
        receipt.setAccessible(true);
        receipt.invoke(director, receiver, SealSceneFrame.ACTIVE);
        var age = SealSceneDirector.class.getDeclaredField("age");
        age.setAccessible(true);
        age.setInt(director, 272);
        receipt.invoke(director, receiver, SealSceneFrame.DECOR);
        receipt.invoke(director, receiver, SealSceneFrame.CLEAR);
        var decoded = new ArrayList<SealSceneFrame>();
        channel.runPendingTasks();
        for (Object packet; (packet = channel.readOutbound()) != null;) {
            try {
                if (packet instanceof ClientboundCustomPayloadPacket wire && wire.payload() instanceof SealSceneFrame scene)
                    decoded.add(scene);
            } finally {
                ReferenceCountUtil.release(packet);
            }
        }
        check(decoded.size() == 3, "three actual advertised Fabric receipts");
        var a = decoded.get(0);
        var d = decoded.get(1);
        var c = decoded.get(2);
        check(a.mode() == SealSceneFrame.ACTIVE && a.ceilingY() == 111.915 && a.age() == 0 && a.locked(), "active receipt");
        check(d.mode() == SealSceneFrame.DECOR && d.ceilingY() == 111.915 && d.age() == 272 && !d.locked(), "decor receipt");
        check(c.mode() == SealSceneFrame.CLEAR && c.ceilingY() == 84 && !c.locked(), "unmodified teardown");
        check(a.sceneId() == sceneId && d.sceneId() == sceneId && c.sceneId() == sceneId
            && a.generation() == d.generation() && d.generation() == c.generation(), "same scene and generation");
    }

    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
