package me.copimine.fabric.moderation;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * R128 3D Litematica-style Grief Blueprint networking channel.
 * Carries zone selection, auto-detected grief burst timeline checkpoints,
 * and ghost block diff snapshots to authorized admins.
 */
public final class GriefBlueprintWire implements ModInitializer {
    public static final int MAX_GHOSTS = 4000;
    public static final int MAX_CHECKPOINTS = 24;
    public static final int MAX_ACTORS = 24;

    public static final byte KIND_RESTORE = 0;   // Broken block -> will be restored (green/cyan)
    public static final byte KIND_REMOVE = 1;    // Placed/hazard block -> will be removed (red)
    public static final byte KIND_CONTAINER = 2; // Broken container with saved NBT loot (gold)
    public static final byte KIND_CHANGED = 3;   // Modified block -> reverts to original (amber)

    public record GhostBlock(
        BlockPos pos,
        byte kind,
        String ghostState,
        String actorName,
        String tool,
        long timeMs,
        boolean hasNbt
    ) {
        static GhostBlock read(RegistryFriendlyByteBuf b) {
            return new GhostBlock(
                b.readBlockPos(),
                b.readByte(),
                b.readUtf(220),
                b.readUtf(32),
                b.readUtf(48),
                b.readVarLong(),
                b.readBoolean()
            );
        }
        void write(RegistryFriendlyByteBuf b) {
            b.writeBlockPos(pos);
            b.writeByte(kind);
            b.writeUtf(clamp(ghostState, 220), 220);
            b.writeUtf(clamp(actorName, 32), 32);
            b.writeUtf(clamp(tool, 48), 48);
            b.writeVarLong(Math.max(0L, timeMs));
            b.writeBoolean(hasNbt);
        }
    }

    public record Checkpoint(
        long timeMs,
        String label,
        String actors,
        int blockCount,
        boolean autoSpike
    ) {
        static Checkpoint read(RegistryFriendlyByteBuf b) {
            return new Checkpoint(
                b.readVarLong(),
                b.readUtf(96),
                b.readUtf(96),
                b.readVarInt(),
                b.readBoolean()
            );
        }
        void write(RegistryFriendlyByteBuf b) {
            b.writeVarLong(Math.max(0L, timeMs));
            b.writeUtf(clamp(label, 96), 96);
            b.writeUtf(clamp(actors, 96), 96);
            b.writeVarInt(Math.max(0, blockCount));
            b.writeBoolean(autoSpike);
        }
    }

    public record BlueprintFrame(
        boolean visible,
        boolean openUi,
        String dimension,
        boolean hasPos1,
        BlockPos pos1,
        boolean hasPos2,
        BlockPos pos2,
        long targetTimeMs,
        long autoSpikeTimeMs,
        String autoSpikeSummary,
        String actorFilter,
        String mode,
        boolean canUndo,
        int totalAffected,
        int restoreCount,
        int removeCount,
        int containerCount,
        List<Checkpoint> checkpoints,
        List<String> actors,
        List<GhostBlock> ghosts
    ) implements CustomPacketPayload {
        public static final Type<BlueprintFrame> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "grief_blueprint_v1"));

        public BlueprintFrame {
            dimension = dimension == null ? "" : dimension;
            pos1 = pos1 == null ? BlockPos.ZERO : pos1.immutable();
            pos2 = pos2 == null ? BlockPos.ZERO : pos2.immutable();
            autoSpikeSummary = autoSpikeSummary == null ? "" : autoSpikeSummary;
            actorFilter = actorFilter == null ? "" : actorFilter;
            mode = mode == null ? "ALL" : mode;
            checkpoints = checkpoints == null ? List.of() : List.copyOf(checkpoints.subList(0, Math.min(checkpoints.size(), MAX_CHECKPOINTS)));
            actors = actors == null ? List.of() : List.copyOf(actors.subList(0, Math.min(actors.size(), MAX_ACTORS)));
            ghosts = ghosts == null ? List.of() : List.copyOf(ghosts.subList(0, Math.min(ghosts.size(), MAX_GHOSTS)));
        }

        public static BlueprintFrame clear() {
            return new BlueprintFrame(
                false, false, "", false, BlockPos.ZERO, false, BlockPos.ZERO,
                0L, 0L, "", "", "ALL", false, 0, 0, 0, 0,
                List.of(), List.of(), List.of()
            );
        }

        static BlueprintFrame read(RegistryFriendlyByteBuf b) {
            boolean visible = b.readBoolean();
            boolean openUi = b.readBoolean();
            String dim = b.readUtf(64);
            boolean hasP1 = b.readBoolean();
            BlockPos p1 = hasP1 ? b.readBlockPos() : BlockPos.ZERO;
            boolean hasP2 = b.readBoolean();
            BlockPos p2 = hasP2 ? b.readBlockPos() : BlockPos.ZERO;
            long targetTime = b.readVarLong();
            long spikeTime = b.readVarLong();
            String spikeSummary = b.readUtf(160);
            String actorFilter = b.readUtf(32);
            String mode = b.readUtf(24);
            boolean canUndo = b.readBoolean();
            int total = b.readVarInt();
            int rest = b.readVarInt();
            int rem = b.readVarInt();
            int cont = b.readVarInt();

            int cpCount = Math.clamp(b.readVarInt(), 0, MAX_CHECKPOINTS);
            List<Checkpoint> cps = new ArrayList<>(cpCount);
            for (int i = 0; i < cpCount; i++) cps.add(Checkpoint.read(b));

            int acCount = Math.clamp(b.readVarInt(), 0, MAX_ACTORS);
            List<String> acts = new ArrayList<>(acCount);
            for (int i = 0; i < acCount; i++) acts.add(b.readUtf(32));

            int gCount = Math.clamp(b.readVarInt(), 0, MAX_GHOSTS);
            List<GhostBlock> gs = new ArrayList<>(gCount);
            for (int i = 0; i < gCount; i++) gs.add(GhostBlock.read(b));

            return new BlueprintFrame(
                visible, openUi, dim, hasP1, p1, hasP2, p2,
                targetTime, spikeTime, spikeSummary, actorFilter, mode, canUndo,
                total, rest, rem, cont, cps, acts, gs
            );
        }

        void write(RegistryFriendlyByteBuf b) {
            b.writeBoolean(visible);
            b.writeBoolean(openUi);
            b.writeUtf(clamp(dimension, 64), 64);
            b.writeBoolean(hasPos1);
            if (hasPos1) b.writeBlockPos(pos1);
            b.writeBoolean(hasPos2);
            if (hasPos2) b.writeBlockPos(pos2);
            b.writeVarLong(Math.max(0L, targetTimeMs));
            b.writeVarLong(Math.max(0L, autoSpikeTimeMs));
            b.writeUtf(clamp(autoSpikeSummary, 160), 160);
            b.writeUtf(clamp(actorFilter, 32), 32);
            b.writeUtf(clamp(mode, 24), 24);
            b.writeBoolean(canUndo);
            b.writeVarInt(Math.max(0, totalAffected));
            b.writeVarInt(Math.max(0, restoreCount));
            b.writeVarInt(Math.max(0, removeCount));
            b.writeVarInt(Math.max(0, containerCount));

            b.writeVarInt(checkpoints.size());
            for (Checkpoint cp : checkpoints) cp.write(b);
            b.writeVarInt(actors.size());
            for (String a : actors) b.writeUtf(clamp(a, 32), 32);
            b.writeVarInt(ghosts.size());
            for (GhostBlock g : ghosts) g.write(b);
        }

        @Override
        public Type<BlueprintFrame> type() { return ID; }
    }

    public record ZoneAction(String action, long timeMs, String value) implements CustomPacketPayload {
        public static final Type<ZoneAction> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "grief_zone_action_v1"));

        public ZoneAction {
            action = action == null ? "" : action;
            value = value == null ? "" : value;
        }

        static ZoneAction read(RegistryFriendlyByteBuf b) {
            return new ZoneAction(b.readUtf(32), b.readVarLong(), b.readUtf(96));
        }

        void write(RegistryFriendlyByteBuf b) {
            b.writeUtf(clamp(action, 32), 32);
            b.writeVarLong(Math.max(0L, timeMs));
            b.writeUtf(clamp(value, 96), 96);
        }

        @Override
        public Type<ZoneAction> type() { return ID; }
    }

    private static String clamp(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(
            BlueprintFrame.ID,
            CustomPacketPayload.codec(BlueprintFrame::write, BlueprintFrame::read)
        );
        PayloadTypeRegistry.serverboundPlay().register(
            ZoneAction.ID,
            CustomPacketPayload.codec(ZoneAction::write, ZoneAction::read)
        );
        ServerPlayNetworking.registerGlobalReceiver(ZoneAction.ID, (payload, ctx) -> {
            ctx.server().execute(() -> GriefRollbackEngine.handleZoneAction(ctx.player(), payload));
        });
    }
}
