package me.copimine.fabric;

import net.fabricmc.api.ModInitializer;
import me.copimine.fabric.dungeon.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import java.util.UUID;

/** Versioned wire vocabulary. The server never trusts a client combat claim. */
public final class Protocol implements ModInitializer {
    public static final int VERSION = 4;
    public static final int DEATH_CAST = 16;

    public record Shock(long tick,double x,double y,double z,boolean finale) implements CustomPacketPayload {
        public static final Type<Shock> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","trample_v1"));
        Shock(RegistryFriendlyByteBuf buf) {
            this(buf.readLong(),buf.readDouble(),buf.readDouble(),buf.readDouble(),buf.readBoolean());
        }
        void write(RegistryFriendlyByteBuf buf) {
            buf.writeLong(tick).writeDouble(x).writeDouble(y).writeDouble(z).writeBoolean(finale);
        }
        public Type<Shock> type() { return ID; }
    }

    /**
     * One authoritative snapshot of the encounter. Repeated every ten ticks and
     * on every phase, wave or boss-phase change. The client owns no progress.
     */
    public record State(long generation,String phase,int wave,String title,String objective,
                 int progress,int target,float bossHealth,String bossPhase,String bossTitle,
                 int flags,long gameTime) implements CustomPacketPayload {
        public static final Type<State> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","state_v3"));
        public static final int FLAG_BOSS=1, FLAG_FOG=2, FLAG_CINEMATIC=4, FLAG_WAVE=8;
        State(RegistryFriendlyByteBuf b){
            this(b.readLong(),b.readUtf(32),b.readVarInt(),b.readUtf(96),b.readUtf(160),
                b.readVarInt(),b.readVarInt(),b.readFloat(),b.readUtf(32),b.readUtf(96),
                b.readVarInt(),b.readLong());
        }
        void write(RegistryFriendlyByteBuf buf){
            buf.writeLong(generation);buf.writeUtf(phase,32);buf.writeVarInt(wave);
            buf.writeUtf(title,96);buf.writeUtf(objective,160);
            buf.writeVarInt(progress);buf.writeVarInt(target);buf.writeFloat(bossHealth);
            buf.writeUtf(bossPhase,32);buf.writeUtf(bossTitle,96);
            buf.writeVarInt(flags);buf.writeLong(gameTime);
        }
        public Type<State> type(){return ID;}
    }

    /** A short server-authoritative cosmetic trip state for one player entity. */
    public record TripVisual(int entityId,UUID uuid,String mode,int ticks) implements CustomPacketPayload {
        public static final Type<TripVisual> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","trip_visual_v1"));
        TripVisual(RegistryFriendlyByteBuf b){this(b.readVarInt(),b.readUUID(),b.readUtf(24),b.readVarInt());}
        void write(RegistryFriendlyByteBuf b){b.writeVarInt(entityId);b.writeUUID(uuid);b.writeUtf(mode,24);b.writeVarInt(ticks);}
        public Type<TripVisual> type(){return ID;}
    }

    /** Short-lived world-space presentation. Sent once, never polled. */
    public record Fx(byte kind,double x,double y,double z,double a,double b,double c,
              int color,int ticks,String label) implements CustomPacketPayload {
        public static final Type<Fx> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","fx_v3"));
        public static final byte RING=0,GEYSER=1,BEAM=2,SWEEP=3,TENTACLE=4,SPAWN=5,
                DEBRIS=6,CINEMATIC=7,MUSIC=8,SHAKE=9,SLASH=10,PROJECTILE=11,CROWN=12,BATTERY=13,ARC=14,FRONT=15;
        Fx(RegistryFriendlyByteBuf b){
            this(b.readByte(),b.readDouble(),b.readDouble(),b.readDouble(),
                b.readDouble(),b.readDouble(),b.readDouble(),b.readInt(),b.readVarInt(),b.readUtf(64));
        }
        void write(RegistryFriendlyByteBuf buf){
            buf.writeByte(kind);buf.writeDouble(x);buf.writeDouble(y);buf.writeDouble(z);
            buf.writeDouble(a);buf.writeDouble(b);buf.writeDouble(c);
            buf.writeInt(color);buf.writeVarInt(ticks);buf.writeUtf(label,64);
        }
        public Type<Fx> type(){return ID;}
    }

    /** Black-fog lease: one active cycle, one exact safe rectangle. */
    public record Fog(boolean active,double centerX,double centerZ,double half,int cycle,int ticks,
               boolean safeZone) implements CustomPacketPayload {
        public static final Type<Fog> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","fog_v3"));
        Fog(RegistryFriendlyByteBuf b){
            this(b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),
                b.readVarInt(),b.readVarInt(),b.readBoolean());
        }
        void write(RegistryFriendlyByteBuf buf){
            buf.writeBoolean(active);buf.writeDouble(centerX);buf.writeDouble(centerZ);buf.writeDouble(half);
            buf.writeVarInt(cycle);buf.writeVarInt(ticks);buf.writeBoolean(safeZone);
        }
        public Type<Fog> type(){return ID;}
    }

    /** WorldCore control snapshot; the screen only sends authorized commands. */
    public record WorldFrame(boolean nether,boolean end,int radius) implements CustomPacketPayload {
        public static final Type<WorldFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","world_v1"));
        public WorldFrame(RegistryFriendlyByteBuf b){this(b.readBoolean(),b.readBoolean(),b.readVarInt());}
        public void write(RegistryFriendlyByteBuf b){b.writeBoolean(nether);b.writeBoolean(end);b.writeVarInt(radius);}
        public Type<WorldFrame> type(){return ID;}
    }

    /** Operator snapshot; the screen never mutates state directly. */
    public record AdminFrame(int online,int wave,String phase,boolean nether,boolean end,int radius,int entities)
            implements CustomPacketPayload {
        public static final Type<AdminFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","admin_v1"));
        public AdminFrame(RegistryFriendlyByteBuf b){
            this(b.readVarInt(),b.readVarInt(),b.readUtf(32),b.readBoolean(),b.readBoolean(),b.readVarInt(),b.readVarInt());
        }
        public void write(RegistryFriendlyByteBuf b){
            b.writeVarInt(online);b.writeVarInt(wave);b.writeUtf(phase,32);
            b.writeBoolean(nether);b.writeBoolean(end);b.writeVarInt(radius);b.writeVarInt(entities);
        }
        public Type<AdminFrame> type(){return ID;}
    }

    public void onInitialize() {
        me.copimine.fabric.skins.SiteSkinPayload.register();
        me.copimine.fabric.event.ArenaLease.register();
        RiftMobs.register();
        me.copimine.fabric.narcotics.NarcoticsModule.registerItems();
        me.copimine.fabric.artifacts.Artifacts.registerItems();
        PayloadTypeRegistry.clientboundPlay().register(Panel.ID,CustomPacketPayload.codec(Panel::write,Panel::new));
        PayloadTypeRegistry.clientboundPlay().register(Panel.Menu.ID,CustomPacketPayload.codec(Panel.Menu::write,Panel.Menu::new));
        RiftSounds.register();
        me.copimine.fabric.items.EventItems.register();
        me.copimine.fabric.platform.PlatformBlocks.register();
        RuneGate.register();
        PayloadTypeRegistry.clientboundPlay().register(EditorFrame.ID,
                CustomPacketPayload.codec(EditorFrame::write,EditorFrame::new));
        PayloadTypeRegistry.clientboundPlay().register(SelectionFrame.ID,
                CustomPacketPayload.codec(SelectionFrame::write,SelectionFrame::new));
        PayloadTypeRegistry.clientboundPlay().register(Shock.ID,CustomPacketPayload.codec(Shock::write,Shock::new));
        PayloadTypeRegistry.clientboundPlay().register(State.ID,CustomPacketPayload.codec(State::write,State::new));
        PayloadTypeRegistry.clientboundPlay().register(Fx.ID,CustomPacketPayload.codec(Fx::write,Fx::new));
        PayloadTypeRegistry.clientboundPlay().register(Fog.ID,CustomPacketPayload.codec(Fog::write,Fog::new));
        PayloadTypeRegistry.clientboundPlay().register(WorldFrame.ID,CustomPacketPayload.codec(WorldFrame::write,WorldFrame::new));
        PayloadTypeRegistry.clientboundPlay().register(AdminFrame.ID,CustomPacketPayload.codec(AdminFrame::write,AdminFrame::new));
        PayloadTypeRegistry.clientboundPlay().register(TripVisual.ID,CustomPacketPayload.codec(TripVisual::write,TripVisual::new));
    }
}