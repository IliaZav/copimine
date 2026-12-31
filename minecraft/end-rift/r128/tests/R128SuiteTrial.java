package me.copimine.trial;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import me.copimine.fabric.economy.EconomyModule;
import me.copimine.fabric.moderation.GriefBlueprintWire;
import me.copimine.fabric.moderation.GriefRollbackEngine;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Dedicated Fabric 26.4 Trial for CopiMine R128:
 *  1) 3D Zone Grief Auto-Spike Detector + Litematica Ghost Diff + 2-Pass Zone Rollback + NBT Restore + Manual Time Override
 *  2) Live-World Zero-Load Bridge (`/internal/admin/live-world?includeItems=0|1`) & Custom Item Catalog (`/internal/admin/items/catalog`)
 *  3) CM & AR Item Resolution & Service/Mod classes sanity
 */
public final class R128SuiteTrial implements DedicatedServerModInitializer {
    private boolean ran;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (ran || server.getTickCount() < 45) return;
            ran = true;
            try {
                runServerThreadChecks(server);
            } catch (Throwable t) {
                System.err.println("R128_TRIAL_FAIL " + t);
                t.printStackTrace(System.err);
                server.halt(false);
                return;
            }
            // Run real HTTP bridge requests from an external worker thread so mc.execute() runs on Server thread!
            Thread t = new Thread(() -> {
                try {
                    runBridgeChecks();
                    System.out.println("R128_TRIAL_ALL_PASS");
                } catch (Throwable ex) {
                    System.err.println("R128_TRIAL_FAIL " + ex);
                    ex.printStackTrace(System.err);
                } finally {
                    server.execute(() -> server.halt(false));
                }
            }, "r128-bridge-probe");
            t.setDaemon(true);
            t.start();
        });
    }

    private static void runServerThreadChecks(MinecraftServer server) throws Exception {
        ServerLevel level = server.overworld();
        BlockPos origin = new BlockPos(180, 96, 180);
        BlockPos wallPos = origin;
        BlockPos intactWallPos = origin.east(2);
        BlockPos torchPos = origin.south();
        BlockPos chestPos = origin.east();
        BlockPos lavaPos = origin.west();

        // Prepare clean area
        for (int dx = -3; dx <= 4; dx++) {
            for (int dy = -1; dy <= 4; dy++) {
                for (int dz = -3; dz <= 4; dz++) {
                    level.setBlock(origin.offset(dx, dy, dz),
                        dy == -1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_ALL);
                }
            }
        }

        long now = System.currentTimeMillis();
        long buildTime = now - 7_200_000L; // 2 hours ago (legit builder!)
        long griefTime = now - 300_000L;   // 5 minutes ago (grief burst!)

        BlockState oak = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState wallTorch = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.SOUTH);
        BlockState chestState = Blocks.CHEST.defaultBlockState();
        BlockState lavaState = Blocks.LAVA.defaultBlockState();

        // 1) Legitimate build 2 hours ago
        GriefRollbackEngine.recordDirectAtTime(level, wallPos, buildTime, "11111111-1111-1111-1111-111111111111", "BuilderOne",
            "PLACE", Blocks.AIR.defaultBlockState(), oak, "oak_planks", "");
        GriefRollbackEngine.recordDirectAtTime(level, intactWallPos, buildTime + 500, "11111111-1111-1111-1111-111111111111", "BuilderOne",
            "PLACE", Blocks.AIR.defaultBlockState(), oak, "oak_planks", "");
        GriefRollbackEngine.recordDirectAtTime(level, torchPos, buildTime + 1000, "11111111-1111-1111-1111-111111111111", "BuilderOne",
            "PLACE", Blocks.AIR.defaultBlockState(), wallTorch, "torch", "");
        GriefRollbackEngine.recordDirectAtTime(level, chestPos, buildTime + 1500, "11111111-1111-1111-1111-111111111111", "BuilderOne",
            "PLACE", Blocks.AIR.defaultBlockState(), chestState, "chest", "");

        // Capture real chest SNBT with 16 diamonds + 32 iron ingots
        level.setBlock(chestPos, chestState, Block.UPDATE_ALL);
        ChestBlockEntity cbe = (ChestBlockEntity) level.getBlockEntity(chestPos);
        if (cbe == null) throw new AssertionError("ChestBlockEntity missing");
        cbe.setItem(0, new ItemStack(Items.DIAMOND, 16));
        cbe.setItem(1, new ItemStack(Items.IRON_INGOT, 32));
        CompoundTag savedTag = cbe.saveWithoutMetadata(level.registryAccess());
        String chestSnbt = savedTag.toString();

        // Now simulate the grief burst 5 minutes ago! (wallPos, torchPos, chestPos destroyed; lava poured at lavaPos; intactWallPos left untouched!)
        level.setBlock(intactWallPos, oak, Block.UPDATE_ALL);
        level.setBlock(wallPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(torchPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(chestPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(lavaPos, lavaState, Block.UPDATE_ALL);

        GriefRollbackEngine.recordDirectAtTime(level, wallPos, griefTime, "22222222-2222-2222-2222-222222222222", "GrieferX",
            "EXPLOSION", oak, Blocks.AIR.defaultBlockState(), "tnt", "");
        GriefRollbackEngine.recordDirectAtTime(level, torchPos, griefTime + 200, "22222222-2222-2222-2222-222222222222", "GrieferX",
            "EXPLOSION", wallTorch, Blocks.AIR.defaultBlockState(), "tnt", "");
        GriefRollbackEngine.recordDirectAtTime(level, chestPos, griefTime + 400, "22222222-2222-2222-2222-222222222222", "GrieferX",
            "BREAK", chestState, Blocks.AIR.defaultBlockState(), "netherite_axe", chestSnbt);
        GriefRollbackEngine.recordDirectAtTime(level, lavaPos, griefTime + 800, "22222222-2222-2222-2222-222222222222", "GrieferX",
            "LAVA_POUR", Blocks.AIR.defaultBlockState(), lavaState, "lava_bucket", "");

        // Analyze 3D Zone in AUTO mode (-1L): MUST auto-detect the 5-minute grief burst, NOT the 2-hour build!
        BlockPos p1 = origin.offset(-2, -1, -2);
        BlockPos p2 = origin.offset(3, 3, 3);
        var autoAnalysis = GriefRollbackEngine.analyzeZone(level, p1, p2, "", GriefRollbackEngine.Mode.ALL, -1L, origin);
        if (Math.abs(autoAnalysis.autoSpikeTimeMs() - (griefTime - 1000L)) > 2000L) {
            throw new AssertionError("Auto-spike missed grief burst! got=" + autoAnalysis.autoSpikeTimeMs() + " expected~" + (griefTime - 1000L));
        }
        if (autoAnalysis.checkpoints().size() < 2) {
            throw new AssertionError("Expected >=2 selectable timeline checkpoints (build + grief), got " + autoAnalysis.checkpoints().size());
        }
        boolean sawRestore = false, sawRemove = false, sawContainer = false;
        for (var g : autoAnalysis.ghosts()) {
            if (g.kind() == GriefBlueprintWire.KIND_RESTORE) sawRestore = true;
            if (g.kind() == GriefBlueprintWire.KIND_REMOVE) sawRemove = true;
            if (g.kind() == GriefBlueprintWire.KIND_CONTAINER) sawContainer = true;
        }
        if (!sawRestore || !sawRemove || !sawContainer) {
            throw new AssertionError("Missing ghost kinds: restore=" + sawRestore + " remove=" + sawRemove + " container=" + sawContainer);
        }
        System.out.println("R128_AUTO_SPIKE_OK checkpoints=" + autoAnalysis.checkpoints().size()
            + " ghosts=" + autoAnalysis.ghosts().size() + " summary=" + autoAnalysis.autoSpikeSummary());

        // Execute 2-pass zone rollback to auto-detected timestamp
        var rb = GriefRollbackEngine.rollbackZoneToTime(server, null, "R128Trial", level, p1, p2, "", GriefRollbackEngine.Mode.ALL, -1L);
        if (!rb.ok() || rb.restoredBlocks() < 3 || rb.clearedBlocks() < 1 || rb.restoredContainers() < 1) {
            throw new AssertionError("Zone rollback incomplete: " + rb);
        }
        if (!level.getBlockState(wallPos).is(Blocks.OAK_PLANKS)) throw new AssertionError("wallPos not restored");
        if (!level.getBlockState(intactWallPos).is(Blocks.OAK_PLANKS)) throw new AssertionError("intact builder wall was wrongly erased!");
        if (!level.getBlockState(torchPos).is(Blocks.WALL_TORCH)) throw new AssertionError("torchPos not restored");
        if (!level.getBlockState(lavaPos).isAir()) throw new AssertionError("lavaPos not cleared");
        ChestBlockEntity restoredChest = (ChestBlockEntity) level.getBlockEntity(chestPos);
        if (restoredChest == null || restoredChest.getItem(0).getCount() != 16 || restoredChest.getItem(1).getCount() != 32) {
            throw new AssertionError("Chest NBT contents not restored!");
        }
        System.out.println("R128_ZONE_ROLLBACK_NBT_OK " + rb.summary());

        // Test manual time selection: rolling back to BEFORE buildTime should see the builder's walls!
        var manualAnalysis = GriefRollbackEngine.analyzeZone(level, p1, p2, "", GriefRollbackEngine.Mode.ALL, buildTime - 1000L, origin);
        if (manualAnalysis.removeCount() < 2) {
            throw new AssertionError("Manual earlier timestamp failed to detect original build blocks: removeCount=" + manualAnalysis.removeCount());
        }
        System.out.println("R128_MANUAL_TIME_OK earlierRemoveCount=" + manualAnalysis.removeCount());

        // 3) Verify client classes & pixel-art assets exist cleanly inside JAR
        Class.forName("me.copimine.fabric.moderation.GriefBlueprintWire");
        Class.forName("me.copimine.fabric.ServiceCatalogFrame");
        Class.forName("me.copimine.fabric.PlayerMenu");
        Class.forName("me.copimine.fabric.economy.EconomyModule");
        System.out.println("R128_CLASSES_LOADED_OK");
    }

    private static void runBridgeChecks() throws Exception {
        // 2) Verify Live-World & Custom Item Catalog HTTP Bridge endpoints from off-server thread!
        String port = System.getenv("COPIMINE_AC_APPEAL_PORT");
        String token = System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
        if (port == null || port.isBlank()) port = "25849";
        HttpClient http = HttpClient.newHttpClient();
        for (String path : List.of("/internal/admin/live-world?includeItems=0", "/internal/admin/live-world?includeItems=1", "/internal/admin/items/catalog")) {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header("Authorization", "Bearer " + token)
                .GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) throw new AssertionError("Bridge " + path + " returned " + resp.statusCode() + ": " + resp.body());
            JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
            if (!obj.get("ok").getAsBoolean()) throw new AssertionError("Bridge " + path + " ok=false");
            if (path.contains("items/catalog") && obj.getAsJsonArray("items").size() < 25) {
                throw new AssertionError("Custom item catalog too small: " + obj.getAsJsonArray("items").size());
            }
            if (path.contains("live-world") && !"R128".equals(obj.get("release").getAsString())) {
                throw new AssertionError("Expected release=R128 on live-world");
            }
        }
        System.out.println("R128_BRIDGE_LIVE_WORLD_AND_CATALOG_OK");
    }
}
