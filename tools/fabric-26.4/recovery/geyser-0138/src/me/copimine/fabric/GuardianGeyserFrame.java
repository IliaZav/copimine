package me.copimine.fabric;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server-resolved, immutable Phase II footprints. Positions are block cells, not
 * client-side target searches. floor/rise and the shared height function describe
 * the same leased volume used for rendering and physical contact.
 */
public record GuardianGeyserFrame(long generation,int castId,byte kind,byte state,
        int age,int warning,int life,String dimension,List<Cell> cells) implements CustomPacketPayload {
    public static final Type<GuardianGeyserFrame> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("copimine","guardian_geyser_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf,GuardianGeyserFrame> CODEC =
        StreamCodec.ofMember(GuardianGeyserFrame::write,GuardianGeyserFrame::read);
    public static final byte NORMAL=0, LINE=1, SUPER=2;
    public static final byte WARNING=0, ACTIVE=1, RECOVERY=2, CLEAR=3;
    public static final int MAX_CELLS=384, MAX_LIFE=400, MAX_WARNING=120, MAX_CLUSTER=127;
    public static final int HEARTBEAT_TICKS=14, CLIENT_LEASE_TICKS=34;

    public record Cell(int x,int z,float floor,float rise,int delay,int cluster) {
        public Cell {
            if(x< -30_000_000||x>30_000_000||z< -30_000_000||z>30_000_000
                    ||!Float.isFinite(floor)||floor< -4096||floor>4096
                    ||!Float.isFinite(rise)||rise<.1f||rise>24
                    ||delay<0||delay>MAX_LIFE||cluster<0||cluster>MAX_CLUSTER)
                throw new IllegalArgumentException("Invalid Guardian geyser cell");
        }
    }

    public GuardianGeyserFrame {
        Objects.requireNonNull(cells,"cells");
        if(generation<0||castId<1||kind<NORMAL||kind>SUPER||state<WARNING||state>CLEAR
                ||warning<0||warning>MAX_WARNING||age<0||life<0||life>MAX_LIFE||age>life||warning>life
                ||dimension==null||dimension.length()>128||Identifier.tryParse(dimension)==null
                ||!dimension.contains(":")||cells.size()>MAX_CELLS
                ||(state==CLEAR && !cells.isEmpty())||(state!=CLEAR && (cells.isEmpty()||warning==0))
                ||(state==WARNING && age>=warning)||(state==ACTIVE && age<warning))
            throw new IllegalArgumentException("Invalid Guardian geyser frame");
        cells=List.copyOf(cells);
        for(var cell:cells)
            if(warning+cell.delay()+hotTicks(kind)>life)
                throw new IllegalArgumentException("Guardian geyser column exceeds its lease");
    }

    @Override public Type<GuardianGeyserFrame> type(){return TYPE;}

    public static int hotTicks(byte kind){
        return switch(kind){case NORMAL -> 18;case LINE -> 16;case SUPER -> 28;
                            default -> throw new IllegalArgumentException("Unknown Guardian geyser kind");};
    }

    /** Monotone 5-tick raised column envelope, with a nonzero first active tick. */
    public static float height(float rise,double age){
        if(!Float.isFinite(rise)||rise<=0||!Double.isFinite(age)||age<0)return 0;
        double t=Math.clamp((age+1)/5.0,0,1);
        return (float)(rise*t*t*(3-2*t));
    }

    private static GuardianGeyserFrame read(RegistryFriendlyByteBuf buf){
        long generation=buf.readVarLong();
        int cast=buf.readVarInt();
        byte kind=buf.readByte(),state=buf.readByte();
        int age=buf.readVarInt(),warning=buf.readVarInt(),life=buf.readVarInt();
        String dim=buf.readUtf(128);
        int size=buf.readVarInt();
        if(size<0||size>MAX_CELLS)throw new DecoderException("Guardian geyser cell budget");
        try{
            var cells=new ArrayList<Cell>(size);
            for(int i=0;i<size;i++)cells.add(new Cell(buf.readInt(),buf.readInt(),buf.readFloat(),buf.readFloat(),
                                                       buf.readVarInt(),buf.readVarInt()));
            return new GuardianGeyserFrame(generation,cast,kind,state,age,warning,life,dim,cells);
        }catch(IllegalArgumentException ex){
            throw new DecoderException("Invalid Guardian geyser payload",ex);
        }
    }

    private void write(RegistryFriendlyByteBuf buf){
        buf.writeVarLong(generation);buf.writeVarInt(castId);buf.writeByte(kind);buf.writeByte(state);
        buf.writeVarInt(age);buf.writeVarInt(warning);buf.writeVarInt(life);buf.writeUtf(dimension,128);
        buf.writeVarInt(cells.size());
        for(var c:cells){
            buf.writeInt(c.x());buf.writeInt(c.z());buf.writeFloat(c.floor());buf.writeFloat(c.rise());
            buf.writeVarInt(c.delay());buf.writeVarInt(c.cluster());
        }
    }
}
