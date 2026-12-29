package me.copimine.fabric.brew;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Compact network frames for the vanilla sculptural brewing lab (R83). */
public final class BrewWire {
    private BrewWire() {}

    public static final byte EV_SPLASH = 1;
    public static final byte EV_STIR = 2;
    public static final byte EV_VALVE_BLAST = 3;
    public static final byte EV_BOTTLE = 4;
    public static final byte EV_SCRAPE = 5;
    public static final byte EV_HANG = 6;
    public static final byte EV_ROLL = 7;
    public static final byte EV_PRESS = 8;
    public static final byte EV_WASH = 9;
    public static final byte EV_RUPTURE = 10;
    public static final byte EV_DETONATE = 11;
    public static final byte EV_PLUME_FAR = 12;
    public static final byte EV_BOIL_WARN = 13;
    public static final byte EV_DROP_IN = 14;
    public static final byte EV_FUEL = 15;
    public static final byte EV_DRAIN = 16;
    public static final byte EV_COMMISSION = 17;
    public static final byte EV_RUINED = 18;
    public static final byte EV_AUTO_STIR = 19;

    /** Logical room steam state; multiple stills inside the same enclosure share one frame. */
    public record RoomFrame(
        long roomId,
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ,
        int ceilingY,
        float density,
        float ventFactor,
        int mixTint,
        int stillCount,
        List<BlockPos> exhausts,
        List<Byte> exhaustTypes,
        List<BlockPos> residues,
        List<Byte> residueFaces
    ) implements CustomPacketPayload {
        public static final Type<RoomFrame> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "brew_room"));

        public static final StreamCodec<RegistryFriendlyByteBuf, RoomFrame> CODEC =
            StreamCodec.of(RoomFrame::encode, RoomFrame::decode);

        @Override public Type<? extends CustomPacketPayload> type() { return ID; }

        private static void encode(RegistryFriendlyByteBuf b, RoomFrame f) {
            b.writeVarLong(f.roomId);
            b.writeInt(f.minX); b.writeInt(f.minY); b.writeInt(f.minZ);
            b.writeInt(f.maxX); b.writeInt(f.maxY); b.writeInt(f.maxZ);
            b.writeInt(f.ceilingY);
            b.writeFloat(f.density);
            b.writeFloat(f.ventFactor);
            b.writeInt(f.mixTint);
            b.writeVarInt(Math.min(64, f.stillCount));
            int exN = Math.min(12, f.exhausts.size());
            b.writeVarInt(exN);
            for (int i = 0; i < exN; i++) {
                b.writeBlockPos(f.exhausts.get(i));
                b.writeByte(i < f.exhaustTypes.size() ? f.exhaustTypes.get(i) : 0);
            }
            int resN = Math.min(24, f.residues.size());
            b.writeVarInt(resN);
            for (int i = 0; i < resN; i++) {
                b.writeBlockPos(f.residues.get(i));
                b.writeByte(i < f.residueFaces.size() ? f.residueFaces.get(i) : 0);
            }
        }

        private static RoomFrame decode(RegistryFriendlyByteBuf b) {
            long id = b.readVarLong();
            int minX = b.readInt(), minY = b.readInt(), minZ = b.readInt();
            int maxX = b.readInt(), maxY = b.readInt(), maxZ = b.readInt();
            int ceil = b.readInt();
            float dens = Math.clamp(b.readFloat(), 0f, 1f);
            float vent = Math.clamp(b.readFloat(), 0f, 1f);
            int tint = b.readInt() & 0xFFFFFF;
            int cnt = Math.clamp(b.readVarInt(), 0, 64);
            int exN = Math.clamp(b.readVarInt(), 0, 12);
            var ex = new ArrayList<BlockPos>(exN);
            var exT = new ArrayList<Byte>(exN);
            for (int i = 0; i < exN; i++) { ex.add(b.readBlockPos()); exT.add(b.readByte()); }
            int resN = Math.clamp(b.readVarInt(), 0, 24);
            var res = new ArrayList<BlockPos>(resN);
            var resF = new ArrayList<Byte>(resN);
            for (int i = 0; i < resN; i++) { res.add(b.readBlockPos()); resF.add(b.readByte()); }
            return new RoomFrame(id, minX, minY, minZ, maxX, maxY, maxZ, ceil, dens, vent, tint, cnt, ex, exT, res, resF);
        }
    }

    /** Diegetic 3D still snapshot: drives liquid surface, valve wheel, boiler gauge, stitching, mixer, glass, tap! */
    public record Receiver(BlockPos pos, byte kind, float fill, int tint, int tier) {
        public Receiver(BlockPos pos,byte kind,float fill,int tint){this(pos,kind,fill,tint,-1);}
        public Receiver{if(tier < -1 || tier>3)throw new IllegalArgumentException("Invalid cask age");}
    }

    public static int window(float progress) {
        int i = Math.round(progress * 4);
        return i >= 1 && i <= 3 && Math.abs(progress - i * .25f) <= .080f ? 1 << (i - 1) : 0;
    }

    public record StillFrame(
        BlockPos anchor,
        List<BlockPos> vats,
        List<BlockPos> pipes,
        List<BlockPos> joints,
        List<BlockPos> shell,
        List<BlockPos> glass,
        List<BlockPos> cask,
        BlockPos valvePos,
        BlockPos tapPos,
        boolean valveOpen,
        boolean hasPhysicalValve,
        BlockPos outputPos,
        byte outputKind,
        float outputFill,
        byte agingTier,
        float temp,
        float pressure,
        float progress,
        float fuelRatio,
        float oxidation,
        int mixTint,
        int ingredients,
        boolean soulMode,
        boolean active,
        boolean remove,
        int rackCount,
        int pressHits,
        int waterLevel,
        int stirNonce,
        int accents,
        byte frontFace,
        byte styleKind,
        boolean hasMixer, int portions,
        List<Receiver> receivers,
        boolean hasAutoMixer,
        boolean ruined,
        float heatCharge, List<Integer> ingredientModels
    ) implements CustomPacketPayload {
        public StillFrame(
            BlockPos anchor, List<BlockPos> vats, List<BlockPos> pipes, List<BlockPos> joints,
            List<BlockPos> shell, List<BlockPos> glass, List<BlockPos> cask,
            BlockPos valvePos, BlockPos tapPos, boolean valveOpen, boolean hasPhysicalValve,
            BlockPos outputPos, byte outputKind, float outputFill, byte agingTier,
            float temp, float pressure, float progress, float fuelRatio, float oxidation,
            int mixTint, int ingredients, boolean soulMode, boolean active, boolean remove,
            int rackCount, int pressHits, int waterLevel, int stirNonce, int accents,
            byte frontFace, byte styleKind, boolean hasMixer, int portions, List<Receiver> receivers,
            boolean hasAutoMixer, boolean ruined
        ) {
            this(anchor, vats, pipes, joints, shell, glass, cask, valvePos, tapPos, valveOpen, hasPhysicalValve,
                outputPos, outputKind, outputFill, agingTier, temp, pressure, progress, fuelRatio, oxidation,
                mixTint, ingredients, soulMode, active, remove, rackCount, pressHits, waterLevel, stirNonce, accents,
                frontFace, styleKind, hasMixer, portions, receivers, hasAutoMixer, ruined, 1.0f,List.of());
        }

        public StillFrame(
            BlockPos anchor, List<BlockPos> vats, List<BlockPos> pipes, List<BlockPos> joints,
            List<BlockPos> shell, List<BlockPos> glass, List<BlockPos> cask,
            BlockPos valvePos, BlockPos tapPos, boolean valveOpen, boolean hasPhysicalValve,
            BlockPos outputPos, byte outputKind, float outputFill, byte agingTier,
            float temp, float pressure, float progress, float fuelRatio, float oxidation,
            int mixTint, int ingredients, boolean soulMode, boolean active, boolean remove,
            int rackCount, int pressHits, int waterLevel, int stirNonce, int accents,
            byte frontFace, byte styleKind, boolean hasMixer, int portions, List<Receiver> receivers
        ) {
            this(anchor, vats, pipes, joints, shell, glass, cask, valvePos, tapPos, valveOpen, hasPhysicalValve,
                outputPos, outputKind, outputFill, agingTier, temp, pressure, progress, fuelRatio, oxidation,
                mixTint, ingredients, soulMode, active, remove, rackCount, pressHits, waterLevel, stirNonce, accents,
                frontFace, styleKind, hasMixer, portions, receivers, false, false, 1.0f,List.of());
        }

        /** Client-side combined view; never encode extra ports in the old four-receiver frame. */
        public StillFrame receivers(List<Receiver> r){return new StillFrame(anchor,vats,pipes,joints,shell,glass,cask,valvePos,tapPos,valveOpen,hasPhysicalValve,outputPos,outputKind,outputFill,agingTier,temp,pressure,progress,fuelRatio,oxidation,mixTint,ingredients,soulMode,active,remove,rackCount,pressHits,waterLevel,stirNonce,accents,frontFace,styleKind,hasMixer,portions,List.copyOf(r),hasAutoMixer,ruined,heatCharge,ingredientModels);}
        public static final Type<StillFrame> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "brew_still_v4"));

        public static final StreamCodec<RegistryFriendlyByteBuf, StillFrame> CODEC =
            StreamCodec.of(StillFrame::encode, StillFrame::decode);

        @Override public Type<? extends CustomPacketPayload> type() { return ID; }

        private static void encode(RegistryFriendlyByteBuf b, StillFrame f) {
            b.writeBlockPos(f.anchor);
            int flags = (f.valveOpen ? 1 : 0) | (f.hasPhysicalValve ? 2 : 0)
                | (f.soulMode ? 4 : 0) | (f.active ? 8 : 0) | (f.remove ? 16 : 0)
                | ((f.accents & 7) << 5);
            b.writeByte(flags);
            if (f.remove) return;
            int flags2 = (f.hasMixer ? 1 : 0) | ((f.styleKind & 3) << 1) | ((f.frontFace & 7) << 3)
                | (f.hasAutoMixer ? 64 : 0) | (f.ruined ? 128 : 0);
            b.writeByte(flags2);
            writePosList(b, f.vats, 9);
            writePosList(b, f.pipes, BrewGraph.MAX_PIPES);
            writePosList(b, f.joints, 8);
            writePosList(b, f.shell, BrewGraph.MAX_SHELL);
            writePosList(b, f.glass, BrewGraph.MAX_GLASS);
            writePosList(b, f.cask, BrewGraph.MAX_CASK);
            b.writeBoolean(f.valvePos != null);
            if (f.valvePos != null) b.writeBlockPos(f.valvePos);
            b.writeBoolean(f.tapPos != null);
            if (f.tapPos != null) b.writeBlockPos(f.tapPos);
            b.writeBoolean(f.outputPos != null);
            if (f.outputPos != null) b.writeBlockPos(f.outputPos);
            b.writeByte(f.outputKind);
            b.writeFloat(f.outputFill);
            b.writeByte(f.agingTier);
            b.writeFloat(f.temp);
            b.writeFloat(f.pressure);
            b.writeFloat(f.progress);
            b.writeFloat(f.fuelRatio);
            b.writeFloat(f.heatCharge);
            if(f.ingredientModels.size()>6)throw new IllegalArgumentException("too many samples");
            b.writeByte(f.ingredientModels.size());
            for(int id:f.ingredientModels)b.writeVarInt(id);
            b.writeFloat(f.oxidation);
            b.writeInt(f.mixTint & 0xFFFFFF);
            b.writeByte(Math.clamp(f.ingredients, 0, 12)|((Math.clamp(f.portions,1,9)-1)<<4));
            b.writeByte(Math.clamp(f.rackCount, 0, 8));
            b.writeByte(Math.clamp(f.pressHits, 0, 8));
            b.writeByte(Math.clamp(f.waterLevel, 0, 3));
            b.writeVarInt(f.stirNonce);
            b.writeByte(f.receivers.size());
            for (var r : f.receivers) {
                b.writeByte(r.kind); b.writeBlockPos(r.pos); b.writeFloat(r.fill); b.writeInt(r.tint);
            }
        }

        private static StillFrame decode(RegistryFriendlyByteBuf b) {
            BlockPos anchor = b.readBlockPos();
            int flags = b.readUnsignedByte();
            boolean valveOpen = (flags & 1) != 0;
            boolean physValve = (flags & 2) != 0;
            boolean soul = (flags & 4) != 0;
            boolean active = (flags & 8) != 0;
            boolean remove = (flags & 16) != 0;
            if (remove) {
                return new StillFrame(anchor, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                    null, null, false, false, null, (byte) 0, 0f, (byte) 0, 0f, 0f, 0f, 0f, 0f,
                    0x6AA86D, 0, false, false, true, 0, 0, 0, 0, 0, (byte) 3, (byte) 0, false, 1, List.of(), false, false, 1.0f,List.of());
            }
            int flags2 = b.readUnsignedByte();
            boolean hasMixer = (flags2 & 1) != 0;
            byte styleKind = (byte) ((flags2 >>> 1) & 3);
            byte frontFace = (byte) Math.clamp((flags2 >>> 3) & 7, 2, 5);
            boolean hasAutoMixer = (flags2 & 64) != 0;
            boolean ruined = (flags2 & 128) != 0;
            List<BlockPos> vats = readPosList(b, 9);
            List<BlockPos> pipes = readPosList(b, BrewGraph.MAX_PIPES);
            List<BlockPos> joints = readPosList(b, 8);
            List<BlockPos> shell = readPosList(b, BrewGraph.MAX_SHELL);
            List<BlockPos> glass = readPosList(b, BrewGraph.MAX_GLASS);
            List<BlockPos> cask = readPosList(b, BrewGraph.MAX_CASK);
            BlockPos valvePos = b.readBoolean() ? b.readBlockPos() : null;
            BlockPos tapPos = b.readBoolean() ? b.readBlockPos() : null;
            BlockPos outPos = b.readBoolean() ? b.readBlockPos() : null;
            byte outKind = b.readByte();
            float outFill = Math.clamp(b.readFloat(), 0f, 1f);
            byte age = (byte) Math.clamp(b.readByte(), 0, 3);
            float temp = Math.clamp(b.readFloat(), 0f, 1.2f);
            float press = Math.clamp(b.readFloat(), 0f, 1.2f);
            float prog = Math.clamp(b.readFloat(), 0f, 1f);
            float fuel = Math.clamp(b.readFloat(), 0f, 1f);
            float heatCharge = Math.clamp(b.readFloat(), 0f, 1f);
            int modelCount=b.readUnsignedByte();
            if(modelCount>6)throw new IllegalArgumentException("too many samples");
            var models=new ArrayList<Integer>(modelCount);
            for(int i=0;i<modelCount;i++)models.add(b.readVarInt());
            float ox = Math.clamp(b.readFloat(), 0f, 1f);
            int tint = b.readInt() & 0xFFFFFF;
            int packed=b.readUnsignedByte(), ing=Math.min(12,packed&15), portions=Math.min(9,1+(packed>>>4));
            int rack = Math.clamp(b.readUnsignedByte(), 0, 8);
            int pressH = Math.clamp(b.readUnsignedByte(), 0, 8);
            int water = Math.clamp(b.readUnsignedByte(), 0, 3);
            int stir = b.readVarInt();
            int count = b.readUnsignedByte(), mask = 0;
            if (count > 4) throw new IllegalArgumentException("Invalid receiver count");
            var list = new ArrayList<Receiver>(count);
            for (int i = 0; i < count; i++) {
                byte kind = b.readByte();
                if (kind < 1 || kind > 4 || (mask & (1 << kind)) != 0) throw new IllegalArgumentException("Receiver kind");
                mask |= 1 << kind;
                list.add(new Receiver(b.readBlockPos(), kind, Math.clamp(b.readFloat(), 0f, 1f), b.readInt() & 0xffffff));
            }
            return new StillFrame(anchor, vats, pipes, joints, shell, glass, cask, valvePos, tapPos,
                valveOpen, physValve, outPos, outKind, outFill, age, temp, press, prog, fuel, ox, tint,
                ing, soul, active, false, rack, pressH, water, stir, flags >>> 5, frontFace, styleKind, hasMixer, portions, List.copyOf(list),
                hasAutoMixer, ruined, heatCharge,List.copyOf(models));
        }

        private static void writePosList(RegistryFriendlyByteBuf b, List<BlockPos> list, int max) {
            int n = Math.min(max, list.size());
            b.writeVarInt(n);
            for (int i = 0; i < n; i++) b.writeBlockPos(list.get(i));
        }

        private static List<BlockPos> readPosList(RegistryFriendlyByteBuf b, int max) {
            int n = Math.clamp(b.readVarInt(), 0, max);
            var out = new ArrayList<BlockPos>(n);
            for (int i = 0; i < n; i++) out.add(b.readBlockPos());
            return out;
        }
    }

    /** Optional negotiated extended bank frame; old brew_still_v4 stays byte-for-byte wire compatible. */
    public record BankFrame(StillFrame frame) implements CustomPacketPayload {
        public static final Type<BankFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","brew_bank_25"));
        public static final StreamCodec<RegistryFriendlyByteBuf,BankFrame> CODEC=StreamCodec.of(BankFrame::encode,BankFrame::decode);
        public Type<? extends CustomPacketPayload> type(){return ID;}
        static void encode(RegistryFriendlyByteBuf b,BankFrame p){var f=p.frame;StillFrame.encode(b,f);
            if(f.remove())return;StillFrame.writePosList(b,f.vats,BrewGraph.MAX_VATS);b.writeVarInt(Math.clamp(f.portions,1,BrewGraph.MAX_VATS));}
        static BankFrame decode(RegistryFriendlyByteBuf b){var f=StillFrame.decode(b);if(f.remove)return new BankFrame(f);
            int n=b.readVarInt();if(n<1||n>BrewGraph.MAX_VATS)throw new IllegalArgumentException("Invalid brew bank size");
            var vats=new ArrayList<BlockPos>(n);for(int i=0;i<n;i++)vats.add(b.readBlockPos());int port=b.readVarInt();
            if(port<1||port>n||!vats.contains(f.anchor)||new java.util.HashSet<>(vats).size()!=n)throw new IllegalArgumentException("Invalid brew bank");
            return new BankFrame(new StillFrame(f.anchor,List.copyOf(vats),f.pipes,f.joints,f.shell,f.glass,f.cask,f.valvePos,f.tapPos,f.valveOpen,f.hasPhysicalValve,
                f.outputPos,f.outputKind,f.outputFill,f.agingTier,f.temp,f.pressure,f.progress,f.fuelRatio,f.oxidation,f.mixTint,f.ingredients,f.soulMode,f.active,false,
                f.rackCount,f.pressHits,f.waterLevel,f.stirNonce,f.accents,f.frontFace,f.styleKind,f.hasMixer,port,f.receivers,f.hasAutoMixer,f.ruined,f.heatCharge,f.ingredientModels));}
    }

    /** Optional physical receiver telemetry; includes no inventories/owner data. Never turns location into a C2S action. */
    public record BranchFrame(BlockPos anchor,List<Receiver> receivers) implements CustomPacketPayload{
      public static final Type<BranchFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","brew_branch_ports_105"));
      public static final StreamCodec<RegistryFriendlyByteBuf,BranchFrame> CODEC=StreamCodec.of(BranchFrame::write,BranchFrame::read);
      public Type<? extends CustomPacketPayload> type(){return ID;}
      static void write(RegistryFriendlyByteBuf b,BranchFrame f){if(f.receivers.size()>12)throw new IllegalArgumentException("branch ports");b.writeBlockPos(f.anchor);b.writeVarInt(f.receivers.size());for(var a:f.receivers){b.writeBlockPos(a.pos);b.writeByte(a.kind);b.writeFloat(a.fill);b.writeInt(a.tint);b.writeByte(a.tier);}}
      static BranchFrame read(RegistryFriendlyByteBuf b){var anchor=b.readBlockPos();int n=b.readVarInt();if(n<0||n>12)throw new IllegalArgumentException("branch count");var list=new ArrayList<Receiver>();var seen=new java.util.HashSet<BlockPos>();for(int i=0;i<n;i++){var p=b.readBlockPos();byte role=b.readByte();float fill=b.readFloat();int tint=b.readInt()&0xffffff;if(!seen.add(p)||anchor.distSqr(p)>128*128||role!=1&&role!=2&&role!=4||!Float.isFinite(fill)||fill<0||fill>1)throw new IllegalArgumentException("invalid branch");list.add(new Receiver(p,role,fill,tint,b.readByte()));}return new BranchFrame(anchor,List.copyOf(list));}
    }
    /** Instant tactile animation/VFX event. */
    public record EventFrame(
        byte kind,
        BlockPos pos,
        int tint,
        float power,
        int dirPacked
    ) implements CustomPacketPayload {
        public static final Type<EventFrame> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "brew_event"));

        public static final StreamCodec<RegistryFriendlyByteBuf, EventFrame> CODEC =
            StreamCodec.of(EventFrame::encode, EventFrame::decode);

        @Override public Type<? extends CustomPacketPayload> type() { return ID; }

        private static void encode(RegistryFriendlyByteBuf b, EventFrame f) {
            b.writeByte(f.kind);
            b.writeBlockPos(f.pos);
            b.writeInt(f.tint & 0xFFFFFF);
            b.writeFloat(f.power);
            b.writeByte(f.dirPacked);
        }

        private static EventFrame decode(RegistryFriendlyByteBuf b) {
            return new EventFrame(b.readByte(), b.readBlockPos(), b.readInt() & 0xFFFFFF,
                Math.clamp(b.readFloat(), 0f, 3f), b.readUnsignedByte());
        }
    }

    public static final class Init implements ModInitializer {
        @Override
        public void onInitialize() {
            var reg = PayloadTypeRegistry.clientboundPlay();
            reg.register(RoomFrame.ID, RoomFrame.CODEC);
            reg.register(BrewWork.ID,BrewWork.CODEC);
            reg.register(BrewAirFrame.ID,BrewAirFrame.CODEC);reg.register(me.copimine.fabric.narcotics.ElixirQuality.Frame.ID,me.copimine.fabric.narcotics.ElixirQuality.Frame.CODEC);
            reg.register(StillFrame.ID, StillFrame.CODEC);reg.register(BankFrame.ID,BankFrame.CODEC);reg.register(BranchFrame.ID,BranchFrame.CODEC);reg.register(FactoryFittings.Frame.ID,FactoryFittings.Frame.CODEC);
            reg.register(EventFrame.ID, EventFrame.CODEC);
        }
    }
}
