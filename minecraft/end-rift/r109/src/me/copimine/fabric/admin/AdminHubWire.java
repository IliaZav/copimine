package me.copimine.fabric.admin;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Network protocol for the unified CopiMine R109 In-Game Admin Hub (8 tabs, live telemetry,
 * deep player management, world/border/gamerules, event/boss/music, brewing, AC/appeals, plugins).
 */
public final class AdminHubWire {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private AdminHubWire() {}

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) return;
        PayloadTypeRegistry.clientboundPlay().register(SyncFrame.ID, SyncFrame.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FeedbackFrame.ID, FeedbackFrame.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ConfirmDimension.ID, ConfirmDimension.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ActionRequest.ID, ActionRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RefreshRequest.ID, RefreshRequest.CODEC);
    }

    public record PlayerRow(
        String name,
        String uuid,
        float hp,
        float maxHp,
        int food,
        int ping,
        String mode,
        String dim,
        int x,
        int y,
        int z,
        boolean frozen,
        boolean muted,
        boolean vanished,
        boolean op,
        boolean supreme,
        int acVl,
        boolean authOk
    ) {
        static void write(RegistryFriendlyByteBuf b, PlayerRow r) {
            b.writeUtf(r.name, 32);
            b.writeUtf(r.uuid, 40);
            b.writeFloat(r.hp);
            b.writeFloat(r.maxHp);
            b.writeVarInt(r.food);
            b.writeVarInt(r.ping);
            b.writeUtf(r.mode, 16);
            b.writeUtf(r.dim, 32);
            b.writeVarInt(r.x);
            b.writeVarInt(r.y);
            b.writeVarInt(r.z);
            int flags = (r.frozen ? 1 : 0) | (r.muted ? 2 : 0) | (r.vanished ? 4 : 0)
                | (r.op ? 8 : 0) | (r.supreme ? 16 : 0) | (r.authOk ? 32 : 0);
            b.writeByte(flags);
            b.writeVarInt(r.acVl);
        }

        static PlayerRow read(RegistryFriendlyByteBuf b) {
            String name = b.readUtf(32);
            String uuid = b.readUtf(40);
            float hp = b.readFloat();
            float maxHp = b.readFloat();
            int food = b.readVarInt();
            int ping = b.readVarInt();
            String mode = b.readUtf(16);
            String dim = b.readUtf(32);
            int x = b.readVarInt();
            int y = b.readVarInt();
            int z = b.readVarInt();
            int flags = b.readUnsignedByte();
            int vl = b.readVarInt();
            return new PlayerRow(
                name, uuid, hp, maxHp, food, ping, mode, dim, x, y, z,
                (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                (flags & 8) != 0, (flags & 16) != 0, vl, (flags & 32) != 0
            );
        }
    }

    public record AppealRow(String code, String player, String rule, String created) {
        static void write(RegistryFriendlyByteBuf b, AppealRow r) {
            b.writeUtf(r.code, 24);
            b.writeUtf(r.player, 32);
            b.writeUtf(r.rule, 48);
            b.writeUtf(r.created, 32);
        }

        static AppealRow read(RegistryFriendlyByteBuf b) {
            return new AppealRow(b.readUtf(24), b.readUtf(32), b.readUtf(48), b.readUtf(32));
        }
    }

    public record SyncFrame(
        int openTab,
        float tps,
        float mspt,
        int heapUsedMb,
        int heapMaxMb,
        int onlineCount,
        int maxPlayers,
        int adminCount,
        long uptimeSec,
        String difficulty,
        long dayTime,
        boolean raining,
        boolean thundering,
        boolean netherOpen,
        boolean endOpen,
        int borderRadius,
        boolean whitelist,
        boolean pvp,
        boolean keepInv,
        boolean mobGrief,
        boolean mobSpawn,
        boolean advanceTime,
        boolean advanceWeather,
        boolean globalChatMuted,
        String eventPhase,
        int eventWave,
        float bossHp,
        float bossMaxHp,
        int activeStills,
        int bannedCount,
        int pluginMask,
        String president,
        List<PlayerRow> players,
        List<AppealRow> appeals,
        List<String> recentFeed,
        List<String> allowed, List<String> bans
    ) implements CustomPacketPayload {
        public static final int MOD_GRIM = 1;
        public static final int MOD_LUCKPERMS = 2;
        public static final int MOD_BLUEMAP = 4;
        public static final int MOD_SPARK = 8;
        public static final int MOD_VOICECHAT = 16;
        public static final int MOD_SERVERCORE = 32;
        public static final int MOD_ANTIXRAY = 64;
        public static final int MOD_PHOTOMAPS = 128;

        public static final Type<SyncFrame> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "admin_hub_sync109"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncFrame> CODEC = StreamCodec.of(SyncFrame::encode, SyncFrame::decode);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }

        static void encode(RegistryFriendlyByteBuf b, SyncFrame f) {
            b.writeByte(f.openTab);
            b.writeFloat(f.tps);
            b.writeFloat(f.mspt);
            b.writeVarInt(f.heapUsedMb);
            b.writeVarInt(f.heapMaxMb);
            b.writeVarInt(f.onlineCount);
            b.writeVarInt(f.maxPlayers);
            b.writeVarInt(f.adminCount);
            b.writeVarLong(f.uptimeSec);
            b.writeUtf(f.difficulty, 16);
            b.writeVarLong(f.dayTime);
            int bools = (f.raining ? 1 : 0) | (f.thundering ? 2 : 0)
                | (f.netherOpen ? 4 : 0) | (f.endOpen ? 8 : 0)
                | (f.whitelist ? 16 : 0) | (f.pvp ? 32 : 0)
                | (f.keepInv ? 64 : 0) | (f.mobGrief ? 128 : 0)
                | (f.mobSpawn ? 256 : 0) | (f.advanceTime ? 512 : 0)
                | (f.advanceWeather ? 1024 : 0) | (f.globalChatMuted ? 2048 : 0);
            b.writeVarInt(bools);
            b.writeVarInt(f.borderRadius);
            b.writeUtf(f.eventPhase, 32);
            b.writeVarInt(f.eventWave);
            b.writeFloat(f.bossHp);
            b.writeFloat(f.bossMaxHp);
            b.writeVarInt(f.activeStills);
            b.writeVarInt(f.bannedCount);
            b.writeVarInt(f.pluginMask);
            b.writeUtf(f.president, 32);

            int pn = Math.min(100, f.players.size());
            b.writeVarInt(pn);
            for (int i = 0; i < pn; i++) PlayerRow.write(b, f.players.get(i));

            int an = Math.min(24, f.appeals.size());
            b.writeVarInt(an);
            for (int i = 0; i < an; i++) AppealRow.write(b, f.appeals.get(i));

            int fn = Math.min(16, f.recentFeed.size());
            b.writeVarInt(fn);
            for (int i = 0; i < fn; i++) b.writeUtf(f.recentFeed.get(i), 140);
            writeRows(b,f.allowed);writeRows(b,f.bans);
        }

        private static void writeRows(RegistryFriendlyByteBuf b,List<String> lines){
            int count=Math.min(128,lines.size());b.writeVarInt(count);
            for(int i=0;i<count;i++)b.writeUtf(lines.get(i),160);
        }
        private static List<String> readRows(RegistryFriendlyByteBuf b){
            int count=b.readVarInt();
            if(count<0||count>128)throw new IllegalArgumentException("Invalid list size");
            var list=new ArrayList<String>(count);
            for(int i=0;i<count;i++)list.add(b.readUtf(160));
            return List.copyOf(list);
        }
        static SyncFrame decode(RegistryFriendlyByteBuf b) {
            int openTab = b.readByte();
            float tps = b.readFloat();
            float mspt = b.readFloat();
            int heapUsed = b.readVarInt();
            int heapMax = b.readVarInt();
            int online = b.readVarInt();
            int maxP = b.readVarInt();
            int admins = b.readVarInt();
            long uptime = b.readVarLong();
            String diff = b.readUtf(16);
            long dayTime = b.readVarLong();
            int bools = b.readVarInt();
            int border = b.readVarInt();
            String evPhase = b.readUtf(32);
            int evWave = b.readVarInt();
            float bossHp = b.readFloat();
            float bossMaxHp = b.readFloat();
            int stills = b.readVarInt();
            int bans = b.readVarInt();
            int mods = b.readVarInt();
            String pres = b.readUtf(32);

            int pn = Math.min(100, Math.max(0, b.readVarInt()));
            List<PlayerRow> players = new ArrayList<>(pn);
            for (int i = 0; i < pn; i++) players.add(PlayerRow.read(b));

            int an = Math.min(24, Math.max(0, b.readVarInt()));
            List<AppealRow> appeals = new ArrayList<>(an);
            for (int i = 0; i < an; i++) appeals.add(AppealRow.read(b));

            int fn = Math.min(16, Math.max(0, b.readVarInt()));
            List<String> feed = new ArrayList<>(fn);
            for (int i = 0; i < fn; i++) feed.add(b.readUtf(140));

            return new SyncFrame(
                openTab, tps, mspt, heapUsed, heapMax, online, maxP, admins, uptime,
                diff, dayTime,
                (bools & 1) != 0, (bools & 2) != 0,
                (bools & 4) != 0, (bools & 8) != 0,
                border,
                (bools & 16) != 0, (bools & 32) != 0,
                (bools & 64) != 0, (bools & 128) != 0,
                (bools & 256) != 0, (bools & 512) != 0,
                (bools & 1024) != 0, (bools & 2048) != 0,
                evPhase, evWave, bossHp, bossMaxHp, stills, bans, mods, pres,
                List.copyOf(players), List.copyOf(appeals), List.copyOf(feed),readRows(b),readRows(b)
            );
        }
    }

    public record ActionRequest(String action, String target, String arg1, String arg2) implements CustomPacketPayload {
        public static final Type<ActionRequest> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "admin_hub_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActionRequest> CODEC = StreamCodec.of(
            (b, r) -> {
                b.writeUtf(r.action == null ? "" : r.action, 40);
                b.writeUtf(r.target == null ? "" : r.target, 64);
                b.writeUtf(r.arg1 == null ? "" : r.arg1, 180);
                b.writeUtf(r.arg2 == null ? "" : r.arg2, 180);
            },
            b -> new ActionRequest(b.readUtf(40), b.readUtf(64), b.readUtf(180), b.readUtf(180))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record RefreshRequest(int tab) implements CustomPacketPayload {
        public static final Type<RefreshRequest> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "admin_hub_refresh"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RefreshRequest> CODEC = StreamCodec.of(
            (b, r) -> b.writeByte(r.tab),
            b -> new RefreshRequest(b.readByte())
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record ConfirmDimension(String action,String nonce,String summary) implements CustomPacketPayload{
        public static final Type<ConfirmDimension> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","admin_hub_dimension_confirm"));
        public static final StreamCodec<RegistryFriendlyByteBuf,ConfirmDimension> CODEC=StreamCodec.of((b,r)->{b.writeUtf(r.action,20);b.writeUtf(r.nonce,40);b.writeUtf(r.summary,150);},b->new ConfirmDimension(b.readUtf(20),b.readUtf(40),b.readUtf(150)));
        @Override public Type<? extends CustomPacketPayload> type(){return ID;}
    }
    public record FeedbackFrame(boolean ok, String message) implements CustomPacketPayload {
        public static final Type<FeedbackFrame> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "admin_hub_feedback"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FeedbackFrame> CODEC = StreamCodec.of(
            (b, r) -> {
                b.writeBoolean(r.ok);
                b.writeUtf(r.message == null ? "" : r.message, 220);
            },
            b -> new FeedbackFrame(b.readBoolean(), b.readUtf(220))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
