package me.copimine.fabric.brew;
import java.util.*;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.core.*;
import net.minecraft.network.*;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.minecraft.network.chat.Component;

/**
 * R107 Industrial Factory Fittings:
 *  - Steam Pressure Relief Valve: a Lever placed on ANY face of the boiler casing, collar, or vat
 *    binds reliably as the factory's live pressure relief handwheel (works on copper, iron, deepslate,
 *    blackstone, obsidian casings — front, side, back, or top!).
 *  - Pipe Shutoff Valves: Levers placed on metal pipe/module casing blocks OR custom InlineTaps on
 *    product pipes isolate branches cleanly and render as custom rotary stopcock valves.
 *  - Casing-Mounted Barometers / Gauges: ItemFrame + Clock placed on ANY solid casing, collar, vat,
 *    or module sleeve face (horizontal or top) AUTOMATICALLY binds and displays live pressure/fill/
 *    readiness/temperature — no hidden Shift+Iron-Ingot ritual required! Shift+Compass or Shift+empty
 *    hand cycles mode; normal right-click prints exact live telemetry.
 */
public final class FactoryFittings {
    private static final List<String> MODE_NAMES = List.of("давление", "заполнение", "готовность", "температура");

    static BlockPos support(BlockPos pos,BlockState s){if(!s.is(Blocks.LEVER)||!s.hasProperty(BlockStateProperties.ATTACH_FACE))return null;
        return switch(s.getValue(BlockStateProperties.ATTACH_FACE)){case FLOOR->pos.below();case CEILING->pos.above();case WALL->pos.relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());};}
    static boolean lever(Level w,BlockPos marker,BlockPos attached){return w.hasChunkAt(marker)&&attached.equals(support(marker,w.getBlockState(marker)));}

    /** Backwards-compatible 4-arg ABI delegating to full casing+collar safety scanner. */
    public static BlockPos safety(Level w,Collection<BlockPos> vats,Collection<BlockPos> shell,BlockPos legacy){
        return safety(w,vats,shell,List.of(),legacy);
    }

    /** Finds a Steam Pressure Relief Valve lever attached to ANY face of vats, boiler shell, or collars. */
    public static BlockPos safety(Level w,Collection<BlockPos> vats,Collection<BlockPos> shell,Collection<BlockPos> collars,BlockPos legacy){
        Set<BlockPos> bases=new HashSet<>(vats);
        bases.addAll(shell);
        bases.addAll(collars);
        BlockPos best=null;
        for(var a:bases){
            for(var d:Direction.values()){
                var p=a.relative(d);
                if(lever(w,p,a)&&(best==null||p.compareTo(best)<0))best=p;
            }
        }
        if(best!=null)return best;
        if(legacy!=null&&w.hasChunkAt(legacy)){
            var b=support(legacy,w.getBlockState(legacy));
            if(b==null||bases.contains(b))return legacy;
            for(var a:vats)if(a.distManhattan(b)<=1)return legacy;
        }
        return null;
    }

    static boolean driven(Level w,BlockPos a,BlockPos lever){if(a==null)return false;for(var k:Direction.Plane.HORIZONTAL){var q=a.relative(k);if(q.equals(lever)||!w.hasChunkAt(q))continue;var rs=w.getBlockState(q);if(rs.is(Blocks.REPEATER)&&rs.getValue(BlockStateProperties.HORIZONTAL_FACING)==k&&rs.getValue(BlockStateProperties.POWERED))return true;}return false;}

    public record Gate(BlockPos pos,BlockPos cut,int receiver,boolean open){}

    public static List<Gate> gates(Level w,BrewGraph.Topology t,List<ModuleCasings.Skin> skins){
        var pipe=new HashSet<>(t.pipes());pipe.removeAll(t.shell());pipe.removeAll(t.collars());pipe.removeAll(t.vats());
        Map<BlockPos,Integer>bases=new LinkedHashMap<>();
        for(var p:pipe)if(w.hasChunkAt(p)&&(ModuleCasings.metal(w.getBlockState(p))||BrewGraph.isPipeBlock(w.getBlockState(p))))bases.put(p,0);
        Set<BlockPos> ambiguous=new HashSet<>();
        for(var sk:skins)for(var p:sk.casing())if(w.hasChunkAt(p)&&ModuleCasings.instrumentSurface(w.getBlockState(p))){
            int node=StillCircuit.node(t,sk.core());var old=bases.put(p,node);if(old!=null&&old>0&&old!=node)ambiguous.add(p);
        }
        var out=new ArrayList<Gate>();
        for(var e:bases.entrySet()){
            var a=e.getKey();if(ambiguous.contains(a))continue;
            for(var d:Direction.values()){
                var p=a.relative(d);if(p.equals(t.valvePos())||!lever(w,p,a))continue;
                var state=w.getBlockState(p);
                boolean on=state.getValue(BlockStateProperties.POWERED);
                on|=driven(w,a,p);
                out.add(new Gate(p.immutable(),a.immutable(),e.getValue(),on));
            }
        }
        out.sort(Comparator.comparing(Gate::pos));return List.copyOf(out);
    }

    static final AttachmentType<String> MAKER=AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("copimine","brew_frame_builder"),Codec.STRING);
    static final AttachmentType<String> STAMP=AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("copimine","brew_gauge_mount"),Codec.STRING);
    static final AttachmentType<Integer> MODE=AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("copimine","brew_gauge_mode"),Codec.INT);
    static AttachmentTarget data(ItemFrame f){return (AttachmentTarget)f;}
    static record Pending(ServerLevel w,BlockPos pos,Direction face,UUID who,long until,Set<UUID> existing){}
    static final List<Pending> newlyPlaced=new ArrayList<>();
    static final Map<ServerLevel,Set<ItemFrame>> meters=new IdentityHashMap<>();
    static boolean registered;

    static String signature(ServerLevel w,BrewLabModule.Still s,boolean create){return BrewContracts.station(w,s.anchor(),create);}
    static BlockPos backing(ItemFrame f){return f.getPos().relative(f.getDirection().getOpposite());}

    static boolean permits(ServerPlayer p,ServerLevel w,BlockPos a){
        return !p.isSpectator()&&p.mayBuild()&&p.distanceToSqr(Vec3.atCenterOf(a))<=36&&w.hasChunkAt(a)&&w.mayInteract(p,a)&&p.mayInteract(w,a)
            &&me.copimine.fabric.auth.AuthModule.isAuthenticated(p)&&!me.copimine.fabric.event.OwnedSurfaces.owned(w,a);
    }

    /** R107: accepts ANY solid face of boiler shell, collars, vats, cask, or module sleeve casing! */
    static BrewLabModule.Still station(ServerLevel w,BlockPos a){
        var lab=BrewLabModule.instance();if(lab==null||!w.hasChunkAt(a))return null;
        var s=lab.stillAt(a);
        if(s==null||s.level!=w||!s.commissioned||s.boundsProblem!=null)return null;
        boolean onStructure=s.topo.shell().contains(a)||s.topo.collars().contains(a)||s.topo.vats().contains(a)
            ||s.topo.cask().contains(a)||s.housing(a)!=null;
        return onStructure&&ModuleCasings.instrumentSurface(w.getBlockState(a))?s:null;
    }

    static void watch(ItemFrame f){
        if(f.level() instanceof ServerLevel w){
            meters.computeIfAbsent(w,k->Collections.newSetFromMap(new IdentityHashMap<>())).add(f);
        }
    }
    static void forget(ItemFrame f){if(f.level() instanceof ServerLevel w&&meters.containsKey(w))meters.get(w).remove(f);}
    static void note(ServerPlayer p,String s){p.sendOverlayMessage(Component.literal(s));}

    public static void register(){if(registered)return;registered=true;
        UseBlockCallback.EVENT.register((pl,lv,h,hit)->{
            if(!(pl instanceof ServerPlayer p)||!(lv instanceof ServerLevel w)||h!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
            var held=p.getItemInHand(h);var a=hit.getBlockPos();
            if(!(held.is(Items.ITEM_FRAME)||held.is(Items.GLOW_ITEM_FRAME))||!ModuleCasings.instrumentSurface(w.getBlockState(a))||!permits(p,w,a))return InteractionResult.PASS;
            var pos=a.relative(hit.getDirection());Set<UUID> old=new HashSet<>();
            for(var f:w.getEntitiesOfClass(ItemFrame.class,new AABB(pos).inflate(.12)))old.add(f.getUUID());
            newlyPlaced.add(new Pending(w,pos,hit.getDirection(),p.getUUID(),w.getGameTime()+3,old));
            return InteractionResult.PASS;
        });
        ServerTickEvents.END_LEVEL_TICK.register(w->{
            for(var it=newlyPlaced.iterator();it.hasNext();){
                var p=it.next();if(p.w!=w)continue;
                if(w.getGameTime()>p.until){it.remove();continue;}
                for(var f:w.getEntitiesOfClass(ItemFrame.class,new AABB(p.pos).inflate(.12))){
                    if(f.getPos().equals(p.pos)&&f.getDirection()==p.face&&!p.existing.contains(f.getUUID())){
                        if(!data(f).hasAttached(MAKER))data(f).setAttached(MAKER,p.who.toString());
                        watch(f);
                        it.remove();break;
                    }
                }
            }
        });
        ServerEntityEvents.ENTITY_LOAD.register((e,w)->{if(e instanceof ItemFrame f)watch(f);});
        ServerEntityEvents.ENTITY_UNLOAD.register((e,w)->{if(e instanceof ItemFrame f)forget(f);});
        ServerLifecycleEvents.SERVER_STOPPED.register(serv->{newlyPlaced.clear();meters.clear();});

        UseEntityCallback.EVENT.register((pl,lv,h,e,hit)->{
            if(!(pl instanceof ServerPlayer p)||!(lv instanceof ServerLevel w)||h!=InteractionHand.MAIN_HAND||!(e instanceof ItemFrame f))return InteractionResult.PASS;
            var q=backing(f);var s=station(w,q);if(s==null)return InteractionResult.PASS;
            var held=p.getItemInHand(h);
            // If player just inserted a clock into an empty frame on the casing, watch it immediately!
            if(f.getItem().isEmpty()&&held.is(Items.CLOCK)){
                watch(f);
                return InteractionResult.PASS;
            }
            if(!f.getItem().is(Items.CLOCK))return InteractionResult.PASS;
            watch(f);
            // Normal click with empty hand: show live readout without rotating the clock item!
            if(!p.isShiftKeyDown()&&held.isEmpty()){
                int m=effectiveMode(f,s,q);
                int lvl=value(s,m,q);
                int pct=Math.round(lvl*100f/15f);
                note(p,"Манометр ("+MODE_NAMES.get(m)+"): "+pct+"% · давление "+Math.round(s.pressure*100)+"% · жар "+Math.round(s.temperature*100)+"% · готовность "+Math.round(s.progress*100)+"%");
                return InteractionResult.SUCCESS;
            }
            if(!p.isShiftKeyDown())return InteractionResult.PASS;
            if(!held.is(Items.IRON_INGOT)&&!held.is(Items.COMPASS)&&!held.isEmpty())return InteractionResult.PASS;
            if(!permits(p,w,q))return InteractionResult.FAIL;
            if(held.is(Items.IRON_INGOT)){
                String sig=signature(w,s,true);if(sig==null)return InteractionResult.FAIL;
                data(f).setAttached(STAMP,sig);watch(f);
                note(p,"Манометр закреплён на кожухе. Shift+ПКМ компасом или пустой рукой — переключить режим.");
                return InteractionResult.SUCCESS;
            }
            // Shift + Compass or Shift + Empty Hand cycles gauge readout mode (0..3)
            String sig=signature(w,s,true);
            if(sig!=null&&!data(f).hasAttached(STAMP))data(f).setAttached(STAMP,sig);
            int cur=effectiveMode(f,s,q);
            int next=Math.floorMod(cur+1,MODE_NAMES.size());
            data(f).setAttached(MODE,next);
            note(p,"Режим манометра: "+MODE_NAMES.get(next));
            return InteractionResult.SUCCESS;
        });
    }

    static int effectiveMode(ItemFrame f,BrewLabModule.Still s,BlockPos panel){
        if(data(f).hasAttached(MODE))return Math.clamp(data(f).getAttachedOrElse(MODE,0),0,3);
        // Default: boiler casing shows Pressure (0); module casing (barrel/powder/press) shows Fill (1)!
        return s.housing(panel)!=null?1:0;
    }

    public record Meter(BlockPos backing,Direction face,int entity,int mode,int level){}

    static int value(BrewLabModule.Still s,int mode,BlockPos panel){
        if(mode==0)return Math.round(15*Math.clamp(s.pressure,0,1));
        if(mode==3)return Math.round(15*Math.clamp(s.temperature,0,1));
        var h=s.housing(panel);int kind=h==null?0:h.kind();
        if(h!=null&&StillCircuit.node(s.topo,h.core())>=8){
            float fill=s.branch.fill(s,h.core());
            return mode==2?((kind==4?fill>=.75f:fill>0)?15:0):Math.round(15*Math.clamp(fill,0,1));
        }
        float fill=switch(kind){
            case 1->s.barrelFill;
            case 2->s.powderFill;
            case 3->s.rackReady>0?s.rackInfuse:0;
            case 4->s.pressLoaded?(s.pressHits+1)/4f:0;
            default->s.active?s.progress:0;
        };
        if(mode==2){
            boolean ready=switch(kind){
                case 1->s.barrelFill>=.249f;
                case 2->s.powderFill>=.49f;
                case 3->s.rackReady>0&&s.rackInfuse>=.65f;
                case 4->s.pressLoaded&&s.pressHits>=2;
                default->s.pendingUnits>0||s.active&&s.progress>=1;
            };
            return ready?15:0;
        }
        return Math.round(15*Math.clamp(fill,0,1));
    }

    /** R107: discovers BOTH explicitly stamped AND automatically bound ItemFrame+Clock gauges anywhere on the casing! */
    static List<Meter> instruments(ServerLevel w,BrewLabModule.Still s){
        String sign=signature(w,s,false);
        var out=new ArrayList<Meter>();
        var seenEntities=new HashSet<Integer>();
        // 1. Fast path: already-watched item frames in this level
        for(var f:meters.getOrDefault(w,Set.of())){
            if(f.isRemoved()||!f.getItem().is(Items.CLOCK))continue;
            var a=backing(f);
            if(station(w,a)!=s)continue;
            // Respect explicit stamp if attached to a different plant; otherwise auto-bind cleanly!
            String st=data(f).getAttached(STAMP);
            if(st!=null&&sign!=null&&!sign.equals(st))continue;
            if(seenEntities.add(f.getId())){
                int m=effectiveMode(f,s,a);
                out.add(new Meter(a.immutable(),f.getDirection(),f.getId(),m,value(s,m,a)));
            }
        }
        // 2. Bounded AABB discovery around the still's casing AND all module sleeves so frames placed BEFORE assembly work immediately too!
        if(out.size()<32){
            int x0=s.topo.minX(),y0=s.topo.minY(),z0=s.topo.minZ();
            int x1=s.topo.maxX(),y1=s.topo.maxY(),z1=s.topo.maxZ();
            if(s.sleeves!=null){
                for(var sk:s.sleeves)for(var bp:sk.casing()){
                    if(bp.getX()<x0)x0=bp.getX();if(bp.getX()>x1)x1=bp.getX();
                    if(bp.getY()<y0)y0=bp.getY();if(bp.getY()>y1)y1=bp.getY();
                    if(bp.getZ()<z0)z0=bp.getZ();if(bp.getZ()>z1)z1=bp.getZ();
                }
            }
            AABB box=new AABB(x0-1,y0-1,z0-1,x1+2,y1+2,z1+2);
            for(var f:w.getEntitiesOfClass(ItemFrame.class,box)){
                if(f.isRemoved()||!f.getItem().is(Items.CLOCK)||!seenEntities.add(f.getId()))continue;
                var a=backing(f);
                if(station(w,a)!=s)continue;
                String st=data(f).getAttached(STAMP);
                if(st!=null&&sign!=null&&!sign.equals(st))continue;
                watch(f);
                int m=effectiveMode(f,s,a);
                out.add(new Meter(a.immutable(),f.getDirection(),f.getId(),m,value(s,m,a)));
                if(out.size()>=32)break;
            }
        }
        return List.copyOf(out);
    }

    /** A vanilla comparator directly facing a registered exterior gauge reads only that plant. Ambiguous corners are not wired. */
    public static int analog(ServerLevel w,BlockPos panel){
        var s=station(w,panel);if(s==null)return -1;
        int out=-1;
        for(var m:instruments(w,s))if(m.backing.equals(panel)){if(out!=-1)return -1;out=m.level;}
        return out;
    }

    public record Frame(BlockPos anchor,List<Gate> gates,List<Meter> meters) implements CustomPacketPayload{
        public static final Type<Frame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","brew_facade_instruments"));
        public Type<? extends CustomPacketPayload> type(){return ID;}
        public static final StreamCodec<RegistryFriendlyByteBuf,Frame> CODEC=StreamCodec.of(Frame::encode,Frame::decode);
        static void encode(RegistryFriendlyByteBuf b,Frame f){
            b.writeBlockPos(f.anchor);
            b.writeVarInt(Math.min(32,f.gates.size()));
            for(var g:f.gates.stream().limit(32).toList()){b.writeBlockPos(g.pos);b.writeBlockPos(g.cut);b.writeByte(g.receiver);b.writeBoolean(g.open);}
            b.writeVarInt(Math.min(32,f.meters.size()));
            for(var m:f.meters.stream().limit(32).toList()){b.writeBlockPos(m.backing);b.writeByte(m.face.get3DDataValue());b.writeVarInt(m.entity);b.writeByte(m.mode);b.writeByte(m.level);}
        }
        static Frame decode(RegistryFriendlyByteBuf b){
            var a=b.readBlockPos();var gs=new ArrayList<Gate>();var ms=new ArrayList<Meter>();
            int n=b.readVarInt();if(n<0||n>32)throw new IllegalArgumentException("gate count");
            while(n-->0)gs.add(new Gate(b.readBlockPos(),b.readBlockPos(),b.readUnsignedByte(),b.readBoolean()));
            n=b.readVarInt();if(n<0||n>32)throw new IllegalArgumentException("meter count");
            while(n-->0)ms.add(new Meter(b.readBlockPos(),Direction.from3DDataValue(b.readUnsignedByte()),b.readVarInt(),b.readUnsignedByte(),b.readUnsignedByte()));
            return new Frame(a,List.copyOf(gs),List.copyOf(ms));
        }
    }
}
