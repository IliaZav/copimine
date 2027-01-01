package me.copimine.fabric.brew;

import com.mojang.brigadier.CommandDispatcher;
import java.util.*;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.DungeonHabitat;
import me.copimine.fabric.event.OwnedSurfaces;
import me.copimine.fabric.narcotics.BrewRecipeBridge;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Diegetic, zero-GUI, 100%-vanilla-block multiblock brewing laboratory.
 *  - Decorative builds stay dormant (0 CPU) until an ingredient is explicitly added to a heated vat.
 *  - Supports 1..9 cauldron vats, 64-block free-form copper pipes, physical/virtual valves,
 *    submerged/outdoor exhausts, and swappable output modules (barrel, powder tray, smoking rack, tablet press).
 *  - Room Merge merges 20+ stills in a single hangar into one shared room scan and packet stream.
 */
public final class BrewLabModule implements DedicatedServerModInitializer {
    private static BrewLabModule INSTANCE;

    private final Map<BlockPos, Still> stills = new LinkedHashMap<>();
    private final Map<BlockPos, BlockPos> blockToAnchor = new HashMap<>();
    private final BrewCheckpoint checkpoint = new BrewCheckpoint();
    private final BrewRoomManager rooms = new BrewRoomManager();
    private final BrewGolemManager golems = new BrewGolemManager(this);
    private final Random rng = new Random();
    private final Map<UUID, Integer> lastFxActionTick = new HashMap<>();
    private MinecraftServer server;
    private static final java.util.concurrent.atomic.AtomicLong sequence=new java.util.concurrent.atomic.AtomicLong();
    private static long stamp(){return sequence.updateAndGet(v->Math.max(v+1,System.currentTimeMillis()));}
    private final Map<UUID,Long> hintTicks=new HashMap<>();
    private final Map<Site,UUID> pendingLever=new HashMap<>();
    static String batch(long ts){return Long.toUnsignedString(ts,36).toUpperCase(Locale.ROOT);}
    static int water(Still s){
        int n=0;
        for(var v:s.topo.vats())if(s.level.hasChunkAt(v))n=Math.max(n,BrewGraph.waterLevel(s.level.getBlockState(v)));
        return n;
    }
    static boolean lit(Still s){
        for(var p:s.topo.heatBeds()){
            if(!s.level.hasChunkAt(p))continue;
            var st=s.level.getBlockState(p);
            if(BrewGraph.isHeatBlock(st)||((st.is(Blocks.SOUL_SAND)||st.is(Blocks.SOUL_SOIL))&&s.level.getBlockState(p.below()).is(Blocks.SOUL_FIRE)))return true;
        }
        return false;
    }
    static boolean loaded(Still s){
        for(var v:s.topo.vats())if(!s.level.hasChunkAt(v))return false;
        for(var v:s.topo.shell())if(!s.level.hasChunkAt(v))return false;
        for(var v:s.topo.heatBeds())if(!s.level.hasChunkAt(v))return false;
        for(var v:s.topo.pipes())if(!s.level.hasChunkAt(v))return false;
        for(var v:new BlockPos[]{s.topo.valvePos(),s.topo.barrelPos(),s.topo.powderPos(),s.topo.rackPos(),s.topo.pressPos()})
            if(v!=null&&!s.level.hasChunkAt(v))return false;
        return true;
    }
    void readValve(Still s){
        if(!s.topo.hasPhysicalValve())return;
        var pos=s.topo.valvePos();
        var state=s.level.getBlockState(pos);
        if(!BrewGraph.isPhysicalValve(state)||!state.hasProperty(BlockStateProperties.POWERED))return;
        var id=pendingLever.remove(new Site(s.level,pos));
        var support=FactoryFittings.support(pos,state);boolean powered=state.getValue(BlockStateProperties.POWERED)||FactoryFittings.driven(s.level,support,pos);
        if(powered==s.valveOpen)return;
        s.valveOpen=powered;
        // Vanilla player or external block change: user/redstone owns the resulting position.
        s.autoValveOwned=false;s.autoValveNext=s.level.getGameTime()+160;
        onValveToggle(s.level,id==null?null:s.level.getServer().getPlayerList().getPlayer(id),s,pos);
    }

    public static final class Still {
        public final ServerLevel level;
        public BrewGraph.Topology topo;
        int portions=1, pendingUnits, jacket; final BranchSlots branch=new BranchSlots(); final java.util.Map<BlockPos,InlineTaps.Seat> inlineValves=new java.util.LinkedHashMap<>();
        StillCircuit circuit;
        List<FactoryHoppers.Port> hopperPorts=List.of();List<BlockPos> flues=List.of();
        StillCircuit.Port mouth,wheel; List<ModuleCasings.Skin> sleeves=List.of();
        ModuleCasings.Skin housing(BlockPos p){for(var h:sleeves)if(h.casing().contains(p))return h;return null;}
        BlockPos actionValve(){return wheel==null?topo.valvePos():wheel.pos();}
        BlockPos atMachine(BlockPos core){if(core!=null)for(var h:sleeves)if(core.equals(h.core())&&h.hatch()!=null)return h.hatch().pos();return core;}
        boolean ownsWork(BlockPos p){return topo.containsStructureBlock(p)||housing(p)!=null;}
        BlockPos workMouth(){return mouth==null?anchor():mouth.pos();}
        void manifold(BrewGraph.Topology layout){
            topo=layout;
            sleeves=ModuleCasings.views(level,StillCircuit.nodes(layout));gates=InlineTaps.frames(this,layout,sleeves);circuit=StillCircuit.trace(level,layout,sleeves,gates);mouth=StillCircuit.service(level,layout.vats(),layout.shell(),layout.pipes(),layout.valvePos());wheel=StillCircuit.remoteWheel(level,layout.valvePos(),layout.shell(),mouth);
            hopperPorts=FactoryHoppers.locate(this);flues=BrewFlues.find(level,layout.vats(),layout.shell());jacket=0;
            if(layout.pipes().isEmpty())return;
            var frame=toFrame(false);
            if(frame.receivers().isEmpty())return;
            for(var edge:StillFlow.trace(frame).edges())
                if(edge.carries())jacket=Math.max(jacket,Math.min(16,edge.depth()));
        }
        final List<ItemStack> samples=new ArrayList<>();
        public final List<String> ingredientKeys = new ArrayList<>();
        public String recipeId = BrewPalette.RAW_ID;
        public int mixTint = 0x5E9AC7;
        public int targetTint = 0x6AA86D;
        boolean legacyPaidRoute;
        public int fuelTicks = 0;
        public int maxFuelTicks = 2400;
        public float temperature = 0.08f; // 0..1.2
        public float pressure = 0.0f;     // 0..1.2
        public float overstoke = 0.0f;    // 0..100 (triggers 5-TNT blast at 100 when valve closed!)
        public float progress = 0.0f;     // 0..1
        public float cookSeconds = 48f;
        public float quality = 0.55f;     // 0..1
        public boolean valveOpen = false;
        // Kept distinct from valveOpen: never close a valve left open by a real builder.
        public boolean autoValveOwned=false;
        public long autoValveNext=0;
        public int yieldCap = 2;
        public boolean active = false;
        public boolean commissioned = false; boolean legacyLongBank;Set<BlockPos> legacyVats=Set.of();
        List<FactoryFittings.Gate> gates=List.of(); List<FactoryFittings.Meter> lastGauges=List.of(); public String boundsProblem; // rechecked from loaded physical blocks, never persisted
        BlockPos commissionedLeverPos;
        BlockState commissionedLeverState;
        public boolean ruined = false;
        public boolean wrongHeatWarned = false, recipeSoul;
        public int warnCooldown = 0;
        public int boilTimer = 0;
        public int waterBoilTicks = 0;
        public int autoStirDelay = 0;
        public int fuelSaveAccum = 0;
        public int noHeatTicks = 0;
        public float heatCharge = 1.0f; // 1.0 = fresh burner/magma, 0.0 = extinguished (magma -> netherrack!)
        public byte heatKind = BrewPalette.HEAT_CAMPFIRE;
        public int stirNonce = 0, accents, beatChimeMask;
        public long lastStirTick = -100, lastCooling = -100;
        public int finishedTicks, ventPulse;
        public long batchTimestamp,barrelStamp,powderStamp,rackStamp,pressStamp;
        public float barrelQuality,powderQuality,pressQuality,rackQuality;
        public String rackRecipe=BrewPalette.RAW_ID;
        public long lastPress=-100;
        public boolean suspended;
        public long lastTopologyTick = -100;
        public long lastSentTick = -100;

        // Swappable module buffers
        public float barrelFill = 0f;     // 0..1 (4 bottles max per full barrel)
        public int barrelAgingTicks = 0;
        public byte barrelAgingTier = 0;  // 0..3 (I..III)
        public String barrelRecipeId = BrewPalette.RAW_ID;
        public int barrelTint = 0x6AA86D;

        public float powderFill = 0f;     // 0..1 crystalline crust on tray
        public String powderRecipeId = BrewPalette.RAW_ID;
        public int powderTint = 0xE6EEF5;

        public int rackReady;
        public int rackHerbs = 0;         // 0..4 hanging bundles
        public float rackInfuse = 0f;     // 0..1 darkening/absorption
        public int rackTint = 0x4FC45A;

        public boolean pressLoaded = false;
        public int pressHits = 0;         // 0..3 manual strikes
        public String pressRecipeId = BrewPalette.RAW_ID;
        public int pressTint = 0xDCEAF5;

        public Still(ServerLevel level, BrewGraph.Topology topo) {
            this.level = level;
            manifold(topo);
            this.heatKind = detectHeatKind(level, topo);
            this.valveOpen = topo.hasPhysicalValve() && topo.valveOpenFromWorld();
        }

        static byte detectHeatKind(ServerLevel level, BrewGraph.Topology topo) {
            byte best = BrewPalette.HEAT_NONE;
            for (BlockPos hb : topo.heatBeds()) {
                if (!level.hasChunkAt(hb)) continue;
                byte k = BrewPalette.heatSourceKind(level.getBlockState(hb));
                if (k == BrewPalette.HEAT_MAGMA) return BrewPalette.HEAT_MAGMA;
                if (k > best) best = k;
            }
            return best;
        }

        public BlockPos anchor() { return topo.anchor(); }

        boolean hasBatchContents() {
            return !ingredientKeys.isEmpty() || pendingUnits > 0 || !branch.empty()
                || barrelFill > .001f || powderFill > .001f || rackHerbs > 0 || rackReady > 0 || pressLoaded;
        }

        public boolean isSleeping() {
            boolean idle = !hasBatchContents() && !active && fuelTicks <= 0 && temperature <= 0.14f && pressure <= 0.01f;
            if (!idle) return false;
            if (commissioned && lit(this) && water(this) > 0) return false;
            commissioned = false;
            return true;
        }

        public float steamRate() {
            if(!active && ventPulse==0)return 0;
            if(temperature<.25f)return 0;
            float base = Math.max(0f, temperature - 0.25f) * (0.65f + topo.vatCount() * 0.22f);
            if(!active||progress>=1)base=0;
            if(valveOpen)base*=1.12f;
            if(ventPulse>0)base+=.83f*ventPulse/36f;
            if(topo.hasOutdoorExhaust())base*=.60f;
            else if(topo.hasWaterScrubber())base*=.68f;
            if (topo.oxidation() > 0.25f) base *= 1.0f + topo.oxidation() * 0.22f;
            return base;
        }

        public float primaryOutputFill() {
            return switch (topo.primaryOutputKind()) {
                case BrewGraph.OUT_BARREL -> barrelFill;
                case BrewGraph.OUT_POWDER -> powderFill;
                case BrewGraph.OUT_RACK -> rackInfuse;
                case BrewGraph.OUT_PRESS -> pressLoaded ? (0.25f + pressHits * 0.25f) : 0f;
                default -> 0f;
            };
        }

        public BrewWire.StillFrame toFrame(boolean remove) {
            var modules=new ArrayList<BrewWire.Receiver>(4);
            if(topo.barrelPos()!=null)modules.add(new BrewWire.Receiver(topo.barrelPos(),BrewGraph.OUT_BARREL,barrelFill,barrelFill>0?barrelTint:mixTint));
            if(topo.powderPos()!=null)modules.add(new BrewWire.Receiver(topo.powderPos(),BrewGraph.OUT_POWDER,powderFill,powderTint));
            if((BrewGraph.offersHerbs()||rackHerbs>0)&&topo.rackPos()!=null)modules.add(new BrewWire.Receiver(topo.rackPos(),BrewGraph.OUT_RACK,rackInfuse,rackTint));
            if(topo.pressPos()!=null)modules.add(new BrewWire.Receiver(topo.pressPos(),BrewGraph.OUT_PRESS,pressLoaded?.25f+.25f*pressHits:0f,pressTint));
            return new BrewWire.StillFrame(
                topo.anchor(),
                topo.vats(),
                topo.pipes(),
                topo.joints(),
                java.util.stream.Stream.concat(topo.shell().stream(),topo.collars().stream()).distinct().limit(BrewGraph.MAX_SHELL).toList(),
                topo.glass(),
                topo.cask(),
                topo.valvePos(),
                topo.tapPos(),
                valveOpen,
                topo.hasPhysicalValve(),
                topo.primaryOutputPos(),
                topo.primaryOutputKind(),
                primaryOutputFill(),
                barrelAgingTier,
                temperature,
                pressure,
                progress,
                Math.clamp(fuelTicks / (float) maxFuelTicks, 0f, 1f),
                topo.oxidation(),
                active ? mixTint : (barrelFill > 0.01f ? barrelTint : mixTint),
                ingredientKeys.size(),
                topo.soulMode(),
                active,
                remove,
                rackHerbs,
                pressHits,
                water(this),
                stirNonce, accents,
                topo.frontFace(),
                topo.styleKind(),
                topo.hasMixer(), portions,
                List.copyOf(modules),
                topo.hasAutoMixer(),
                ruined,
                heatCharge,samples.stream().limit(6).map(item->net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(item.getItem())).toList()
            );
        }
    }

    public static BrewLabModule instance() { return INSTANCE; }

    public BlockPos nearestStillAnchor(ServerLevel level, BlockPos from) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (Still s : stills.values()) {
            if (s.level != level) continue;
            double d = s.anchor().distSqr(from);
            if (d < bestDist) {
                bestDist = d;
                best = s.anchor();
            }
        }
        return best;
    }

    /** Called by ASM hook in Laboratory.lambda$register$6 so heated brewing cauldrons never open the old GUI. */
    public static boolean interceptLegacyClick(Player player, Level level, BlockPos pos) {
        if (INSTANCE == null || !(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
            return false;
        }
        // Check if this cauldron is already part of an active still OR has heat underneath -> handle diegetically!
        Still existing = INSTANCE.findStillAt(sl, pos);
        if (existing != null) {
            INSTANCE.handleInteract(sp, sl, pos, InteractionHand.MAIN_HAND, sp.getMainHandItem());
            return true;
        }
        if (BrewGraph.isCauldron(sl.getBlockState(pos))) {
            BrewGraph.Topology t = BrewGraph.scan(sl, pos);
            if (t != null && !t.heatBeds().isEmpty()) {
                if (sp.isShiftKeyDown() && sp.getMainHandItem().isEmpty()) {
                    INSTANCE.handleInteract(sp, sl, pos, InteractionHand.MAIN_HAND, sp.getMainHandItem());
                    return true;
                }
                INSTANCE.sendHint(sp, "Shift+ПКМ железным слитком по котлу — проверить и запустить завод");
                sl.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.45f, 1.15f);
                return true;
            }
        }
        return false;
    }

    @Override
    public void onInitializeServer() {
        INSTANCE = this;
        BrewAir.register();
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {this.server=s;rooms.restore(s);checkpoint.open(s,reserves);});
        ServerLifecycleEvents.AFTER_SAVE.register((s,flush,force)->checkpoint.save(s,stills.values(),reserves));
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            checkpoint.save(s,stills.values(),reserves);checkpoint.online=false;
            rooms.save(s);hintTicks.clear();pendingLever.clear();
            stills.clear();
            blockToAnchor.clear();
            rooms.clear();
            golems.clear();
            reserves.clear();lastFxActionTick.clear();previews.clear();edits.clear();
            this.server = null;
        });
        golems.register();
        ServerTickEvents.END_SERVER_TICK.register(this::onTick);
        UseBlockCallback.EVENT.register(this::onUseBlock);
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
            if (world instanceof ServerLevel sl) {
                rooms.markDirtyNear(sl, pos);changed(sl,pos);
                Still s = findStillAt(sl, pos);
                if (s != null) {
                    s.lastTopologyTick = -100;
                    refreshTopology(s, sl.getGameTime());
                    if (stills.get(s.anchor()) == s && !lit(s)) {
                        s.commissioned = false;
                        s.boilTimer = 0;
                        s.overstoke = 0f;
                        sl.playSound(null, s.anchor(), SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.BLOCKS, 0.85f, 0.90f);
                        if (s.temperature > 0.25f) {
                            sl.playSound(null, s.anchor(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.55f, 1.35f);
                        }
                        boolean hasOutputs = s.hasBatchContents();
                        if (!s.active && !hasOutputs) {
                            s.fuelTicks = 0;
                            removeStill(s);
                            if (player instanceof ServerPlayer sp) {
                                sendHint(sp, "Установка отключена (источник жара убран)");
                            }
                        } else {
                            broadcastStill(s, false);
                            if (player instanceof ServerPlayer sp) {
                                sendHint(sp, "Источник жара убран · установка остывает и выключится");
                            }
                        }
                    }
                }
            }
        });
        CommandRegistrationCallback.EVENT.register(this::registerCommands);
        System.out.println("COPIMINE_BREW_LAB_READY mode=vanilla_multiblock room_merge=true max_vats=" + BrewGraph.MAX_VATS);
    }

    private void registerCommands(CommandDispatcher<CommandSourceStack> disp,
                                  net.minecraft.commands.CommandBuildContext ctx,
                                  Commands.CommandSelection sel) {
        disp.register(Commands.literal("cmbrew")
            .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
            .then(Commands.literal("status").executes(c -> {
                c.getSource().sendSuccess(() -> Component.literal(
                    "BrewLab: stills=" + stills.size() + " rooms=" + rooms.rooms().size()
                        + " blasts=" + rooms.queuedBlastCount()), false);
                return 1;
            }))
            .then(Commands.literal("cool").executes(c -> {
                int n = 0;
                for (Still s : stills.values()) {
                    s.pressure = 0f; s.overstoke = 0f; s.temperature = 0.2f; n++;
                }
                int count = n;
                c.getSource().sendSuccess(() -> Component.literal("Охлаждено установок: " + count), false);
                return 1;
            }))
            .then(Commands.literal("wash").executes(c -> {
                for (BrewRoomManager.Room r : rooms.rooms()) r.residues.clear(); rooms.changed=true;
                c.getSource().sendSuccess(() -> Component.literal("Весь налёт очищен."), false);
                return 1;
            }))
        );
    }

    private Still findStillAt(ServerLevel level, BlockPos pos) {
        BlockPos anchor = blockToAnchor.get(pos);
        if (anchor != null) {
            Still s = stills.get(anchor);
            if (s != null && s.level == level) return s;
        }
        return null;
    }

    /** Shared *functional* cells are a build error, not authorization for whichever anchor was ticked last. */
    private boolean sharesCircuit(ServerLevel level,BrewGraph.Topology t,Still self) {
        if(stills.size()< (self==null?1:2))return false;
        var cells=new HashSet<BlockPos>(t.pipes());cells.addAll(t.vats());cells.addAll(StillCircuit.nodes(t).values());
        for(var p:cells){var owner=findStillAt(level,p);if(owner!=null&&owner!=self&&owner.commissioned&&(owner.topo.pipes().contains(p)||owner.topo.vats().contains(p)||StillCircuit.nodes(owner.topo).containsValue(p)||owner.housing(p)!=null))return true;}
        return false;
    }

    private Still getOrCreateStill(ServerLevel level, BlockPos cauldronPos, long nowTick) {
        Still existing = findStillAt(level, cauldronPos);
        if (existing != null) return existing;
        if(checkpoint.reserved(level,cauldronPos))return null;
        BrewGraph.Topology topo = BrewGraph.scan(level, cauldronPos);
        if (topo == null || topo.heatBeds().isEmpty() || sharesCircuit(level,topo,null)) return null;
        for(var vat:topo.vats()){
            var existingVat=findStillAt(level,vat);
            if(existingVat!=null){
                refreshTopology(existingVat,nowTick);
                return findStillAt(level,cauldronPos);
            }
        }
        Still byAnchor = stills.get(topo.anchor());
        if (byAnchor != null && byAnchor.level == level) {
            byAnchor.manifold(topo);
            indexStill(byAnchor);
            return byAnchor;
        }
        if(byAnchor!=null)return null;
        Still s = new Still(level, topo);
        var saved=reserves.remove(new Site(level,topo.heatBeds().getFirst()));
        if(saved!=null&&saved.kind==s.heatKind){s.heatCharge=saved.charge;s.fuelTicks=saved.fuel;}
        s.lastTopologyTick = nowTick;
        stills.put(topo.anchor(), s);
        indexStill(s);
        rooms.attachOrMerge(level, topo.anchor(), topo.exhausts(), nowTick);
        return s;
    }

    boolean installCheckpoint(Still s){
        if(stills.containsKey(s.anchor())||!loaded(s)||sharesCircuit(s.level,s.topo,null))return false;
        stills.put(s.anchor(),s);indexStill(s);rooms.attachOrMerge(s.level,s.anchor(),s.topo.exhausts(),s.level.getGameTime());
        sequence.accumulateAndGet(Math.max(Math.max(s.batchTimestamp,s.barrelStamp),Math.max(Math.max(s.rackStamp,s.powderStamp),s.pressStamp)),Math::max);return true;
    }

    private void indexStill(Still s) {
        forget(s);
        blockToAnchor.entrySet().removeIf(e -> e.getValue().equals(s.anchor()));
        for (BlockPos p : s.topo.vats()) blockToAnchor.put(p, s.anchor());
        for (BlockPos p : s.topo.pipes()) blockToAnchor.put(p, s.anchor());
        for (BlockPos p : s.topo.collars()) blockToAnchor.put(p, s.anchor());
        for (BlockPos p : s.topo.shell()) blockToAnchor.put(p, s.anchor());
        for (BlockPos p : s.topo.glass()) blockToAnchor.put(p, s.anchor());
        for (BlockPos p : s.topo.cask()) blockToAnchor.put(p, s.anchor());
        for (BlockPos p : s.topo.heatBeds()) blockToAnchor.put(p, s.anchor());
        for(var a:s.topo.branches())blockToAnchor.putIfAbsent(a.core(),s.anchor());
        for (var h:s.sleeves) for(var p:h.casing())blockToAnchor.putIfAbsent(p,s.anchor());
        if (s.topo.valvePos() != null) blockToAnchor.put(s.topo.valvePos(), s.anchor());
        if (s.topo.tapPos() != null) blockToAnchor.put(s.topo.tapPos(), s.anchor());
        if (s.topo.barrelPos() != null) blockToAnchor.put(s.topo.barrelPos(), s.anchor());
        if (s.topo.powderPos() != null) blockToAnchor.put(s.topo.powderPos(), s.anchor());
        if (s.topo.rackPos() != null) blockToAnchor.put(s.topo.rackPos(), s.anchor());
        if (s.topo.pressPos() != null) blockToAnchor.put(s.topo.pressPos(), s.anchor());
    }

    record Reserve(byte kind,float charge,int fuel){}
    private final Map<Site,Reserve> reserves=new LinkedHashMap<>();
    private boolean dismantle(ServerPlayer player,Still s){
        if(s.active || s.hasBatchContents()){
            sendHint(player,"Сначала забери продукцию или слей смесь ведром с Shift");
            return false;
        }
        if(s.pressure>.25f){sendHint(player,"Открой вентиль и дай давлению упасть");return false;}
        if(!s.topo.heatBeds().isEmpty()){
            if(reserves.size()>=1024)reserves.remove(reserves.keySet().iterator().next());
            reserves.put(new Site(s.level,s.topo.heatBeds().getFirst()),new Reserve(s.heatKind,s.heatCharge,s.fuelTicks));
        }
        // Return the original lever (side, attachment and powered state). Never overwrite a builder's replacement.
        restoreOwnedValve(s);
        InlineTaps.refund(player,s);
        golems.detach(s);
        removeStill(s);
        s.level.playSound(null,s.anchor(),SoundEvents.COPPER_BULB_TURN_OFF,SoundSource.BLOCKS,.75f,.9f);
        sendHint(player,"Разобрано · перестрой блоки и нажми Shift + ПКМ железным слитком по котлу");
        return true;
    }

    static void rememberValve(Still s) {
        BlockPos p=s.topo.valvePos();
        if (!s.topo.hasPhysicalValve() || p==null || !s.level.hasChunkAt(p)) return;
        var state=s.level.getBlockState(p);
        if (!state.is(Blocks.LEVER)) return;
        s.commissionedLeverPos=p.immutable();
        s.commissionedLeverState=state;
    }
    static void restoreOwnedValve(Still s) {
        var p=s.commissionedLeverPos;
        var initial=s.commissionedLeverState;
        if(p==null||initial==null||!s.level.hasChunkAt(p))return;
        var current=s.level.getBlockState(p);
        if(!current.is(Blocks.LEVER)||!initial.is(Blocks.LEVER))return;
        var power=BlockStateProperties.POWERED;
        if(current.getValue(power).equals(initial.getValue(power)))return;
        if(!current.setValue(power,initial.getValue(power)).equals(initial))return;
        // LeverBlock.pull (not just setBlock) also notifies the attached support/redstone.
        ((net.minecraft.world.level.block.LeverBlock)current.getBlock()).pull(current,s.level,p,null);
    }

    private void removeStill(Still s) {
        if (s.topo.valvePos() != null) pendingLever.remove(new Site(s.level, s.topo.valvePos()));
        stills.remove(s.anchor());
        blockToAnchor.entrySet().removeIf(e -> e.getValue().equals(s.anchor()));
        rooms.detachStill(s.anchor());
        broadcastStill(s, true);
    }

    private void refreshTopology(Still s, long nowTick) {
        BlockPos seed = null;
        for (BlockPos v : s.topo.vats()) {
            if (s.level.hasChunkAt(v) && BrewGraph.isCauldron(s.level.getBlockState(v))) {
                seed = v; break;
            }
        }
        if (seed == null) {
            removeStill(s);
            return;
        }
        BrewGraph.Topology next = BrewGraph.scan(s.level, seed);
        if (next == null) {
            removeStill(s);
            return;
        }
        s.boundsProblem=sharesCircuit(s.level,next,s)?"Одна труба у двух заводов · раздели линии":BrewGraph.limitReason(s.level,next,s.legacyLongBank&&s.legacyVats.equals(Set.copyOf(next.vats())));
        if(s.boundsProblem!=null){s.lastTopologyTick=nowTick;return;} // keep original identity, ingredients and output buffers
        if(!s.branch.valid(next)||(s.barrelFill>.001f&&!Objects.equals(s.topo.barrelPos(),next.barrelPos())) ||
           (s.powderFill>.001f&&!Objects.equals(s.topo.powderPos(),next.powderPos())) ||
           (s.pressLoaded&&!Objects.equals(s.topo.pressPos(),next.pressPos())) ||
           ((s.rackHerbs>0||s.rackReady>0)&&!Objects.equals(s.topo.rackPos(),next.rackPos()))){
            s.boundsProblem="Партия сохранена · восстанови трубу к загруженному модулю";s.lastTopologyTick=nowTick;return;
        }
        BlockPos oldAnchor = s.anchor();
        if(!Objects.equals(s.topo.barrelPos(),next.barrelPos())){s.barrelFill=0;s.barrelAgingTicks=0;s.barrelAgingTier=0;}
        if(!Objects.equals(s.topo.powderPos(),next.powderPos()))s.powderFill=0;
        if(!Objects.equals(s.topo.rackPos(),next.rackPos())){s.rackReady=0;s.rackHerbs=0;s.rackInfuse=0;}
        if(!Objects.equals(s.topo.pressPos(),next.pressPos())){s.pressLoaded=false;s.pressHits=0;}
        if (!oldAnchor.equals(next.anchor()) && stills.containsKey(next.anchor())) {
            s.boundsProblem = "Котёл занят другой установкой · раздели линии";
            s.lastTopologyTick = nowTick;
            return;
        }
        if(!oldAnchor.equals(next.anchor())){
            broadcastStill(s,true);
            blockToAnchor.entrySet().removeIf(e->e.getValue().equals(oldAnchor));

        }
        if(s.active && s.progress<1 && s.ingredientKeys.size()>=3 && next.soulMode()!=s.recipeSoul&&!next.heatBeds().isEmpty()){
            resolveRecipe(s,next.soulMode(),s.mixTint);
        }
        boolean valveChanged = !Objects.equals(s.topo.valvePos(), next.valvePos());
        if (valveChanged) {
            if (s.topo.valvePos() != null) pendingLever.remove(new Site(s.level, s.topo.valvePos()));
            s.valveOpen = false;
            s.autoValveOwned = false;
            s.autoValveNext = nowTick + 160;
            s.commissionedLeverPos = null;
            s.commissionedLeverState = null;
        }
        s.manifold(next);
        if (valveChanged && s.commissioned) rememberValve(s);
        byte refreshedHeat = Still.detectHeatKind(s.level, next);
        if (refreshedHeat != BrewPalette.HEAT_NONE) {
            if (refreshedHeat != s.heatKind && s.heatCharge <= 0.05f) s.heatCharge = 1.0f;
            s.heatKind = refreshedHeat;
        }
        s.lastTopologyTick = nowTick;
        if (!oldAnchor.equals(next.anchor())) {
            stills.remove(oldAnchor);
            rooms.detachStill(oldAnchor);
            stills.put(next.anchor(), s);
            rooms.attachOrMerge(s.level, next.anchor(), next.exhausts(), nowTick);
        }
        if (next.hasPhysicalValve()) {
            readValve(s);
        }
        indexStill(s);
    }

    private InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }
        if (!AuthModule.isAuthenticated(sp)) return InteractionResult.PASS;
        if(level instanceof ServerLevel w && BrewAir.clean(sp,w,hit,hand))return InteractionResult.SUCCESS;
        BlockPos pos = hit.getBlockPos();
        if (!level.hasChunkAt(pos)) return InteractionResult.PASS;
        var held=sp.getItemInHand(hand);
        var world=(ServerLevel)level;
        if(BrewBlueprintModule.isBlueprintItem(held))return InteractionResult.PASS;
        var physical=findStillAt(world,pos);
        if(physical!=null&&physical.commissioned&&(held.isEmpty()||held.is(Items.LEVER))&&InlineTaps.candidate(physical,pos)){
            var res=InlineTaps.interact(sp,world,hit,physical,held);if(res!=InteractionResult.PASS){if(res==InteractionResult.SUCCESS){physical.manifold(physical.topo);broadcastStill(physical,false);}return res;}}
        boolean input=physical!=null && (BrewGraph.isCauldron(level.getBlockState(pos)) || physical.mouth!=null&&physical.mouth.pos().equals(pos)) && recipeInput(held);
        if(!input&&(held.is(Items.CAULDRON)||(held.getItem() instanceof net.minecraft.world.item.BlockItem item && component(item.getBlock().defaultBlockState())))){
            changed(world,pos.relative(hit.getDirection()));
            changed(world,pos);
            return InteractionResult.PASS;
        }
        if(BrewGraph.isPhysicalValve(level.getBlockState(pos))||held.is(Items.WATER_BUCKET)||held.is(Items.LEVER)||held.is(Items.ITEM_FRAME)||held.is(Items.GLOW_ITEM_FRAME)||held.is(Items.CLOCK)){
            changed(world,pos.relative(hit.getDirection()));
            changed(world,pos);
        }
        return handleInteract(sp,world,pos,hand,held);
    }

    /** A dual-purpose item takes the ingredient port when it extends the *actual* paid recipe.
     * E.g. the fourth component of Ashveil must not be interpreted as a stirring tool. */
    static boolean nextIngredient(Still s,String key){
        if(s==null||key==null||key.isEmpty()||s.ingredientKeys.isEmpty()||s.portions!=1||s.progress>=1)return false;
        for(var keys:me.copimine.fabric.narcotics.BrewCatalogLookup.enabledRecipes(s.topo.soulMode())){
            var left=new ArrayList<>(keys);boolean prefix=true;for(String used:s.ingredientKeys)if(!left.remove(used)){prefix=false;break;}
            if(prefix&&left.contains(key))return true;
        }
        return false;
    }
    static boolean copperIngredient(Still s){return nextIngredient(s,"copper_ingot");}
    static int completedUnits(Still s){
        int magma=s.heatKind==BrewPalette.HEAT_MAGMA&&s.heatCharge>=.25f&&!s.ruined&&Integer.bitCount(s.accents)>=2?1:0;
        return s.pendingUnits>0?s.pendingUnits:Math.clamp(s.yieldCap+magma,1,7);
    }

    static boolean recipeInput(ItemStack stack){
        if(stack.isEmpty())return false;
        String key=BrewRecipeBridge.ingredientKey(stack);
        if(key.isEmpty())return false;
        for(boolean soul:new boolean[]{false,true})
            for(var keys:me.copimine.fabric.narcotics.BrewCatalogLookup.enabledRecipes(soul))
                if(keys.contains(key))return true;
        return false;
    }

    private InteractionResult handleInteract(ServerPlayer sp, ServerLevel sl, BlockPos pos,
                                             InteractionHand hand, ItemStack stack) {
        long nowTick = sl.getGameTime();
        // Debounce double-firing inside 2 ticks.
        Integer last = lastFxActionTick.get(sp.getUUID());
        if(sp.isSpectator())return InteractionResult.PASS;
        if (last!=null && Math.abs((int)(nowTick-last))<2 && findStillAt(sl,pos)!=null)return InteractionResult.SUCCESS;

        BlockState state = sl.getBlockState(pos);

        var housingOwner=findStillAt(sl,pos);
        if(housingOwner!=null&&!BrewGraph.isCauldron(state)){
            var part=housingOwner.housing(pos);
            if(part!=null){
                if(housingOwner.lastTopologyTick!=nowTick)refreshTopology(housingOwner,nowTick);
                if(housingOwner.boundsProblem!=null){sendHint(sp,housingOwner.boundsProblem);return InteractionResult.SUCCESS;}
                part=housingOwner.housing(pos);if(part==null)return InteractionResult.PASS;
                if(part.hatch()!=null && pos.equals(part.hatch().pos())&&!stack.is(Items.IRON_INGOT))return handleInteract(sp,sl,part.core(),hand,stack);
                if(stack.isEmpty() && (part.windows().containsKey(pos) || part.hatch()!=null&&pos.equals(part.hatch().pos()))){sendHint(sp,inspect(housingOwner,part.core()));return InteractionResult.SUCCESS;}
                return InteractionResult.PASS;
            }
        }
        if(!BrewGraph.isCauldron(state) && !stack.isEmpty() && !stack.is(Items.BRUSH) && !stack.is(Items.PAPER)) {
            var owner=findStillAt(sl,pos);
            if(owner!=null && owner.mouth!=null && pos.equals(owner.mouth.pos())){
                if(owner.lastTopologyTick!=nowTick)refreshTopology(owner,nowTick);
                if(owner.boundsProblem!=null){sendHint(sp,owner.boundsProblem);return InteractionResult.SUCCESS;}
                if(owner.mouth!=null && pos.equals(owner.mouth.pos())){
                    if(!sp.isShiftKeyDown()&&BrewPalette.heatChargeGain(owner.heatKind,stack)>0&&!nextIngredient(owner,BrewRecipeBridge.ingredientKey(stack)) && !owner.topo.heatBeds().isEmpty())
                        return handleInteract(sp,sl,owner.topo.heatBeds().getFirst(),hand,stack);
                    return handleInteract(sp,sl,owner.anchor(),hand,stack);
                }
            }else if(sp.isShiftKeyDown()&&stack.is(Items.IRON_INGOT)&&BrewGraph.isStrongShell(state)){
                var t=owner!=null?owner.topo:BrewFactoryInspection.locate(sl,pos);
                if(BrewFactoryInspection.owns(t,pos)){
                    var m=BrewFactoryInspection.service(sl,t);
                    if(owner==null&&m!=null&&pos.equals(m.pos()))return handleInteract(sp,sl,t.anchor(),hand,stack);
                    // Wrong side of a recognized housing is not a silent vanilla no-op.
                    // Keep the single service port, never commission or dismantle from arbitrary walls.
                    sendHint(sp,owner!=null&&owner.commissioned?
                        "Завод запущен. Для обслуживания: "+BrewFactoryInspection.activationHint(sl,t):
                        BrewFactoryInspection.activationHint(sl,t));
                    return InteractionResult.SUCCESS;
                }
            }
        }
        // 1. Wash soot/condensation with wet sponge / sponge / water bucket on any stained wall.
        if((stack.is(Items.BRUSH)||stack.is(Items.PAPER))&&!BrewGraph.isCauldron(state)){
            var res=rooms.sample(sl,pos);
            if(res!=null){
                var item=new ItemStack(Items.PAPER);
                var tag=new CompoundTag();
                tag.putString("cm_brew_batch",batch(res.timestamp()));
                tag.putLong("cm_brew_timestamp",res.timestamp());
                tag.putString("cm_brew_id",res.recipe());
                tag.putString("cm_brew_form","residue");
                item.set(DataComponents.CUSTOM_NAME,Component.literal("Проба налёта · #"+batch(res.timestamp())));
                item.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
                item.set(DataComponents.LORE,new ItemLore(List.of(Component.literal(res.recipe()),Component.literal(java.time.Instant.ofEpochMilli(res.timestamp()).toString()))));
                if(stack.is(Items.PAPER)&&!sp.getAbilities().instabuild)stack.shrink(1);
                giveOrDrop(sp,item);
                sl.playSound(null,pos,SoundEvents.BRUSH_GRAVEL_COMPLETED,SoundSource.BLOCKS,.8f,1.3f);
                lastFxActionTick.put(sp.getUUID(),(int)nowTick);
                return InteractionResult.SUCCESS;
            }
        }
        if (BrewPalette.isWashItem(stack) && !BrewGraph.isCauldron(state)) {
            int cleaned = rooms.washResidueNear(sl, pos);
            if (cleaned > 0) {
                lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                sl.playSound(null, pos, SoundEvents.SPONGE_ABSORB, SoundSource.BLOCKS, 0.9f, 1.1f);
                sendEvent(sl, pos, BrewWire.EV_WASH, 0x9AD8FF, 1.0f, 0);
                sendHint(sp, "Смыто пятен налёта: " + cleaned);
                return InteractionResult.SUCCESS;
            }
        }

        Still s = findStillAt(sl, pos);
        if(s==null&&BrewGraph.isCauldron(state)){
            for(var side:Direction.Plane.HORIZONTAL){
                var neighbor=findStillAt(sl,pos.relative(side));
                if(neighbor==null||!neighbor.commissioned||!loaded(neighbor))continue;
                refreshTopology(neighbor,nowTick);s=findStillAt(sl,pos);
                if(s!=null)break;
            }
        }
        if(s==null&&stack.isEmpty()&&!sp.isShiftKeyDown()){
            var preview=previewAt(sl,pos);
            if(preview!=null&&preview.topo.shell().contains(pos)&&!pos.equals(preview.topo.valvePos())){
                sendHint(sp,"Собрано · чаны "+preview.topo.vatCount()+"/25 · трубы "+preview.topo.pipeSpan()+"/64 · "+(water(preview)==0?"Налей воду":"Shift+ПКМ железным слитком по котлу"));
                return InteractionResult.SUCCESS;
            }
        }
        if(s!=null){
            if(!loaded(s))return InteractionResult.FAIL;
            if(s.lastTopologyTick!=nowTick)refreshTopology(s,nowTick);
            if(s.boundsProblem!=null){sendHint(sp,s.boundsProblem);return InteractionResult.SUCCESS;}
            s=findStillAt(sl,pos);
        }
        if (s != null) {
            if(sp.isShiftKeyDown()&&stack.is(Items.IRON_INGOT)&&s.commissioned && (s.topo.vats().contains(pos)||s.mouth!=null&&s.mouth.pos().equals(pos))){
                lastFxActionTick.put(sp.getUUID(),(int)nowTick);
                dismantle(sp,s);
                return InteractionResult.SUCCESS;
            }
            if(s.wheel!=null&&pos.equals(s.wheel.pos())&&(stack.isEmpty()||BrewPalette.isWrenchOrValveItem(stack))&&!sp.isShiftKeyDown()){
                golemSetValve(s,!s.valveOpen);s.autoValveOwned=false;lastFxActionTick.put(sp.getUUID(),(int)nowTick);return InteractionResult.SUCCESS;
            }
            if (s.topo.hasPhysicalValve() && pos.equals(s.topo.valvePos())) {
                pendingLever.put(new Site(sl,pos.immutable()),sp.getUUID());
                return InteractionResult.PASS;
            }
            if((stack.isEmpty() || (stack.is(Items.IRON_INGOT) && BrewGraph.isCauldron(state))) && sp.isShiftKeyDown()){
                if (!s.commissioned && stack.is(Items.IRON_INGOT)) {
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    if(!lit(s)||water(s)==0){sendHint(sp,"Восстанови жар и воду, затем собери завод");return InteractionResult.SUCCESS;}
                    if(s.heatCharge<=.0001f)s.heatCharge=.05f;
                    s.active=s.ingredientKeys.size()>=3;
                    commissionStill(sp, sl, s, pos);
                    return InteractionResult.SUCCESS;
                }
                sendHint(sp,inspect(s,pos));
                return InteractionResult.SUCCESS;
            }
            if (!(s.topo.vats().contains(pos)&&stack.is(Items.COPPER_INGOT)&&copperIngredient(s))&&!s.topo.hasPhysicalValve() && (pos.equals(s.topo.valvePos())
                || (s.anchor().equals(s.topo.valvePos()) && s.topo.vats().contains(pos)))
                && (BrewGraph.isCauldron(state) ? stack.is(Items.COPPER_INGOT) : BrewPalette.isWrenchOrValveItem(stack))) {
                s.valveOpen = !s.valveOpen;
                lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                onValveToggle(sl, sp, s, pos);
                return InteractionResult.SUCCESS;
            }
            if(stack.isEmpty()&&s.topo.shell().contains(pos)&&!pos.equals(s.topo.barrelPos())&&!pos.equals(s.topo.pressPos())&&!pos.equals(s.topo.powderPos())&&!pos.equals(s.topo.rackPos())){
                sendHint(sp,"Давление "+Math.round(s.pressure*100)+"% · жар "+Math.round(s.temperature*100)
                    +"% · клапан "+(s.valveOpen?"открыт":"закрыт")+" · готовность "+Math.round(100*s.progress)+"%");
                return InteractionResult.SUCCESS;
            }
            if(s.topo.branches().stream().anyMatch(edge->pos.equals(edge.core()))){if(!currentRoute(s,nowTick))return InteractionResult.FAIL;
                var rr=s.branch.use(this,s,pos,sp,stack,nowTick);if(rr!=InteractionResult.PASS)broadcastStill(s,false);return rr;}
            // Barrel output: bottle finished distillate with aging bonus!
            if (pos.equals(s.topo.barrelPos())) {
                if (stack.is(Items.GLASS_BOTTLE) && s.barrelFill >= 0.24f) {
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    if (!sp.getAbilities().instabuild) stack.shrink(1);
                    ItemStack bottle = buildProductStack(s.barrelRecipeId, BrewGraph.OUT_BARREL, s.barrelAgingTier, s.barrelQuality, s.barrelStamp);
                    giveOrDrop(sp, bottle);
                    s.barrelFill = Math.max(0f, s.barrelFill - 0.25f);
                    if (s.barrelFill < 0.05f) { s.barrelAgingTicks = 0; s.barrelAgingTier = 0; }
                    sl.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0f, 0.95f + s.barrelAgingTier * 0.12f);
                    sendEvent(sl, pos, BrewWire.EV_BOTTLE, s.barrelTint, 1.0f + s.barrelAgingTier * 0.2f, 0);
                    sendHint(sp, "Налито: " + BrewPalette.displayName(s.barrelRecipeId)
                        + (s.barrelAgingTier > 0 ? " " + BrewPalette.agingRoman(s.barrelAgingTier) : ""));
                    broadcastStill(s, false);
                    return InteractionResult.SUCCESS;
                }
                if (s.barrelFill > 0.01f) {
                    sendHint(sp, "Бочка: " + Math.round(s.barrelFill * 100) + "% · выдержка "
                        + (s.barrelAgingTier == 0 ? "свежее" : BrewPalette.agingRoman(s.barrelAgingTier))
                        + " (ПКМ пустой бутылкой)");
                    return InteractionResult.SUCCESS;
                }
            }
            // Powder evaporation tray: scrape crystallized crust.
            if (pos.equals(s.topo.powderPos()) && s.powderFill >= 0.45f && BrewPalette.isScrapeTool(stack)) {
                lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                ItemStack out = buildProductStack(s.powderRecipeId, BrewGraph.OUT_POWDER, (byte) 0, s.powderQuality, s.powderStamp);
                giveOrDrop(sp, out);
                s.powderFill = Math.max(0f, s.powderFill - 0.50f);
                sl.playSound(null, pos, SoundEvents.BRUSH_GRAVEL_COMPLETED, SoundSource.BLOCKS, 1.0f, 1.25f);
                sendEvent(sl, pos, BrewWire.EV_SCRAPE, s.powderTint, 1.0f, 0);
                sendHint(sp, "Соскоблен порошок: " + BrewPalette.displayName(s.powderRecipeId));
                broadcastStill(s, false);
                return InteractionResult.SUCCESS;
            }
            // Smoking rack: hang herbs, or roll infused herbs with paper!
            if (pos.equals(s.topo.rackPos())&&(BrewGraph.offersHerbs()||s.rackHerbs>0)) {
                if (BrewGraph.offersHerbs() && BrewPalette.isSmokeHerb(stack) && s.rackHerbs < 4 && s.rackReady==0) {
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    if (!sp.getAbilities().instabuild) stack.shrink(1);
                    s.rackHerbs++;
                    s.rackTint = BrewPalette.blendTint(s.rackTint, BrewPalette.ingredientTint(stack), 0.5f);
                    sl.playSound(null, pos, SoundEvents.BRUSH_SAND, SoundSource.BLOCKS, 0.8f, 1.15f);
                    sendEvent(sl, pos, BrewWire.EV_HANG, s.rackTint, 0.8f, 0);
                    sendHint(sp, "Подвешено на сушилку: " + s.rackHerbs + "/4");
                    broadcastStill(s, false);
                    return InteractionResult.SUCCESS;
                }
                if (stack.is(Items.PAPER) && s.rackReady > 0 && s.rackInfuse >= 0.65f) {
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    if (!sp.getAbilities().instabuild) stack.shrink(1);
                    s.rackHerbs--;s.rackReady--;
                    if (s.rackReady == 0) s.rackInfuse = 0f;
                    ItemStack blend = buildProductStack(s.rackRecipe, BrewGraph.OUT_RACK, (byte) 0, s.rackQuality, s.rackStamp);
                    giveOrDrop(sp, blend);
                    sl.playSound(null, pos, SoundEvents.BRUSH_SAND_COMPLETED, SoundSource.BLOCKS, 0.9f, 1.3f);
                    sendEvent(sl, pos, BrewWire.EV_ROLL, s.mixTint, 1.0f, 0);
                    sendHint(sp, "Скручена курительная смесь!");
                    broadcastStill(s, false);
                    return InteractionResult.SUCCESS;
                }
            }
            // Tablet press (anvil / smithing table): load binder/powder, then 3 manual hammer strikes!
            if (pos.equals(s.topo.pressPos())) {
                if (!s.pressLoaded && pressInput(stack)) {
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    s.pressLoaded = true;
                    s.pressHits = 0;
                    var material=stack.get(DataComponents.CUSTOM_DATA);
                    var trace=material==null?new CompoundTag():material.copyTag();
                    s.pressRecipeId=trace.getStringOr("cm_brew_id",BrewPalette.ZHUZEVO_ID);
                    s.pressStamp=trace.getLongOr("cm_brew_timestamp",stamp());
                    s.pressQuality=trace.getIntOr("cm_brew_quality",50)/100f;
                    if (!sp.getAbilities().instabuild) stack.shrink(1);
                    s.pressTint = s.mixTint;
                    sl.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.7f, 1.35f);
                    sendEvent(sl, pos, BrewWire.EV_PRESS, s.pressTint, 0.35f, 0);
                    sendHint(sp, "Загружено в пресс: ударь ПКМ ещё 3 раза");
                    broadcastStill(s, false);
                    return InteractionResult.SUCCESS;
                }
                if (s.pressLoaded) {
                    if(s.pressHits>=2&&FactoryHoppers.presentOutput(s,4)&&!FactoryHoppers.room(s,4,buildProductStack(s.pressRecipeId,BrewGraph.OUT_PRESS,(byte)0,s.pressQuality,s.pressStamp))){sendHint(sp,"Выход пресса заполнен или заблокирован");return InteractionResult.SUCCESS;}
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    if(nowTick-s.lastPress<9)return InteractionResult.SUCCESS;
                    s.lastPress=nowTick;
                    s.pressHits++;
                    sl.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.9f, 0.9f + s.pressHits * 0.16f);
                    sendEvent(sl, pos, BrewWire.EV_PRESS, s.pressTint, 0.5f + s.pressHits * 0.25f, 0);
                    if (s.pressHits >= 3) {
                        s.pressLoaded = false;
                        s.pressHits = 0;
                        ItemStack pills = buildProductStack(s.pressRecipeId, BrewGraph.OUT_PRESS, (byte) 0, s.pressQuality, s.pressStamp);
                        pills.setCount(1);
                        int produced=pills.getCount();if(!FactoryHoppers.emit(s,4,pills))giveOrDrop(sp,pills);
                        sl.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.9f, 1.4f);
                        sendHint(sp, "Отпрессовано таблеток: " + produced);
                    } else {
                        sendHint(sp, "Пресс: удар " + s.pressHits + "/3");
                    }
                    broadcastStill(s, false);
                    return InteractionResult.SUCCESS;
                }
            }
            // Stoke heat bed under vat.
            if(pos.equals(s.topo.powderPos())||pos.equals(s.topo.rackPos())||pos.equals(s.topo.pressPos())
                || stack.isEmpty() && (pos.equals(s.topo.barrelPos()) || s.topo.vats().contains(pos) && !s.active
                    || s.topo.shell().contains(pos) || s.topo.glass().contains(pos) || s.topo.cask().contains(pos))){
                sendHint(sp,inspect(s,pos));
                return InteractionResult.SUCCESS;
            }
            // R129 BUG FIX 1: Reignite cooled netherrack (magma -> netherrack) or extinguished campfire under a vat BEFORE stoke() eats the bucket!
            if (stack.is(Items.LAVA_BUCKET) && state.is(Blocks.NETHERRACK)
                && BrewGraph.isCauldron(sl.getBlockState(pos.above()))
                && !OwnedSurfaces.owned(sl, pos) && !DungeonHabitat.prevents(sl, MobCategory.MONSTER, pos)) {
                lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                sl.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
                if (!sp.getAbilities().instabuild) {
                    sp.setItemInHand(hand, new ItemStack(Items.BUCKET));
                }
                sl.playSound(null, pos, SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 0.9f, 0.95f);
                sl.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.65f, 1.15f);
                sl.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.95, pos.getZ() + 0.5, 12, 0.35, 0.15, 0.35, 0.04);
                s.heatKind = BrewPalette.HEAT_MAGMA;
                s.heatCharge = 1.0f;
                s.noHeatTicks = 0;
                s.fuelTicks = Math.max(s.fuelTicks, 2400);
                if (water(s) > 0) {
                    s.commissioned = true;
                    if (s.ingredientKeys.size() >= 3 && s.progress < 1f) s.active = true;
                }
                s.lastTopologyTick = -100;
                broadcastStill(s, false);
                sendHint(sp, "Магма восстановлена лавой (100%) · завод снова в работе");
                return InteractionResult.SUCCESS;
            }
            if ((stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE))
                && (state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE))
                && state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT)
                && BrewGraph.isCauldron(sl.getBlockState(pos.above()))
                && !OwnedSurfaces.owned(sl, pos)) {
                lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                sl.setBlock(pos, state.setValue(BlockStateProperties.LIT, true), 3);
                if (!sp.getAbilities().instabuild && stack.is(Items.FIRE_CHARGE)) stack.shrink(1);
                sl.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.9f, 1.0f);
                s.heatKind = BrewPalette.HEAT_CAMPFIRE;
                s.heatCharge = 1.0f;
                s.noHeatTicks = 0;
                s.fuelTicks = Math.max(s.fuelTicks, 1200);
                if (water(s) > 0) {
                    s.commissioned = true;
                    if (s.ingredientKeys.size() >= 3 && s.progress < 1f) s.active = true;
                }
                s.lastTopologyTick = -100;
                broadcastStill(s, false);
                sendHint(sp, "Костёр разожжён (100%) · завод снова в работе");
                return InteractionResult.SUCCESS;
            }
            if (s.topo.heatBeds().contains(pos)) {
                int addFuel = BrewPalette.fuelTicks(stack);
                float chargeGain = BrewPalette.heatChargeGain(s.heatKind, stack);
                if (addFuel > 0 || chargeGain > 0f) {
                    if ((s.heatKind == BrewPalette.HEAT_MAGMA || s.heatKind == BrewPalette.HEAT_LAVA) && chargeGain <= 0f && !s.active) {
                        sendHint(sp, BrewPalette.heatRefuelHint(s.heatKind) + " · сейчас " + Math.round(s.heatCharge * 100f) + "%");
                        return InteractionResult.SUCCESS;
                    }
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    stoke(sp, sl, s, pos, stack, Math.max(addFuel, 900));
                    return InteractionResult.SUCCESS;
                }
            }
        }

        // 2.4 Reignite cooled netherrack under a vat back into fresh magma with a lava bucket (even after topology dropped the cooled bed)!
        if (stack.is(Items.LAVA_BUCKET) && state.is(Blocks.NETHERRACK)
            && BrewGraph.isCauldron(sl.getBlockState(pos.above()))
            && !OwnedSurfaces.owned(sl, pos) && !DungeonHabitat.prevents(sl, MobCategory.MONSTER, pos)) {
            lastFxActionTick.put(sp.getUUID(), (int) nowTick);
            sl.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
            if (!sp.getAbilities().instabuild) {
                sp.setItemInHand(hand, new ItemStack(Items.BUCKET));
            }
            sl.playSound(null, pos, SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 0.9f, 0.95f);
            sl.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.65f, 1.15f);
            sl.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.95, pos.getZ() + 0.5, 12, 0.35, 0.15, 0.35, 0.04);
            Still above = findStillAt(sl, pos.above());
            if (above != null) {
                above.heatKind = BrewPalette.HEAT_MAGMA;
                above.heatCharge = 1.0f;
                above.noHeatTicks = 0;
                above.fuelTicks = Math.max(above.fuelTicks, 2400);
                if (water(above) > 0) {
                    above.commissioned = true;
                    if (above.ingredientKeys.size() >= 3 && above.progress < 1f) above.active = true;
                }
                above.lastTopologyTick = -100;
                broadcastStill(above, false);
                sendHint(sp, "Магма восстановлена лавой (100%) · завод снова в работе");
            } else {
                sendHint(sp, "Магма восстановлена лавой (100%) · Shift+ПКМ железным слитком по котлу для запуска");
            }
            return InteractionResult.SUCCESS;
        }
        // 2.4b Reignite extinguished campfire under a vat even after topology dropped it
        if ((stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE))
            && (state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE))
            && state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT)
            && BrewGraph.isCauldron(sl.getBlockState(pos.above()))
            && !OwnedSurfaces.owned(sl, pos)) {
            lastFxActionTick.put(sp.getUUID(), (int) nowTick);
            sl.setBlock(pos, state.setValue(BlockStateProperties.LIT, true), 3);
            if (!sp.getAbilities().instabuild && stack.is(Items.FIRE_CHARGE)) stack.shrink(1);
            sl.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.9f, 1.0f);
            Still above = findStillAt(sl, pos.above());
            if (above != null) {
                above.heatKind = BrewPalette.HEAT_CAMPFIRE;
                above.heatCharge = 1.0f;
                above.noHeatTicks = 0;
                above.fuelTicks = Math.max(above.fuelTicks, 1200);
                if (water(above) > 0) {
                    above.commissioned = true;
                    if (above.ingredientKeys.size() >= 3 && above.progress < 1f) above.active = true;
                }
                above.lastTopologyTick = -100;
                broadcastStill(above, false);
                sendHint(sp, "Костёр разожжён (100%) · завод снова в работе");
            } else {
                sendHint(sp, "Костёр разожжён (100%)");
            }
            return InteractionResult.SUCCESS;
        }

        // 2.5 Explicit commissioning on a dormant vanilla build: Shift+ПКМ iron ingot on a vat or its recognized hatch.
        boolean ironCommission = stack.is(Items.IRON_INGOT) && sp.isShiftKeyDown() && BrewGraph.isCauldron(state);
        if (s == null && ironCommission) {
            BlockPos seed = BrewGraph.findNearbyCauldronSeed(sl, pos);
            if (seed != null) {
                BrewGraph.Topology probe = BrewGraph.scan(sl, seed);
                if (probe != null) {
                    String overflow=sharesCircuit(sl,probe,null)?"Линия уже принадлежит соседнему заводу · раздели трубы":BrewGraph.limitReason(sl,probe);
                    if(overflow!=null){sendHint(sp,overflow);return InteractionResult.SUCCESS;}
                    boolean directCauldron = BrewGraph.isCauldron(state);
                    boolean onRigBlock = directCauldron || probe.shell().contains(pos) || probe.pipes().contains(pos)
                        || probe.collars().contains(pos) || probe.glass().contains(pos) || probe.cask().contains(pos);
                    if (probe.heatBeds().isEmpty()) {
                        if (directCauldron && (ironCommission || stack.is(Items.COPPER_INGOT) || (stack.isEmpty() && sp.isShiftKeyDown()))) {
                            lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                            sl.playSound(null, seed, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.7f, 0.65f);
                            sendHint(sp, "Структура не готова: поставь жар под котёл (магма, костёр, огонь или печь)");
                            return InteractionResult.SUCCESS;
                        }
                    } else if (probe.waterLevelMax() <= 0) {
                        if (directCauldron || stack.is(Items.COPPER_INGOT) || ironCommission) {
                            lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                            sl.playSound(null, seed, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.7f, 0.78f);
                            sendHint(sp, "Структура не готова: налей воду в котёл ведром");
                            return InteractionResult.SUCCESS;
                        }
                    } else if (onRigBlock) {
                        Still st = getOrCreateStill(sl, seed, nowTick);
                        if (st != null) {
                            st.commissioned = true;
                            lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                            commissionStill(sp, sl, st, seed);
                            return InteractionResult.SUCCESS;
                        }
                    }
                }
            }
        }

        if(s==null)return InteractionResult.PASS;
        if(!s.commissioned&&!s.ingredientKeys.isEmpty()&&BrewGraph.isCauldron(state)&&!stack.is(Items.BUCKET)&&!stack.is(Items.WATER_BUCKET)){
            sendHint(sp,"Замес на паузе · восстанови жар, затем Shift + ПКМ железным слитком");
            return InteractionResult.SUCCESS;
        }
        // Only a commissioned cauldron handles ingredients and fuel.
        if (BrewGraph.isCauldron(state)) {
            BrewGraph.Topology probe = (s != null) ? s.topo : BrewGraph.scan(sl, pos);
            if (probe == null || probe.heatBeds().isEmpty()) {
                return InteractionResult.PASS; // Cold cauldron stays 100% vanilla!
            }
            // Empty bucket drains 1 water level (or Shift+ПКМ full flush & rinse of ruined/active vat!)
            if (stack.is(Items.BUCKET) && BrewGraph.waterLevel(state) > 0) {
                lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                drainVat(sp, sl, s, pos, state, stack, sp.isShiftKeyDown());
                return InteractionResult.SUCCESS;
            }
            // Water bucket tops up water & slightly cools runaway pressure!
            if (stack.is(Items.WATER_BUCKET)) {
                if (s != null && BrewGraph.waterLevel(state)<3) {
                    s.pressure = Math.max(0f, s.pressure - 0.32f);
                    s.overstoke = Math.max(0f, s.overstoke - 35f);
                    s.temperature = Math.max(0.18f, s.temperature - 0.24f);
                    sl.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.85f, 1.05f);
                    sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.15f);
                    sendEvent(sl, pos, BrewWire.EV_SPLASH, 0x4EA3FF, 1.0f, 0);
                    sendHint(sp, "Вода долита · давление сброшено");
                    broadcastStill(s, false);
                } else if (BrewGraph.waterLevel(state) < 3) {
                    sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.45f, 1.25f);
                    sendEvent(sl, pos, BrewWire.EV_SPLASH, 0x4EA3FF, 0.75f, 0);
                }
                return InteractionResult.PASS; // let vanilla fill cauldron & swap bucket!
            }
            if(s!=null&&s.active&&sp.isShiftKeyDown()&&stack.is(Items.STICK)){
                lastFxActionTick.put(sp.getUUID(),(int)nowTick);
                repeat(sp,s);
                return InteractionResult.SUCCESS;
            }
            // Fuel stoking directly on cauldron rim too (never silently burn a stirring Stick on the vat rim!).
            int fuel = BrewPalette.fuelTicks(stack);
            if (fuel > 0 && !stack.is(Items.STICK) && !recipeInput(stack) && !stack.is(Items.BLAZE_POWDER) && !(s!=null&&s.active&&BrewPalette.isStirTool(stack))) { // blaze powder is also a classic ingredient!
                Still st = getOrCreateStill(sl, pos, nowTick);
                if (st != null) {
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    stoke(sp, sl, st, pos, stack, fuel);
                    return InteractionResult.SUCCESS;
                }
            }
            // Stir active brew with tool or empty hand!
            if (s != null && s.active && water(s)>0 && (stack.isEmpty() || BrewPalette.isStirTool(stack) && !nextIngredient(s,BrewRecipeBridge.ingredientKey(stack)))) {
                lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                if(nowTick-s.lastStirTick<12)return InteractionResult.SUCCESS;
                s.stirNonce++;
                s.lastStirTick = nowTick;
                int beat=windowFor(s);
                boolean timely=beat!=0 && (s.accents&beat)==0 && s.fuelTicks>0 && s.temperature>=.30f && !s.wrongHeatWarned && !s.ruined;
                if(timely){
                    s.accents|=beat;
                    s.quality=Math.min(1f,s.quality+.075f);
                    s.progress+=.022f;
                    sl.playSound(null,pos,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.6f,1f+.2f*Integer.bitCount(s.accents));
                }
                // Stirring is optional. Only a good stroke or a rested ladle cools the vessel.
                if(timely||nowTick-s.lastCooling>=80){
                    s.pressure=Math.max(0,s.pressure-(timely?.088f:.018f));
                    s.lastCooling=nowTick;
                }
                sl.playSound(null, pos, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.58f, 1.18f + rng.nextFloat() * 0.2f);
                sl.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.6f, 0.95f + rng.nextFloat() * 0.2f);
                sendEvent(sl, pos, BrewWire.EV_STIR, s.mixTint, 1.0f, 0);
                if (s.progress >= 1f && s.topo.barrelPos()==null&&s.topo.powderPos()==null&&s.rackHerbs==0) {
                    sendHint(sp,"Замес готов: "+completedUnits(s)+" порц. · ПКМ по чану пустой бутылкой");
                } else if (s.ruined) {
                    sendHint(sp, "Смесь свернулась в Жужево · слей котёл (Shift+ПКМ пустым ведром) или смени жар");
                } else {
                    sendHint(sp, timely ? "В ритм · "+Integer.bitCount(s.accents)+"/3 · качество "+Math.round(s.quality*100)+"%" : inspect(s,pos));
                }
                broadcastStill(s, false);
                return InteractionResult.SUCCESS;
            }
            // R129 BUG FIX 3: Allow scraping a finished powder/press batch directly from a standalone vat with a Brush when no powder tray is attached!
            if (canScrapeVat(s) && stack.is(Items.BRUSH)) {
                ItemStack out = collectVatPowder(s, pos);
                if (!out.isEmpty()) {
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    giveOrDrop(sp, out);
                    if (s.pendingUnits > 0) sendHint(sp, "В чане осталось порций: " + s.pendingUnits);
                    else sendHint(sp, "Собрано из чана: " + out.getHoverName().getString());
                    return InteractionResult.SUCCESS;
                }
            }
            // Hand bottling follows exactly the same paid yield as a barrel. One real bottle, one real unit;
            // the rest, signed with the same batch, remains in the vat and survives a restart.
            if (canBottleVat(s) && stack.is(Items.GLASS_BOTTLE)) {
                ItemStack out = collectVatBottle(s, pos);
                if (out.isEmpty()) return InteractionResult.PASS;
                lastFxActionTick.put(sp.getUUID(), (int)nowTick);
                if (!sp.getAbilities().instabuild) stack.shrink(1);
                giveOrDrop(sp, out);
                if (s.pendingUnits > 0) sendHint(sp, "В чане осталось: " + s.pendingUnits);
                return InteractionResult.SUCCESS;
            }
            // R129 BUG FIX 2b: Never silently drop a stirring tool (Stick/Shovel) or Brush into an idle vat as a junk ingredient!
            if ((stack.is(Items.STICK) || stack.is(Items.BRUSH) || BrewPalette.isStirTool(stack)) && !recipeInput(stack)) {
                sendHint(sp, s != null && s.progress >= 1f
                    ? inspect(s, pos)
                    : "Сначала засыпь ингредиенты в чан — палкой помешивают во время варки");
                return InteractionResult.SUCCESS;
            }
            // Adding an ingredient (requires water in vat!) wakes/creates the still!
            if (!stack.isEmpty() && BrewGraph.waterLevel(state) > 0 && !stack.is(Items.GLASS_BOTTLE)
                && !stack.is(Items.BUCKET) && !stack.is(Items.WATER_BUCKET) && !stack.is(Items.LAVA_BUCKET)) {
                if(s!=null&&(s.portions>1||s.progress>=1)){
                    sendHint(sp,"Рецепт закреплён · "+inspect(s,pos));
                    return InteractionResult.SUCCESS;
                }
                if (s != null && s.ingredientKeys.size() >= 6) {
                    sendHint(sp, "Чан полон (6/6 ингредиентов) — помешивай или жди дистилляции");
                    return InteractionResult.SUCCESS;
                }
                Still st = getOrCreateStill(sl, pos, nowTick);
                if (st != null) {
                    lastFxActionTick.put(sp.getUUID(), (int) nowTick);
                    addIngredient(sp, sl, st, pos, stack, nowTick);
                    return InteractionResult.SUCCESS;
                }
            }
        }
        return InteractionResult.PASS;
    }

    private static int windowFor(Still s) {
        float bonus = s.topo.sightWindowBonus();
        if (bonus <= 0.001f) return BrewWire.window(s.progress);
        int i = Math.round(s.progress * 4);
        return i >= 1 && i <= 3 && Math.abs(s.progress - i * 0.25f) <= (0.080f + bonus) ? 1 << (i - 1) : 0;
    }

    private void commissionStill(ServerPlayer sp, ServerLevel sl, Still s, BlockPos pos) {
        rememberValve(s);
        s.commissioned = true;
        s.temperature = Math.max(s.temperature, 0.22f);
        sl.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.65f, 1.18f);
        sl.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.95f, 1.05f);
        sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.45f, 1.50f);
        sendEvent(sl, pos, BrewWire.EV_COMMISSION, 0xE6A94E, 1.2f, 0);
        broadcastStill(s, false);
        String exhaust = s.topo.hasOutdoorExhaust() ? "улица" : s.topo.hasWaterScrubber() ? "водный скруббер" : "внутрь";
        String mixer = s.topo.hasAutoMixer() ? "автомешалка" : "ручная (палкой)";
        int coolPct = Math.round(s.topo.pipeCoolingBonus() * 100f);
        int purPct = Math.round(s.topo.pipePurityBonus() * 100f);
        int fuelPct = Math.round(s.topo.fuelEfficiency() * 100f);
        String heatTag = BrewPalette.heatSourceLabel(s.heatKind) + " " + Math.round(s.heatCharge * 100f) + "%";
        String summary = "Завод запущен · " + heatTag + " · чаны " + s.topo.vatCount() + "/25 · трубы " + s.topo.pipeSpan()
            + "/64 (охл. +" + coolPct + "%, чист. +" + purPct + "%) · топливо -" + fuelPct + "% · "
            + mixer + " · пар: " + exhaust;
        sendHint(sp, summary);
        if (sp != null) {
            sp.sendSystemMessage(Component.literal("⚙ " + summary + " · " + BrewPalette.heatRefuelHint(s.heatKind)), false);
        }
    }

    private void drainVat(ServerPlayer sp, ServerLevel sl, Still s, BlockPos pos, BlockState state, ItemStack bucket, boolean fullFlush) {
        int lvl = BrewGraph.waterLevel(state);
        if (lvl <= 0) return;
        int tint = s != null ? s.mixTint : 0x4EA3FF;
        if (fullFlush || lvl <= 1) {
            sl.setBlock(pos, Blocks.CAULDRON.defaultBlockState(), 3);
        } else {
            sl.setBlock(pos, state.setValue(LayeredCauldronBlock.LEVEL, lvl - 1), 3);
        }
        if (!sp.getAbilities().instabuild) {
            if (bucket.getCount() == 1) {
                sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
            } else {
                bucket.shrink(1);
                giveOrDrop(sp, new ItemStack(Items.WATER_BUCKET));
            }
        }
        sl.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.95f, 1.0f);
        sl.playSound(null, pos, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.55f, 1.25f);
        if (fullFlush) {
            sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7f, 1.35f);
            sl.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, SoundSource.BLOCKS, 0.65f, 1.15f);
        }
        sendEvent(sl, pos, BrewWire.EV_DRAIN, tint, fullFlush ? 1.6f : 1.0f, 0);
        if (s != null) {
            int remWater = water(s);
            if (fullFlush || (remWater == 0 && s.progress < 1f)) {
                s.samples.clear();
                s.ingredientKeys.clear();
                s.active = false;
                s.ruined = false;
                s.wrongHeatWarned = false;
                s.progress = 0f;
                s.portions = 1;
                s.pendingUnits = 0;
                s.accents = 0;
                s.boilTimer = 0;
                s.overstoke = 0f;
                s.waterBoilTicks = 0;
                s.pressure = Math.max(0f, s.pressure * 0.45f);
                s.mixTint = 0x5E9AC7;
                sendHint(sp, fullFlush ? "Котёл слит и промыт · давление сброшено" : "Котёл осушён · смесь слита");
            } else {
                s.pressure = Math.max(0f, s.pressure - 0.14f);
                sendHint(sp, "Слито воды · осталось " + Math.max(0, lvl - 1) + "/3 · давление " + Math.round(s.pressure * 100) + "%");
            }
            s.lastTopologyTick = -100;
            broadcastStill(s, false);
        } else {
            sendHint(sp, fullFlush ? "Вода полностью слита из котла" : "Слито воды · осталось " + Math.max(0, lvl - 1) + "/3");
        }
    }

    private void onValveToggle(ServerLevel sl, ServerPlayer sp, Still s, BlockPos pos) {
        if(sp!=null){s.autoValveOwned=false;s.autoValveNext=sl.getGameTime()+160;}
        if (s.valveOpen) {
            s.boilTimer=0;s.overstoke=0;
            if(s.pressure>=.24f)s.ventPulse=36;
            boolean hot=s.pressure>.035||s.temperature>.3;
            float drop = 0.24f + Math.min(0.18f, s.pressure * 0.22f);
            s.pressure = Math.max(0f, s.pressure - drop);
            s.overstoke = Math.max(0f, s.overstoke - 28f);
            sl.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.72f, 1.25f);
            if(hot)sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 1.45f);
            sl.playSound(null, pos, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.BLOCKS, 0.42f, 1.55f);
            sl.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.9f, 0.9f);
            if(hot)sendEvent(sl, pos, BrewWire.EV_VALVE_BLAST, BrewPalette.steamTint(s.mixTint), Math.max(0.6f, s.pressure + 0.5f), 0);
            sendHint(sp, "Клапан ОТКРЫТ · давление " + Math.round(s.pressure * 100) + "%");
        } else {
            sl.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.75f, 0.92f);
            sl.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.9f, 0.65f);
            sendHint(sp, "Клапан ЗАКРЫТ · давление " + Math.round(s.pressure * 100) + "%");
        }
        broadcastStill(s, false);
    }

    private void stoke(ServerPlayer sp, ServerLevel sl, Still s, BlockPos pos, ItemStack stack, int addFuel) {
        s.heatKind = Still.detectHeatKind(sl, s.topo);
        float chargeGain = BrewPalette.heatChargeGain(s.heatKind, stack);
        if(chargeGain<=0f){sendHint(sp,BrewPalette.heatRefuelHint(s.heatKind));return;}
        boolean needsCharge = chargeGain > 0f && s.heatCharge < 0.96f;
        if (!needsCharge && s.fuelTicks >= s.maxFuelTicks * 2 && (s.pressure < .9f || s.boilTimer < 300 || s.valveOpen)) {
            sendHint(sp, "Топка полна · " + BrewPalette.heatSourceLabel(s.heatKind) + " " + Math.round(s.heatCharge * 100f) + "% · топлива ещё на " + s.fuelTicks / 20 + " с");
            return;
        }
        float boost = BrewPalette.fuelHeatBoost(stack);
        boolean wasLava = stack.is(Items.LAVA_BUCKET);
        if (sp != null && !sp.getAbilities().instabuild) {
            if (wasLava) {
                sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
            } else {
                stack.shrink(1);
            }
        }
        if (chargeGain > 0f) {
            s.heatCharge = Math.min(1.0f, s.heatCharge + chargeGain);
        }
        s.fuelTicks = Math.min(s.maxFuelTicks * 2, s.fuelTicks + addFuel);
        s.temperature = Math.min(1.2f, s.temperature + boost);
        if (s.pressure >= 0.90f && !s.valveOpen && s.boilTimer >= 300 && lit(s)) {
            // Continuing to deliberately stoke an unvented boiler at peak pressure drives the 5-TNT blast!
            s.overstoke = Math.min(100f, s.overstoke + 50f);
            s.pressure = Math.min(1.2f, s.pressure + 0.14f);
        }
        sl.playSound(null, pos, wasLava ? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.FIRECHARGE_USE,
            SoundSource.BLOCKS, 0.72f, 1.05f + rng.nextFloat() * 0.15f);
        sl.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.85f, 0.85f + rng.nextFloat() * 0.2f);
        sendEvent(sl, pos, BrewWire.EV_FUEL, wasLava ? 0xFF6A1A : 0xFF8C2E, Math.min(1.6f, 0.6f + s.temperature), 0);
        String magmaWarn = (s.heatKind == BrewPalette.HEAT_MAGMA && chargeGain <= 0f && s.heatCharge < 0.70f)
            ? " · для заряда магмы (" + Math.round(s.heatCharge * 100f) + "%) нужна лава!"
            : " · " + BrewPalette.heatSourceLabel(s.heatKind) + " " + Math.round(s.heatCharge * 100f) + "%";
        sendHint(sp, "Топка подогрета · жар " + Math.round(Math.min(100, s.temperature * 100)) + "% · давление " + Math.round(Math.min(100, s.pressure * 100)) + "%" + magmaWarn);
        broadcastStill(s, false);
    }

    /** Turns depleted heat beds into cooled blocks (magma -> netherrack, campfire/furnace -> unlit, fire -> air, lava -> magma). */
    private void exhaustHeatBeds(Still s) {
        ServerLevel sl = s.level;
        boolean cooledAny = false;
        for (BlockPos hb : s.topo.heatBeds()) {
            if(!s.topo.vats().contains(hb.above()))continue;
            if (!sl.hasChunkAt(hb)||OwnedSurfaces.owned(sl,hb)||DungeonHabitat.prevents(sl,MobCategory.MONSTER,hb)) continue;
            BlockState bs = sl.getBlockState(hb);
            if((bs.is(Blocks.SOUL_SAND)||bs.is(Blocks.SOUL_SOIL))&&sl.getBlockState(hb.below()).is(Blocks.SOUL_FIRE)&&!OwnedSurfaces.owned(sl,hb.below())){
                sl.setBlock(hb.below(),Blocks.AIR.defaultBlockState(),3);
                cooledAny=true;
            }else if (bs.is(Blocks.MAGMA_BLOCK)) {
                sl.setBlock(hb, Blocks.NETHERRACK.defaultBlockState(), 3);
                sl.playSound(null, hb, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.95f, 0.78f);
                sl.sendParticles(ParticleTypes.LARGE_SMOKE, hb.getX() + 0.5, hb.getY() + 0.95, hb.getZ() + 0.5, 10, 0.3, 0.2, 0.3, 0.03);
                cooledAny = true;
            } else if (bs.is(Blocks.CAMPFIRE) || bs.is(Blocks.SOUL_CAMPFIRE) || BrewGraph.isFurnaceBlock(bs)) {
                if (bs.hasProperty(BlockStateProperties.LIT) && bs.getValue(BlockStateProperties.LIT)) {
                    sl.setBlock(hb, bs.setValue(BlockStateProperties.LIT, false), 3);
                    sl.playSound(null, hb, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.85f, 0.95f);
                    cooledAny = true;
                }
            } else if (bs.is(Blocks.FIRE) || bs.is(Blocks.SOUL_FIRE)) {
                sl.setBlock(hb, Blocks.AIR.defaultBlockState(), 3);
                sl.playSound(null, hb, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.85f, 1.05f);
                cooledAny = true;
            } else if (bs.is(Blocks.LAVA)) {
                sl.setBlock(hb, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
                sl.playSound(null, hb, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.9f, 0.9f);
                s.heatCharge = 0.65f;
                s.heatKind = BrewPalette.HEAT_MAGMA;
                broadcastStill(s, false);
                return;
            }
        }
        if (cooledAny||s.heatCharge<=.0001f) {
            s.commissioned = false;
            s.active = false;
            s.fuelTicks = 0;
            s.overstoke = 0f;
            s.boilTimer = 0;
            s.lastTopologyTick = -100;
            sendEvent(sl, s.anchor(), BrewWire.EV_VALVE_BLAST, 0x5A4842, 0.75f, 0);
            for (ServerPlayer sp : sl.players()) {
                if (sp.blockPosition().distSqr(s.anchor()) <= 20 * 20) {
                    sendHint(sp, "Источник жара погас (" + BrewPalette.heatSourceLabel(s.heatKind) + ") — завод остановлен!");
                }
            }
            broadcastStill(s, false);
        }
    }

    static int capacity(Still s){
        int wet=0;
        for(var v:s.topo.vats())if(BrewGraph.waterLevel(s.level.getBlockState(v))>0)wet++;
        return wet;
    }
    static double duration(Still s){
        double mixSpeed=s.topo.hasAutoMixer()?1.14:(s.topo.hasMixer()?1.08:1.0);
        return Math.max(18,s.cookSeconds)*(1+.22*(s.portions-1))/mixSpeed;
    }
    // Reserve by slot before consuming. An ingredient may occur twice with different components.
    private void repeat(ServerPlayer sp,Still s){
        int cap=capacity(s);
        if(s.progress>=.5f){sendHint(sp,"Добавлять порции можно до 50% варки");return;}
        if(s.portions>=cap){sendHint(sp,"Порций "+s.portions+" · "+(cap>=25?"котёл полон":"добавь рядом чан с водой"));return;}
        if(BrewPalette.isRuinedId(s.recipeId)||s.ruined||s.samples.size()!=s.ingredientKeys.size()||s.samples.isEmpty()){
            sendHint(sp,"Сначала собери подходящий рецепт и проверь жар");return;
        }
        var inv=sp.getInventory();
        if(!sp.getAbilities().instabuild){
            int[] used=new int[36];
            int bottles=0;
            for(var ingredient:s.samples){
                int slot=0;
                for(;slot<used.length;slot++){
                    var have=inv.getItem(slot);
                    if(have.getCount()>used[slot]&&ItemStack.isSameItemSameComponents(ingredient,have))break;
                }
                if(slot==used.length){sendHint(sp,"Не хватает · "+ingredient.getHoverName().getString()+" · ничего не списано");return;}
                used[slot]++;
                if(ingredient.is(Items.POTION))bottles++;
            }
            for(int i=0;i<used.length;i++)if(used[i]>0)inv.removeItem(i,used[i]);
            if(bottles>0)giveOrDrop(sp,new ItemStack(Items.GLASS_BOTTLE,bottles));
            inv.setChanged();
        }
        // Keep elapsed work constant when the player grows the batch.
        double elapsed=duration(s)*s.progress;
        s.portions++;
        s.progress=(float)(elapsed/duration(s));
        var target=s.topo.vats().stream().filter(p->BrewGraph.waterLevel(s.level.getBlockState(p))>0).skip(s.portions-1).findFirst().orElse(s.anchor());
        s.level.playSound(null,target,SoundEvents.PLAYER_SPLASH,SoundSource.BLOCKS,.7f,1.14f);
        sendEvent(s.level,target,BrewWire.EV_SPLASH,s.mixTint,1,0);
        broadcastStill(s,false);
        sendHint(sp,"Загружено "+s.portions+"/"+cap+" · один замес на все чаны");
    }

    private void addIngredient(ServerPlayer sp, ServerLevel sl, Still s, BlockPos pos, ItemStack stack, long nowTick) {
        String key = BrewRecipeBridge.ingredientKey(stack);
        if (key.isEmpty()){sendHint(sp,"Этот предмет не подходит для варки");return;}
        int ingTint = BrewPalette.ingredientTint(stack);
        boolean wasPotion = stack.is(Items.POTION);
        String ingName = stack.getHoverName().getString();
        s.samples.add(stack.copyWithCount(1));
        if (!sp.getAbilities().instabuild) stack.shrink(1);
        if (wasPotion && !sp.getAbilities().instabuild) giveOrDrop(sp, new ItemStack(Items.GLASS_BOTTLE));

        s.commissioned = true;
        s.ingredientKeys.add(key);
        if (s.ingredientKeys.size()==1 && s.fuelTicks==0) sendHint(sp,BrewPalette.heatRefuelHint(s.heatKind));
        s.temperature = Math.max(s.temperature, 0.36f);
        s.mixTint = BrewPalette.blendTint(s.mixTint, ingTint, 1.0f / Math.max(1.5f, s.ingredientKeys.size() * 0.7f));
        if(s.ingredientKeys.size()==1)s.batchTimestamp=stamp();
        boolean wasActive = s.active;
        String prevRecipe = s.recipeId;
        resolveRecipe(s,s.topo.soulMode(),ingTint);

        sl.playSound(null, pos, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.65f, 1.0f + s.ingredientKeys.size() * 0.08f);
        sendEvent(sl, pos, BrewWire.EV_DROP_IN, ingTint, 1.0f, 0);
        if (s.active) {
            if (s.ruined) {
                sl.playSound(null, pos, SoundEvents.SLIME_SQUISH, SoundSource.BLOCKS, 0.7f, 0.72f);
                sendEvent(sl, pos, BrewWire.EV_RUINED, BrewPalette.tint(BrewPalette.ZHUZEVO_ID), 0.9f, 0);
                sendHint(sp, s.wrongHeatWarned
                    ? "Неверный жар (нужен " + (s.topo.soulMode() ? "обычный огонь" : "огонь душ") + ") · выйдет Жужево!"
                    : "Неизвестная смесь (" + s.ingredientKeys.size() + " комп.) · свернётся в Жужево!");
            } else {
                if (!wasActive || !Objects.equals(prevRecipe, s.recipeId)) {
                    sl.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.32f);
                }
                sendHint(sp, s.topo.vatCount() > 1
                    ? inspect(s, pos)
                    : "Рецепт: " + BrewPalette.displayName(s.recipeId)
                        + (s.topo.hasAutoMixer() ? " · автомешалка активна" : " · помешай палкой на золоте"));
            }
        } else {
            sendHint(sp, "+" + ingName + " (" + s.ingredientKeys.size() + "/3 для старта варки)");
        }
        broadcastStill(s, false);
    }

    // A cold station owns no simulation, inventory, fuel, steam room or persistence.
    record Site(ServerLevel level,BlockPos pos){}
    record Preview(Still still,long checked,long sent){}
    private final Map<Site,Preview> previews=new LinkedHashMap<>();
    private final Map<Site,Long> edits=new LinkedHashMap<>();
    private int observer;
    static boolean component(BlockState b){
        return BrewGraph.isCauldron(b)||BrewGraph.isHeatBlock(b)||BrewGraph.isStrongShell(b)
            ||BrewGraph.isPipeBlock(b)||BrewGraph.isPhysicalValve(b)||BrewGraph.isBarrel(b)
            ||BrewGraph.isPowderTray(b)||BrewGraph.isPressBlock(b)||BrewGraph.isSightGlass(b)
            ||BrewGraph.isRackBlock(b)||BrewGraph.isCollarBlock(b)||BrewGraph.isCaskBlock(b);
    }
    void changed(ServerLevel w,BlockPos p){
        if(edits.size()<256)edits.putIfAbsent(new Site(w,p.immutable()),w.getGameTime()+1);
    }
    Still previewAt(ServerLevel w,BlockPos p){
        for(var d:previews.values())if(d.still.level==w&&d.still.topo.containsStructureBlock(p))return d.still;
        return null;
    }
    private void forget(Still s){
        for(var vat:s.topo.vats()){
            var old=previews.remove(new Site(s.level,vat));
            if(old!=null&&!old.still.anchor().equals(s.anchor()))broadcastStill(old.still,true);
        }
    }
    void survey(ServerLevel w,BlockPos seed,long now,boolean building){
        if(seed==null||!w.hasChunkAt(seed))return;
        var active=findStillAt(w,seed);
        if(active!=null){
            if(building&&loaded(active)){
                refreshTopology(active,now);
                if(stills.get(active.anchor())==active)broadcastStill(active,false);
            }
            return;
        }
        var site=new Site(w,seed);
        var old=previews.get(site);
        var t=BrewGraph.scan(w,seed);
        boolean joined=t!=null&&!t.heatBeds().isEmpty()&&(!t.pipes().isEmpty()||t.hasPhysicalValve()
            ||t.hasMixer()||t.shell().size()>=2||t.vatCount()>1||t.primaryOutputKind()!=BrewGraph.OUT_NONE);
        if(old!=null&&(!joined||!t.anchor().equals(seed))){
            previews.remove(site);broadcastStill(old.still,true);
        }
        if(!joined)return;
        for(var vat:t.vats())if(findStillAt(w,vat)!=null)return;
        site=new Site(w,t.anchor());
        old=previews.get(site);
        if(old==null&&previews.size()>=256)return;
        if(old!=null&&old.still.topo.equals(t)){
            boolean send=now-old.sent>=50;
            if(send)broadcastStill(old.still,false);
            previews.put(site,new Preview(old.still,now,send?now:old.sent));
            return;
        }
        var s=new Still(w,t);
        forget(s);
        previews.put(site,new Preview(s,now,now));
        broadcastStill(s,false);
        if(building&&(old==null||old.still.topo.valveOpenFromWorld()==t.valveOpenFromWorld())){
            w.playSound(null,seed,SoundEvents.ANVIL_LAND,SoundSource.BLOCKS,.21f,1.52f);
            w.sendParticles(ParticleTypes.ELECTRIC_SPARK,seed.getX()+.5,seed.getY()+1.03,seed.getZ()+.5,4,.27,.09,.27,.026);
        }
    }
    void discover(MinecraftServer srv,long now){
        var players=srv.getPlayerList().getPlayers();
        if(players.isEmpty()){previews.clear();edits.clear();return;}
        int budget=6;
        var touched=new LinkedHashSet<Site>();
        for(var it=edits.entrySet().iterator();it.hasNext()&&budget>2;){
            var site=it.next();var w=site.getKey().level();
            if(site.getValue()>w.getGameTime())continue;
            var p=site.getKey().pos();it.remove();budget--;
            if(!w.hasChunkAt(p))continue;
            var near=findStillAt(w,p);
            if(near==null)near=previewAt(w,p);
            if(near==null)for(var d:Direction.values()){
                var q=p.relative(d);
                near=findStillAt(w,q);
                if(near==null)near=previewAt(w,q);
                if(near!=null)break;
            }
            var seed=near!=null?near.anchor():component(w.getBlockState(p))?BrewGraph.findNearbyCauldronSeed(w,p):null;
            if(seed!=null)touched.add(new Site(w,seed));
        }
        for(var q:touched)survey(q.level,q.pos,q.level.getGameTime(),true);
        for(var d:List.copyOf(previews.values())){
            if(budget<=1)break;
            var s=d.still;
            if(s.level.getGameTime()-d.checked<32)continue;
            if(!loaded(s)||s.level.players().stream().noneMatch(p->p.blockPosition().distSqr(s.anchor())<36*36)){
                previews.remove(new Site(s.level,s.anchor()));broadcastStill(s,true);
            }else{budget--;survey(s.level,s.anchor(),s.level.getGameTime(),false);}
        }
        // Rotate a bounded 13x9x13 probe volume after reconnect / chunk reload.
        for(int i=0;i<Math.min(16,players.size())&&budget>0;i++){
            int turn=observer++;
            var p=players.get(Math.floorMod(turn,players.size()));
            if(p.isSpectator())continue;
            ServerLevel w=(ServerLevel)p.level();
            int start=Math.floorMod(turn/players.size(),51)*30;
            BlockPos center=p.blockPosition();
            for(int j=start;j<Math.min(1521,start+30);j++){
                var q=center.offset(j%13-6,j/169-4,(j/13)%13-6);
                if(!w.hasChunkAt(q)||!BrewGraph.isCauldron(w.getBlockState(q))||findStillAt(w,q)!=null||previewAt(w,q)!=null)continue;
                survey(w,q,w.getGameTime(),false);budget--;break;
            }
        }
    }
    private void onTick(MinecraftServer srv) {
        BrewAir.step(this,srv);
        long now = srv.overworld().getGameTime();
        if(now%10==0)checkpoint.restore(srv,this);
        // 1. Execute queued staggered explosions (max 1 per 8 ticks!).
        BrewRoomManager.PendingBlast blast = rooms.pollReadyBlast(now);
        if (blast != null) {
            executeSafeBlast(blast);
        }

        if(now%1200==0){hintTicks.values().removeIf(t->now-t>1200);lastFxActionTick.values().removeIf(t->now-t>1200);}
        // Dormant structures are vanilla. Scan on explicit commissioning, keep live graphs refreshed.
        edits.clear();
        golems.tick(srv, now);
        if (stills.isEmpty() && rooms.rooms().isEmpty()) return;

        // 2. Refresh Room Merge BFS inside strict round-robin budget (<=3 rooms / tick).
        rooms.refreshBudget(now, anchor -> {
            Still st = stills.get(anchor);
            return st == null ? List.of() : st.topo.exhausts();
        });

        // 3. Tick active stills (sleeping stills removed automatically -> 0 CPU!).
        var toRemove = new ArrayList<Still>();
        var roomSteamSum = new HashMap<Long, Float>();
        var roomTintSum = new HashMap<Long, int[]>();
        var toDetonate = new ArrayList<Still>();
        var toRupture = new ArrayList<Still>();

        for (Still s : List.copyOf(stills.values())) {
            if(!loaded(s)){s.suspended=true;continue;}
            if(s.suspended){s.lastTopologyTick=-100;s.suspended=false;}
            readValve(s);
            if (now - s.lastTopologyTick >= 30) {
                refreshTopology(s, now);
                if (stills.get(s.anchor())!=s) continue;
            }
            if(s.boundsProblem!=null)continue;
            FactoryHoppers.update(this,s,now);
            if (s.isSleeping()) {
                toRemove.add(s);
                continue;
            }

            // Pick up dropped items (Q) falling into bubbling cauldrons every 4 ticks!
            if (now % 4 == 0 && s.portions==1 && s.progress<1 && s.ingredientKeys.size() < 6) {
                absorbDroppedItems(s, now);
            }

            float dt = 1f / 20f;
            boolean hasHeat = lit(s);
            if (hasHeat) {
                s.noHeatTicks = 0;
                byte detected = Still.detectHeatKind(s.level, s.topo);
                if (detected != BrewPalette.HEAT_NONE) {
                    if (detected != s.heatKind && s.heatCharge <= 0.05f) s.heatCharge = 1.0f;
                    s.heatKind = detected;
                }
                // Deplete heat source gradually while active (and gently while simmering commissioned)
                if (s.commissioned && (s.fuelTicks>0 || s.active && s.progress<1f)) {
                    float drain = BrewPalette.heatDrainPerTick(s.heatKind)
                        * (s.active && s.progress < 1f ? 1.0f : 0.16f)
                        * (1.0f - s.topo.fuelEfficiency() * 0.45f);
                    float previous=s.heatCharge;
                    s.heatCharge = Math.max(0f, s.heatCharge - drain);
                    if(previous>=.24f&&s.heatCharge<.24f){
                        for(var viewer:s.level.players())if(viewer.blockPosition().distSqr(s.anchor())<100)
                            sendHint(viewer,"Жар 24% · "+BrewPalette.heatRefuelHint(s.heatKind));
                    }
                    if (s.heatCharge <= 0.0001f) {
                        exhaustHeatBeds(s);
                        hasHeat = lit(s);
                    }
                }
            } else {
                if (++s.noHeatTicks == 1) {
                    s.commissioned = false;
                    s.boilTimer = 0;
                    s.overstoke = 0f;
                    s.level.playSound(null, s.anchor(), SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.BLOCKS, 0.80f, 0.90f);
                    if (s.temperature > 0.25f) {
                        s.level.playSound(null, s.anchor(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.55f, 1.35f);
                        sendEvent(s.level, s.anchor(), BrewWire.EV_VALVE_BLAST, BrewPalette.steamTint(s.mixTint), 0.55f, 0);
                    }
                    broadcastStill(s, false);
                }
                // Rapid cool-down once all heat sources (fire/campfire/magma/furnace/lava) are removed or extinguished.
                s.temperature = Math.max(0.06f, s.temperature - 0.14f * dt);
                s.pressure = Math.max(0f, s.pressure - 0.28f * dt);
                s.overstoke = 0f;
                s.boilTimer = 0;
                // After a 2-second grace window (so players can still swap campfire <-> soul fire mid-brew!),
                // shut down completely and retract all overlays back to plain vanilla blocks!
                if (s.noHeatTicks >= 40) {
                    s.active = false;
                    s.fuelTicks = 0;
                    s.commissioned = false;
                    // Preserve paid inputs until the owner relights and recommissions or flushes.
                    if(!s.ingredientKeys.isEmpty())continue;
                    boolean hasOutputs = s.hasBatchContents();
                    if (!hasOutputs) {
                        toRemove.add(s);
                        continue;
                    }
                }
            }
            if(s.ventPulse>0)s.ventPulse--;
            if(s.active&&s.progress>=1&&s.finishedTicks++==0){
                s.level.playSound(null,s.anchor(),s.ruined?SoundEvents.SLIME_SQUISH:SoundEvents.BREWING_STAND_BREW,SoundSource.BLOCKS,.62f,s.ruined?.68f:1.08f);
                sendEvent(s.level,s.anchor(),s.ruined?BrewWire.EV_RUINED:BrewWire.EV_BOTTLE,s.mixTint,.75f,0);
            }
            float shellResist = 1.0f + s.topo.shellBonus();

            if (s.fuelTicks > 0 && hasHeat && s.commissioned) {
                // Insulated factory casing saves up to 30% fuel!
                int savePct = Math.round(s.topo.fuelEfficiency() * 100f);
                s.fuelSaveAccum += savePct;
                if (s.fuelSaveAccum >= 100) {
                    s.fuelSaveAccum -= 100;
                } else {
                    s.fuelTicks--;
                }
                // Expensive Auto-Mixer draws +20% extra fuel while actively stirring a brew.
                if (s.active && s.progress < 1f && s.topo.hasAutoMixer() && now % 5 == 0 && s.fuelTicks > 0) {
                    s.fuelTicks--;
                }
                float targetTemp = Math.min(1.12f, 0.44f + s.topo.heatPower() * 0.42f);
                s.temperature += (targetTemp - s.temperature) * 0.012f;
            } else {
                // No fuel / fire extinguished -> cools smoothly so nobody explodes accidentally!
                float coolRate = Math.max(0.010f, 0.018f * (1.0f - s.topo.shellBonus() * 0.45f));
                s.temperature = Math.max(0.06f, s.temperature - coolRate * dt);
                s.pressure = Math.max(0f, s.pressure - 0.045f * dt);
                s.overstoke = Math.max(0f, s.overstoke - 2.0f * dt);
            }

            // Even after a batch is bottled, a physically open outlet still bleeds residual pressure.
            if(!s.active&&s.valveOpen&&s.pressure>0)s.pressure=Math.max(0f,s.pressure-.095f*dt);

            // Active reaction physics
            if (s.active) {
                int water = water(s);
                float dryMult = water <= 0 ? 2.4f : 1.0f;

                float pressGain = Math.max(0f, s.temperature - 0.36f) * (0.042f / shellResist) * dryMult * BrewPalette.heatPressureMult(s.heatKind);
                if (s.topo.oxidation() > 0.4f) pressGain *= 1.12f;
                float pressDrop = s.valveOpen ? 0.095f : (s.topo.hasOutdoorExhaust() ? 0.036f : (s.topo.hasWaterScrubber() ? 0.028f : 0.012f));
                if(water>0)pressDrop+=.00025f*s.jacket+s.topo.pipeCoolingBonus()*.022f;
                // Once the reaction ends the pot vents residual pressure instead of
                // boiling dry while the operator empties a receiver.
                if(s.progress>=1 && water>0){
                    s.pressure=Math.max(0,s.pressure-.12f*dt);
                    s.overstoke=0;s.boilTimer=0;
                }else if(hasHeat&&s.fuelTicks>0){
                    float next=Math.clamp(s.pressure+(pressGain-pressDrop)*dt,0f,1.2f);
                    if(next>=.8f&&s.boilTimer<340)next=Math.min(next,.8f+.149f*s.boilTimer/340f);
                    if(s.overstoke>=100&&s.boilTimer>=339&&!s.valveOpen)next=Math.max(next,1f);
                    s.pressure=next;
                }

                // Slowly cook batch (heat source speed + dimming taper below 45% heatCharge)
                if (s.progress<1 && water > 0 && s.temperature >= 0.30f && hasHeat && s.fuelTicks>0) {
                    float dimMult = s.heatCharge < 0.45f ? (0.65f + 0.35f * (s.heatCharge / 0.45f)) : 1.0f;
                    float rate = (0.65f + s.temperature * 0.7f) * BrewPalette.heatSpeedMult(s.heatKind) * dimMult / (float)duration(s);
                    s.progress = Math.min(1f, s.progress + rate * dt);
                    s.mixTint = BrewPalette.blendTint(s.mixTint, s.targetTint, 0.02f * dt);
                    if (!s.topo.hasAutoMixer() && !s.wrongHeatWarned && !s.ruined) {
                        int openBeat = windowFor(s);
                        if (openBeat != 0 && (s.accents & openBeat) == 0 && (s.beatChimeMask & openBeat) == 0) {
                            s.beatChimeMask |= openBeat;
                            s.level.playSound(null, s.anchor(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.45f, 1.25f + 0.12f * Integer.bitCount(s.accents));
                        }
                    }
                    s.waterBoilTicks++;
                    int boilPeriod = 640 + Math.round(s.topo.pipeCoolingBonus() * 1400f) + (s.topo.hasOutdoorExhaust() ? 160 : 0);
                    boolean keepFinalLayer = s.progress >= 0.90f && water <= 1 && (s.valveOpen || s.topo.pipeCoolingBonus() >= 0.02f || s.topo.hasOutdoorExhaust());
                    if (s.progress<1 && !keepFinalLayer && s.waterBoilTicks >= boilPeriod) {
                        s.waterBoilTicks = 0;
                        evaporateOneLayer(s); water=water(s);s.lastTopologyTick=-100;
                    }
                    // Expensive vanilla Auto-Stirrer catches golden 25/50/75% rhythm windows automatically!
                    if (s.topo.hasAutoMixer() && !s.wrongHeatWarned && !s.ruined) {
                        int beat = windowFor(s);
                        if (beat != 0 && (s.accents & beat) == 0) {
                            if (++s.autoStirDelay >= 6) {
                                s.autoStirDelay = 0;
                                s.accents |= beat;
                                s.stirNonce++;
                                s.lastStirTick = now;
                                s.quality = Math.min(1f, s.quality + 0.075f);
                                s.progress = Math.min(0.99f, s.progress + 0.022f);
                                s.pressure = Math.max(0f, s.pressure - 0.088f);
                                s.level.playSound(null, s.anchor(), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.45f, 1.30f);
                                s.level.playSound(null, s.anchor(), SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.45f, 1.25f);
                                s.level.playSound(null, s.anchor(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.55f, 1.0f + 0.2f * Integer.bitCount(s.accents));
                                sendEvent(s.level, s.anchor(), BrewWire.EV_AUTO_STIR, s.mixTint, 1.2f, 0);
                                broadcastStill(s, false);
                            }
                        } else {
                            s.autoStirDelay = 0;
                        }
                    }
                }

                // Only commit a completed batch once. Full receivers apply back-pressure.
                if(s.progress>=1f&&water>0&&(s.topo.primaryOutputKind()!=BrewGraph.OUT_NONE||s.rackHerbs>0&&s.topo.rackPos()!=null)&&currentRoute(s,now)){
                    int units=completedUnits(s);
                    boolean accepted=false;
                    // Reserve real units for cured herbs. Ambient steam alone must never mint extra products.
                    if((s.circuit.rootFeeds(BrewGraph.OUT_RACK)||!BrewGraph.offersHerbs()&&s.rackHerbs>0)&&s.topo.rackPos()!=null&&s.rackReady==0&&s.rackHerbs>0&&units>0){
                        int reserve=(s.topo.barrelPos()!=null&&s.barrelFill<.001f?1:0)+(s.topo.powderPos()!=null&&s.powderFill<.001f?1:0);
                        s.rackReady=Math.min(s.rackHerbs,Math.max(1,units-reserve));
                        units-=s.rackReady;
                        s.rackStamp=s.batchTimestamp;s.rackRecipe=s.recipeId;s.rackQuality=s.quality;
                        s.rackTint=s.targetTint;accepted=true;
                    }
                    boolean bank=!s.legacyPaidRoute&&!s.topo.branches().isEmpty();
                    if(bank){int taken=s.branch.distribute(s,units);units-=taken;accepted|=taken>0;}
                    if(!bank&&(s.legacyPaidRoute||BrewGraph.finalForm(s.recipeId)==BrewGraph.OUT_BARREL)&&s.circuit.rootFeeds(BrewGraph.OUT_BARREL)&&s.topo.barrelPos()!=null&&(s.barrelFill<.001f||!s.legacyPaidRoute&&s.barrelStamp==s.batchTimestamp&&s.barrelFill<.999f)&&units>0){
                        int take=Math.min(s.legacyPaidRoute&&s.topo.powderPos()!=null?Math.max(1,units-1):4,Math.min(4-Math.round(s.barrelFill*4),units));
                        s.barrelFill+=take*.25f;units-=take;
                        s.barrelStamp=s.batchTimestamp;s.barrelQuality=s.quality;
                        s.barrelRecipeId=s.recipeId;s.barrelTint=s.targetTint;
                        s.barrelAgingTicks=0;s.barrelAgingTier=0;accepted=true;
                    }
                    if(!bank&&(s.legacyPaidRoute||BrewGraph.finalForm(s.recipeId)!=BrewGraph.OUT_BARREL)&&s.circuit.rootFeeds(BrewGraph.OUT_POWDER)&&s.topo.powderPos()!=null&&(s.powderFill<.001f||!s.legacyPaidRoute&&s.powderStamp==s.batchTimestamp&&s.powderFill<.999f)&&units>0){
                        int take=Math.min(2-Math.round(s.powderFill*2),units);
                        s.powderFill+=take*.5f;units-=take;
                        s.powderStamp=s.batchTimestamp;s.powderQuality=s.quality;
                        s.powderRecipeId=s.recipeId;s.powderTint=BrewPalette.blendTint(s.targetTint,0xF5F8FC,.45f);accepted=true;
                    }

                    if(accepted){
                        BlockPos outP = s.topo.primaryOutputPos();
                        if(units>0)s.pendingUnits=units;
                        else finishBatchReset(s.level,s);
                        s.level.playSound(null,outP!=null?outP:s.anchor(),SoundEvents.POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON,SoundSource.BLOCKS,.8f,1.05f);
                        s.level.playSound(null,s.anchor(),SoundEvents.BREWING_STAND_BREW,SoundSource.BLOCKS,.7f,1.25f);
                        if(outP!=null)sendEvent(s.level,outP,BrewWire.EV_SPLASH,s.targetTint,.85f,0);
                    }
                }

                // Warning sounds at 60..95% pressure
                if (s.warnCooldown > 0) s.warnCooldown--;
                if (hasHeat && s.fuelTicks>0 && s.progress<1 && !s.valveOpen && s.pressure >= 0.80f && s.warnCooldown == 0) {
                    s.warnCooldown = s.pressure >= 0.92f ? 26 : 48;
                    s.level.playSound(null, s.topo.valvePos() != null ? s.topo.valvePos() : s.anchor(),
                        SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.85f, s.pressure >= 0.92f ? 1.8f : 1.35f);
                    sendEvent(s.level, s.anchor(), BrewWire.EV_BOIL_WARN, 0xFF5522, s.pressure, 0);
                } else if (hasHeat && s.fuelTicks>0 && s.progress<1 && !s.valveOpen && s.pressure >= 0.60f && s.warnCooldown == 0) {
                    s.warnCooldown = 55;
                    s.level.playSound(null, s.anchor(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.45f, 1.75f);
                }

                if(s.active&&s.progress<1&&s.pressure>=.8f&&!s.valveOpen&&hasHeat&&s.fuelTicks>0){
                    s.boilTimer++;
                    if(s.boilTimer%24==1){
                        s.level.sendParticles(ParticleTypes.LARGE_SMOKE,s.anchor().getX()+.5,s.anchor().getY()+1.1,s.anchor().getZ()+.5,6,.24,.14,.24,.025);
                        s.level.playSound(null,s.anchor(),SoundEvents.ANVIL_LAND,SoundSource.BLOCKS,.48f,.54f+s.boilTimer/550f);
                    }
                    // Sustained neglected overpressure scorches a valid recipe into Жужево before rupture!
                    if(s.boilTimer==220 && !s.ruined){
                        s.ruined=true;
                        s.recipeId=BrewPalette.ZHUZEVO_ID;
                        s.targetTint=BrewPalette.tint(BrewPalette.ZHUZEVO_ID);
                        s.mixTint=BrewPalette.blendTint(s.mixTint,s.targetTint,0.70f);
                        s.quality=0.20f;
                        s.yieldCap=1;
                        s.level.playSound(null,s.anchor(),SoundEvents.SLIME_SQUISH,SoundSource.BLOCKS,.85f,.62f);
                        s.level.playSound(null,s.anchor(),SoundEvents.BREWING_STAND_BREW,SoundSource.BLOCKS,.65f,.52f);
                        sendEvent(s.level,s.anchor(),BrewWire.EV_RUINED,s.targetTint,1.15f,0);
                        broadcastStill(s,false);
                    }
                    if(s.boilTimer>=340&&s.pressure>=1&&s.overstoke>=100)toDetonate.add(s);
                    else if(s.boilTimer>=360&&s.pressure>=.95f)toRupture.add(s);
                } else {s.boilTimer=0;s.overstoke=0;}
            }

            // Run downstream first: no unit can cross two machines on the same tick.
            if(now%20==0)stepCircuit(s,now);
            // Barrel aging (I -> II -> III)
            if (s.barrelFill >= 0.24f && s.barrelAgingTier < 3) {
                s.barrelAgingTicks++;
                if (s.barrelAgingTicks >= 1200 && s.barrelAgingTier == 0) s.barrelAgingTier = 1;
                else if (s.barrelAgingTicks >= 3000 && s.barrelAgingTier == 1) s.barrelAgingTier = 2;
                else if (s.barrelAgingTicks >= 5400 && s.barrelAgingTier == 2) s.barrelAgingTier = 3;
            }

            // Smoking rack infusion from steam
            if (s.rackHerbs > 0 && (s.rackReady>0 || s.steamRate() > 0.05f || (rooms.roomForAnchor(s.anchor()) != null && rooms.roomForAnchor(s.anchor()).density > 0.15f))) {
                if(s.rackReady==0)s.rackTint=s.mixTint;
                s.rackInfuse = Math.min(1f, s.rackInfuse + 0.03f * dt);
            }

            // Accumulate into merged room
            BrewRoomManager.Room r = rooms.roomForAnchor(s.anchor());
            if (r != null) {
                if(s.batchTimestamp>0&&s.steamRate()>0){r.traceStamp=s.batchTimestamp;r.traceRecipe=s.recipeId;}
                roomSteamSum.merge(r.id, s.steamRate(), Float::sum);
                int[] acc = roomTintSum.computeIfAbsent(r.id, k -> new int[4]);
                int t = s.mixTint;
                acc[0] += (t >> 16) & 255;
                acc[1] += (t >> 8) & 255;
                acc[2] += t & 255;
                acc[3]++;
            }

            if (now - s.lastSentTick >= 12) {
                broadcastStill(s, false);
                s.lastSentTick = now;
            }
        }

        // Queue ruptures & 5-TNT detonations cleanly into the staggered cascade queue!
        for (Still s : toDetonate) {
            removeStill(s);
            rooms.enqueueBlast(s.level, s.anchor(), 7.8f, true, now);
        }
        for (Still s : toRupture) {
            removeStill(s);
            rooms.enqueueBlast(s.level, s.anchor(), 4.0f, false, now);
        }
        for (Still s : toRemove) {
            changed(s.level,s.anchor());
            removeStill(s);
        }

        // 4. Step room density, residue deposits, effects, and 1-packet-per-room sync (every 20t)!
        if (now % 20 == 0) {
            for (BrewRoomManager.Room r : rooms.rooms()) {
                float sum = roomSteamSum.getOrDefault(r.id, 0f);
                float combined = BrewRoomManager.combinedSteamRate(sum, r.stillAnchors.size(), r.volume);
                r.density = BrewRoomManager.stepDensity(r.density, combined, r.ventFactor, 1.0f);
                int[] tc = roomTintSum.get(r.id);
                if (tc != null && tc[3] > 0) {
                    int nr = tc[0] / tc[3], ng = tc[1] / tc[3], nb = tc[2] / tc[3];
                    r.mixTint = BrewPalette.blendTint(r.mixTint, (nr << 16) | (ng << 8) | nb, 0.25f);
                }
                if (r.density >= 0.42f && rng.nextFloat() < r.density * 0.45f) {
                    rooms.maybeDepositResidue(r, rng);
                }
                // Personal exposure now comes from the actual local air cell, not a room bounding box.

                boolean changed = Math.abs(r.density - r.lastSentDensity) >= 0.03f
                    || r.residues.size() != r.lastSentResidue
                    || now - r.lastSentTick >= 40;
                if (changed) {
                    broadcastRoom(r);
                    r.lastSentTick = now;
                    r.lastSentDensity = r.density;
                    r.lastSentResidue = r.residues.size();
                }
                // Distant rooftop chimney plume clue (36..72 blocks) every 40t!
                if (now % 40 == 0 && r.density > 0.12f) {
                    for (int i = 0; i < r.exhausts.size(); i++) {
                        if (r.exhaustTypes.get(i) == BrewGraph.EXHAUST_OUTDOOR) {
                            sendFarPlume(r.level, r.exhausts.get(i), BrewPalette.steamTint(r.mixTint), r.density);
                        }
                    }
                }
            }
            rooms.pruneIdleRooms();if(now%100==0)rooms.save(srv);
        }
    }

    private void absorbDroppedItems(Still s, long now) {
        if (s.topo.vats().isEmpty()) return;
        for (BlockPos v : s.topo.vats()) {
            if (BrewGraph.waterLevel(s.level.getBlockState(v)) <= 0) continue;
            AABB box = new AABB(v.getX(), v.getY(), v.getZ(), v.getX() + 1, v.getY() + 1.25, v.getZ() + 1);
            List<ItemEntity> items = s.level.getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive() && !e.getItem().isEmpty());
            for (ItemEntity ent : items) {
                ItemStack st = ent.getItem();
                if (st.is(Items.GLASS_BOTTLE) || st.is(Items.BUCKET) || st.is(Items.WATER_BUCKET) || BrewPalette.fuelTicks(st) > 0 && !recipeInput(st) && !st.is(Items.BLAZE_POWDER)) {
                    continue;
                }
                if (s.ingredientKeys.size() >= 6) break;
                ItemStack one = st.copyWithCount(1);
                String key = BrewRecipeBridge.ingredientKey(one);
                if (key.isEmpty()) continue;
                int tint = BrewPalette.ingredientTint(one);
                st.shrink(1);
                if (st.isEmpty()) ent.discard();else ent.setItem(st.copy());
                if(one.is(Items.POTION))s.level.addFreshEntity(new ItemEntity(s.level,v.getX()+.5,v.getY()+1.1,v.getZ()+.5,new ItemStack(Items.GLASS_BOTTLE)));
                if(s.ingredientKeys.isEmpty()){
                    s.batchTimestamp=stamp();

                }
                s.temperature=Math.max(s.temperature,0.36f);
                s.samples.add(one);
                s.ingredientKeys.add(key);
                s.mixTint = BrewPalette.blendTint(s.mixTint, tint, 0.35f);
                resolveRecipe(s,s.topo.soulMode(),tint);
                s.level.playSound(null, v, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.55f, 1.1f);
                sendEvent(s.level, v, BrewWire.EV_DROP_IN, tint, 0.9f, 0);
                broadcastStill(s, false);
            }
        }
    }

    private void evaporateOneLayer(Still s) {
        for (BlockPos v : s.topo.vats()) {
            BlockState bs = s.level.getBlockState(v);
            if (!bs.is(Blocks.WATER_CAULDRON)) continue;
            int lvl = bs.getValue(LayeredCauldronBlock.LEVEL);
            if (lvl > 1) {
                s.level.setBlock(v, bs.setValue(LayeredCauldronBlock.LEVEL, lvl - 1), 3);
            } else {
                s.level.setBlock(v, Blocks.CAULDRON.defaultBlockState(), 3);
            }
            return;
        }
    }

    private void finishBatchReset(ServerLevel sl, Still s) {
        s.pendingUnits=0;
        if(s.portions>1){
            s.portions--;
            s.progress=1;
            broadcastStill(s,false);
            return;
        }
        s.legacyPaidRoute=false;
        s.samples.clear();
        s.active = false;
        s.ruined = false;
        s.progress = 0f;
        s.ingredientKeys.clear();
        s.accents=0;s.beatChimeMask=0;s.wrongHeatWarned = false;s.boilTimer=0;s.overstoke=0;s.waterBoilTicks=0;s.autoStirDelay=0;
        broadcastStill(s, false);
    }

    private static boolean hasMask(ServerPlayer sp) {
        return BrewPalette.isMaskItem(sp.getOffhandItem())
            || BrewPalette.isMaskItem(sp.getItemBySlot(EquipmentSlot.HEAD));
    }

    private boolean isProtectedFromBlast(ServerLevel level, BlockPos pos) {
        if (OwnedSurfaces.owned(level, pos) || DungeonHabitat.prevents(level, MobCategory.MONSTER, pos)) return true;
        // Guard the entire maximum blast envelope, including explosions just outside the arena.
        var cursor=new BlockPos.MutableBlockPos();
        for(int x=-16;x<=16;x++)for(int z=-16;z<=16;z++)for(int y=-16;y<=16;y++){
            if(x*x+y*y+z*z>256)continue;
            cursor.set(pos.getX()+x,pos.getY()+y,pos.getZ()+z);
            if(OwnedSurfaces.owned(level,cursor)||DungeonHabitat.prevents(level,MobCategory.MONSTER,cursor))return true;
        }
        return false;
    }

    private void executeSafeBlast(BrewRoomManager.PendingBlast b) {
        ServerLevel sl = b.level();
        BlockPos pos = b.pos();
        if (!sl.hasChunkAt(pos)) return;
        for(var room:rooms.rooms())if(room.level==sl&&room.containsWorldPoint(pos.getX(),pos.getY()+1,pos.getZ())){
            room.density=1;
            for(int j=0;j<64;j++)rooms.maybeDepositResidue(room,rng);
        }
        boolean protectedZone = isProtectedFromBlast(sl, pos);
        Level.ExplosionInteraction mode = protectedZone
            ? Level.ExplosionInteraction.NONE
            : Level.ExplosionInteraction.BLOCK;
        // Remove cauldron core cleanly on rupture/detonation so it visually blows apart.
        if (!protectedZone && (sl.getBlockState(pos).is(Blocks.WATER_CAULDRON) || sl.getBlockState(pos).is(Blocks.CAULDRON))) {
            sl.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
        // Capture adjacent fueled vessels before blast physics can erase their heat sources.
        if (b.fullMoonshine()) {
            var nearby = new ArrayList<Still>();
            for (Still other : stills.values()) {
                if (!protectedZone && other.level == sl && loaded(other) && other.active && other.fuelTicks>0 && lit(other) && !other.valveOpen && other.anchor().distSqr(pos) <= 25.0) {
                    other.pressure = Math.max(other.pressure, 1.05f);
                    other.overstoke = 100f;
                    nearby.add(other);
                }
            }
            for (Still other : nearby) {
                removeStill(other);
                rooms.enqueueBlast(sl, other.anchor(), 7.8f, true, sl.getGameTime());
            }
        }
        sl.explode(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, b.power(),
            b.fullMoonshine() && !protectedZone, mode);
        sl.sendParticles(b.fullMoonshine() ? ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : ParticleTypes.WHITE_SMOKE,
            pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, b.fullMoonshine() ? 36 : 16, 1.5, 1.2, 1.5, 0.06);
        sl.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5,
            b.fullMoonshine() ? 28 : 10, 1.2, 0.9, 1.2, 0.14);
        sendEvent(sl, pos, b.fullMoonshine() ? BrewWire.EV_DETONATE : BrewWire.EV_RUPTURE, 0xFF6622, b.fullMoonshine() ? 2.2f : 1.1f, 0);
        // Chain-react any neighboring active stills inside 5 blocks via staggered queue!
        sendFarPlume(sl,pos.above(),0x52483E,b.fullMoonshine()?2f:1f);
        rooms.markDirtyNear(sl, pos);
    }

    private static boolean isBrewPowder(ItemStack stack){
        var data=stack.get(DataComponents.CUSTOM_DATA);
        if(data==null)return false;
        var tag=data.copyTag();
        return tag.getLongOr("cm_brew_timestamp",0)>0 && BrewPalette.productSuffix(BrewGraph.OUT_POWDER).equals(tag.getStringOr("cm_brew_form",""));
    }

    ItemStack buildProductStack(String id, byte outputKind, byte agingTier, float quality, long batchTs) {
        String resolvedId = BrewPalette.isRuinedId(id) ? BrewPalette.ZHUZEVO_ID : id;
        boolean isZhuzevo = BrewPalette.ZHUZEVO_ID.equals(resolvedId);
        ItemStack real = BrewRecipeBridge.createProduct(resolvedId, 1);
        ItemStack stack = real.isEmpty() ? new ItemStack(Items.POTION, 1) : real;
        String baseName = BrewPalette.displayName(resolvedId);
        String suffix = BrewPalette.productSuffix(outputKind);
        String age = (!isZhuzevo && agingTier > 0) ? " " + BrewPalette.agingRoman(agingTier) : "";
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(baseName + " (" + suffix + ")" + age));
        int pct = isZhuzevo ? Math.clamp(Math.round(quality * 100), 5, 30) : Math.clamp(Math.round(quality * 100 + agingTier * 7), 15, 100);
        if(batchTs<=0)batchTs=stamp();
        String batchCode=batch(batchTs);
        stack.set(DataComponents.LORE, new ItemLore(isZhuzevo ? List.of(
            Component.literal("Брак варки · Партия #" + batchCode),
            Component.literal("Причина: неверный рецепт, жар или перегрев")
        ) : List.of(
            Component.literal("Чистота: " + pct + "% · Партия #" + batchCode),
            Component.literal("Форма: " + suffix + (agingTier > 0 ? " · выдержка " + age : ""))
        )));
        var existing = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = existing == null ? new CompoundTag() : existing.copyTag();
        tag.putString("cm_brew_id", resolvedId);
        tag.putString("cm_brew_form", suffix);tag.putInt("cm_brew_route_version",1);
        tag.putInt("cm_brew_aging", isZhuzevo ? 0 : agingTier);
        tag.putInt("cm_brew_quality", pct);
        tag.putString("cm_brew_batch", batchCode);tag.putLong("cm_brew_timestamp",batchTs);
        if(outputKind==BrewGraph.OUT_POWDER&&BrewGraph.finalForm(resolvedId)==BrewGraph.OUT_PRESS){tag.putBoolean("cm_brew_intermediate",true);stack.set(DataComponents.CUSTOM_NAME,Component.literal(baseName+" (гранулят для пресса)"));}
        if (isZhuzevo) tag.putBoolean("cm_brew_ruined", true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    static void giveOrDrop(ServerPlayer sp, ItemStack stack) {
        if (!sp.getInventory().add(stack) && !stack.isEmpty()) {
            ItemEntity drop = new ItemEntity(sp.level(), sp.getX(), sp.getY() + 0.3, sp.getZ(), stack);
            drop.setTarget(sp.getUUID());
            sp.level().addFreshEntity(drop);
        }
    }

    // A changed ingredient list or heat source starts a fresh reaction. No carrying
    // progress from a cheap mixture to a different recipe on the final tick.
    private static void resolveRecipe(Still s,boolean soul,int tint) {
        s.finishedTicks=0;s.recipeSoul=soul;s.progress=0;s.accents=0;s.beatChimeMask=0;s.autoStirDelay=0;
        s.quality=.55f;s.wrongHeatWarned=false;s.ruined=false;
        if(s.ingredientKeys.size()<3)return;
        var m=BrewRecipeBridge.match(s.ingredientKeys,soul);
        s.wrongHeatWarned=m.wrongHeat();
        boolean valid=m.known()&&!m.wrongHeat()&&!BrewPalette.isRuinedId(m.id());
        if (valid) {
            s.recipeId=m.id();
            s.ruined=false;
            s.targetTint=BrewPalette.tint(m.id());
            s.cookSeconds=m.seconds();
            s.yieldCap = m.yieldLimit();
            s.quality=Math.clamp(.85f-m.errors()*.16f+s.topo.pipePurityBonus()+BrewPalette.heatPurityDelta(s.heatKind),.45f,1f);
        } else {
            s.recipeId=BrewPalette.ZHUZEVO_ID;
            s.ruined=true;
            s.targetTint=BrewPalette.tint(BrewPalette.ZHUZEVO_ID);
            s.cookSeconds=38;
            s.yieldCap=1;
            s.quality=.22f;
        }
        s.active=true;
        s.mixTint=BrewPalette.blendTint(s.mixTint,s.targetTint,.45f);
    }

    static String reliefHint(Still s){
        if(s.wheel!=null)return "ПКМ по вынесенному вентилю давления";
        if(s.topo.hasPhysicalValve())return "ПКМ по вентилю давления на корпусе";
        return s.anchor().equals(s.topo.valvePos())?"ПКМ медным слитком по чану":"ПКМ по вентилю давления";
    }
    static String readyHint(Still s){
        String label="Готово ("+BrewPalette.displayName(s.recipeId)+")"+(s.pendingUnits>0?" ×"+s.pendingUnits:"");
        // Consult the same real paid route and reachable product nodes used by distribution.
        if(s.legacyPaidRoute){
            if(canBottleVat(s))return label+" · ПКМ пустой бутылкой"+(BrewGraph.offersHerbs()?" или сушилка":"");
            return label+" · освободи подключённый приёмник";
        }
        int form=BrewGraph.finalForm(s.recipeId),input=form==BrewGraph.OUT_BARREL?BrewGraph.OUT_BARREL:BrewGraph.OUT_POWDER;
        var ends=s.circuit==null?List.<Map.Entry<Integer,BlockPos>>of():s.branch.nodes(s,input,0);
        if(ends.isEmpty()){
            if(canBottleVat(s))return label+" · ПКМ пустой бутылкой";
            return label+(form==BrewGraph.OUT_PRESS?" · нужен маршрут котёл → выпариватель → пресс":" · подключи выпариватель")+" · проверь краны";
        }
        if(form==BrewGraph.OUT_PRESS){
            boolean hasPress=false;
            for(var e:ends)if(!s.branch.nodes(s,BrewGraph.OUT_PRESS,e.getKey()).isEmpty()){hasPress=true;break;}
            if(!hasPress)return label+" · выпариватель подключён; соедини его с прессом, проверь краны";
        }
        return label+" · освободи приёмник или выходную воронку";
    }
    static String inspect(Still s,BlockPos pos) {
        for(var b:s.topo.branches())if(b.core().equals(pos))return s.branch.description(s,pos);
        if(s.boundsProblem!=null)return s.boundsProblem;
        String valve=reliefHint(s);
        if(s.progress>=1&&s.active&&s.topo.vats().contains(pos)&&s.topo.barrelPos()==null&&s.topo.powderPos()==null&&s.rackHerbs==0)
            return readyHint(s);
        if(s.pressure>=.8f&&!s.valveOpen)return "Давление "+Math.round(100*s.pressure)+"% · открой клапан · "+valve;
        String exhaustLabel=s.topo.hasOutdoorExhaust()?"улица":s.topo.hasWaterScrubber()?"скруббер":"внутри!";
        int coolPct=Math.round(s.topo.pipeCoolingBonus()*100f);
        int purPct=Math.round(s.topo.pipePurityBonus()*100f);
        int fuelPct=Math.round(s.topo.fuelEfficiency()*100f);
        String mixerTag=s.topo.hasAutoMixer()?" · автомешалка":(s.topo.hasMixer()?" · рама":"");
        String extras=(coolPct>0?" · охл. +"+coolPct+"%":"")+(purPct>0?" · чист. +"+purPct+"%":"")+(fuelPct>0?" · топл. -"+fuelPct+"%":"")+mixerTag+(s.topo.tapPos()!=null?" · кран":"")+(s.topo.glass().isEmpty()?"":" · стекло "+s.topo.glass().size())+" · "+BrewPalette.heatSourceLabel(s.heatKind)+" "+Math.round(s.heatCharge*100f)+"% · пар: "+exhaustLabel;
        if(s.topo.isSculptural() && (s.topo.shell().contains(pos) || s.topo.glass().contains(pos) || s.topo.cask().contains(pos))){
            String kind=switch(s.topo.styleKind()){
                case BrewGraph.STYLE_OXIDIZED -> "Окисленная станция";
                case BrewGraph.STYLE_FORGE -> "Чёрная кузница";
                case BrewGraph.STYLE_CASK -> "Дубовая бочка";
                default -> "Медный котёл";
            };
            return kind+" · чаны "+s.topo.vatCount()+"/25 · корпус "+s.topo.shell().size()+" · трубы "+s.topo.pipes().size()+"/64"+extras+" · жар "+Math.round(Math.min(100,s.temperature*100))+"% · давл. "+Math.round(Math.min(100,s.pressure*100))+"%";
        }
        if(pos.equals(s.topo.barrelPos())){
            if(s.barrelFill<.24f)return "Бочка пуста · дождись окончания варки";
            int tier=s.barrelAgingTier;
            int next=tier==0?1200:tier==1?3000:5400;
            return "Бочка · "+Math.round(4*s.barrelFill)+" бут. · "+(tier==0?"свежее":BrewPalette.agingRoman(s.barrelAgingTier))
                +(tier<3?" · до "+BrewPalette.agingRoman((byte)(tier+1))+" "+Math.max(0,(next-s.barrelAgingTicks+19)/20)+" с":"")+" · ПКМ бутылкой";
        }
        if(pos.equals(s.topo.powderPos()))return s.powderFill>=.45f?"Кристаллы ×"+Math.round(2*s.powderFill)+" · соскобли щёткой":"Лоток пуст · дождись кристаллов";
        if((BrewGraph.offersHerbs()||s.rackHerbs>0)&&pos.equals(s.topo.rackPos()))return s.rackHerbs==0?"Сушилка · подвесь ламинарию":s.rackReady==0?"Пучки "+s.rackHerbs+"/4 · заверши варку":
            s.rackInfuse>=.65f?"Готово ×"+s.rackReady+" · оберни бумагой":"Пропитка "+Math.round(s.rackInfuse*100)+"% · жди 65%";
        if(pos.equals(s.topo.pressPos()))return s.pressLoaded?"Пресс · "+s.pressHits+"/3 · ударь ПКМ":"Пресс · загрузи порошок, затем три удара ПКМ";
        if(s.topo.pipes().contains(pos)){
            for(var gate:s.gates)if(gate.pos().equals(pos)||gate.cut().equals(pos))return "Продуктовая труба · кран перекрытия: "+(gate.open()?"открыт":"закрыт")+" · клапан давления отдельно: "+(s.valveOpen?"открыт":"закрыт");
            return "Трубы "+s.topo.pipeSpan()+"/64 · охл. +"+coolPct+"% · чист. +"+purPct+"% · клапан давления "+(s.valveOpen?"открыт":"закрыт")+" · "+valve;
        }
        if(water(s)==0)return "Чан пуст · долей воду из ведра";
        if(s.wrongHeatWarned)return "Неверный жар (выйдет Жужево) · нужен "+(s.topo.soulMode()?"обычный огонь":"огонь душ");
        if(s.ruined&&s.active&&s.progress<1)return "Жужево (брак) · "+(int)(100*s.progress)+"% · слей котёл (Shift+ПКМ пустым ведром)";
        if(s.progress>=1)return readyHint(s);
        if(s.fuelTicks<=0)return "Завод готов · "+BrewPalette.heatRefuelHint(s.heatKind)+" · компоненты "+s.ingredientKeys.size()+"/6"+extras;
        if(!s.active)return "Компоненты "+s.ingredientKeys.size()+"/6 (минимум 3) · добавь ингредиент"+extras;
        if(s.temperature<.30f)return "Прогрев · "+Math.round(s.temperature*100)+" / 30%";
        int eta=(int)Math.ceil((1-s.progress)*duration(s)/(.65+s.temperature*.7));
        String cue=s.topo.hasAutoMixer()?"автомешалка ("+Integer.bitCount(s.accents)+"/3)":((windowFor(s)&~s.accents)!=0?"помешай палкой сейчас":"качество "+Math.round(s.quality*100)+"%");
        String load=s.topo.vatCount()>1?" ×"+s.portions+"/"+capacity(s):"";
        if(s.progress<.5f&&s.portions<capacity(s)&&!BrewPalette.isRuinedId(s.recipeId))cue="ещё порция · Shift + ПКМ палкой";
        String ventTag=" · пар: "+exhaustLabel+(coolPct>0?" · охл. +"+coolPct+"%":"");
        return BrewPalette.displayName(s.recipeId)+load+" · "+(int)(100*s.progress)+"% · ≈"+eta+" с · "+cue+ventTag;
    }

    private static void sendHint(ServerPlayer sp, String text) {
        if(sp==null)return;
        long tick=sp.level().getGameTime();
        if(tick-INSTANCE.hintTicks.getOrDefault(sp.getUUID(),-100L)<6)return;
        INSTANCE.hintTicks.put(sp.getUUID(),tick);
        sp.sendSystemMessage(Component.literal(text), true);
    }

    private void broadcastRoom(BrewRoomManager.Room r) {
        BrewWire.RoomFrame f = r.toFrame();
        double cx = (r.minX + r.maxX) * 0.5, cy = (r.minY + r.maxY) * 0.5, cz = (r.minZ + r.maxZ) * 0.5;
        for (ServerPlayer sp : r.level.players()) {
            if (sp.distanceToSqr(cx, cy, cz) <= 36.0 * 36.0) {
                if(ServerPlayNetworking.canSend(sp,f.type()))ServerPlayNetworking.send(sp, f);
            }
        }
    }

    private static boolean near(ServerPlayer p,BlockPos a) {
        return p.distanceToSqr(a.getX()+.5,a.getY()+.5,a.getZ()+.5)<=34.0*34.0;
    }
    private static boolean nearVisiblePart(ServerPlayer p,BrewGraph.Topology t){
        if(near(p,t.anchor()) || t.valvePos()!=null && near(p,t.valvePos()))return true;
        for(var cell:t.pipes())if(near(p,cell))return true;
        return false;
    }

    void broadcastStill(Still s, boolean remove) {
        BrewWire.StillFrame f = s.toFrame(remove);
        var gauges=remove?List.<FactoryFittings.Meter>of():FactoryFittings.instruments(s.level,s);
        if(!gauges.equals(s.lastGauges)){Set<BlockPos> changed=new HashSet<>();for(var a:s.lastGauges)changed.add(a.backing());for(var a:gauges)changed.add(a.backing());s.lastGauges=gauges;
            for(var q:changed)if(s.level.hasChunkAt(q))s.level.updateNeighbourForOutputSignal(q,s.level.getBlockState(q).getBlock());}
        var panel=new FactoryFittings.Frame(s.anchor(),remove?List.of():s.gates,gauges);var forks=new BrewWire.BranchFrame(s.anchor(),remove?List.of():s.branch.readouts(s));
        for(ServerPlayer sp:s.level.players())if(nearVisiblePart(sp,s.topo)){
            if(!remove&&s.topo.vatCount()>9&&ServerPlayNetworking.canSend(sp,BrewWire.BankFrame.ID))ServerPlayNetworking.send(sp,new BrewWire.BankFrame(f));
            else if(ServerPlayNetworking.canSend(sp,f.type()))ServerPlayNetworking.send(sp,f);if(ServerPlayNetworking.canSend(sp,FactoryFittings.Frame.ID))ServerPlayNetworking.send(sp,panel);if(ServerPlayNetworking.canSend(sp,BrewWire.BranchFrame.ID))ServerPlayNetworking.send(sp,forks);
        }
    }

    void sendEvent(ServerLevel sl, BlockPos pos, byte kind, int tint, float power, int dir) {
        var f = new BrewWire.EventFrame(kind, pos.immutable(), tint, power, dir);
        for (ServerPlayer sp : sl.players()) {
            if (sp.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 40.0 * 40.0) {
                if(ServerPlayNetworking.canSend(sp,f.type()))ServerPlayNetworking.send(sp, f);
            }
        }
    }

    private void sendFarPlume(ServerLevel sl, BlockPos pos, int tint, float density) {
        var f = new BrewWire.EventFrame(BrewWire.EV_PLUME_FAR, pos.immutable(), tint, density, 0);
        for (ServerPlayer sp : sl.players()) {
            double d2 = sp.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (d2 >= 28.0 * 28.0 && d2 <= 72.0 * 72.0) {
                if(ServerPlayNetworking.canSend(sp,f.type()))ServerPlayNetworking.send(sp, f);
            }
        }
    }

    // Read-only accessors and Copper Golem automation hooks
    public int activeStillCount() { return stills.size(); }
    public BrewRoomManager roomManager() { return rooms; }
    public BrewGolemManager golemManager() { return golems; }
    public Still stillAt(BlockPos pos) {
        BlockPos a = blockToAnchor.get(pos);
        return a == null ? null : stills.get(a);
    }

    Collection<Still> activeStillsSnapshot() { return List.copyOf(stills.values()); }

    Still nearestStill(ServerLevel sl, BlockPos pos, double maxDist) {
        Still best = null;
        double bestSq = maxDist * maxDist;
        for (Still s : stills.values()) {
            if (s.level != sl) continue;
            double d = s.anchor().distSqr(pos);
            if (d <= bestSq) { bestSq = d; best = s; }
        }
        return best;
    }

    Still getOrCreateStillForGolem(ServerLevel sl, BlockPos seed, long nowTick) {
        return getOrCreateStill(sl, seed, nowTick);
    }

    int windowForStill(Still s) { return windowFor(s); }

    static boolean isBrewPowderStack(ItemStack stack) { return isBrewPowder(stack); }

    ItemStack golemStoke(Still s, BlockPos pos, ItemStack fuelStack) {
        if (fuelStack.isEmpty()) return ItemStack.EMPTY;
        if(BrewPalette.heatChargeGain(s.heatKind,fuelStack)<=0 || s.fuelTicks>=s.maxFuelTicks*2 && s.heatCharge>=.96f)return fuelStack;
        int addFuel = BrewPalette.fuelTicks(fuelStack);
        boolean wasLava = fuelStack.is(Items.LAVA_BUCKET);
        stoke(null, s.level, s, pos == null ? s.anchor() : pos, fuelStack, addFuel);
        return wasLava ? new ItemStack(Items.BUCKET) : ItemStack.EMPTY;
    }

    ItemStack golemFillWater(Still s, ItemStack bucket) {
        if (!bucket.is(Items.WATER_BUCKET)) return bucket;
        for (BlockPos v : s.topo.vats()) {
            BlockState bs = s.level.getBlockState(v);
            if (BrewGraph.isCauldron(bs) && BrewGraph.waterLevel(bs) < 3) {
                s.level.setBlock(v, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 3);
                s.pressure = Math.max(0f, s.pressure - 0.25f);
                s.level.playSound(null, v, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8f, 1.05f);
                sendEvent(s.level, v, BrewWire.EV_SPLASH, 0x4EA3FF, 0.9f, 0);
                s.lastTopologyTick = -100;
                broadcastStill(s, false);
                return new ItemStack(Items.BUCKET);
            }
        }
        return bucket;
    }

    ItemStack golemAddIngredient(Still s, ItemStack stack) {
        if (stack.isEmpty() || s.ingredientKeys.size() >= 6) return stack;
        String key = BrewRecipeBridge.ingredientKey(stack);
        if (key.isEmpty()) return stack;
        int ingTint = BrewPalette.ingredientTint(stack);
        boolean wasPotion = stack.is(Items.POTION);
        s.samples.add(stack.copyWithCount(1));
        s.commissioned = true;
        s.ingredientKeys.add(key);

        s.temperature = Math.max(s.temperature, 0.36f);
        s.mixTint = BrewPalette.blendTint(s.mixTint, ingTint, 1.0f / Math.max(1.5f, s.ingredientKeys.size() * 0.7f));
        if (s.ingredientKeys.size() == 1) s.batchTimestamp = stamp();
        resolveRecipe(s, s.topo.soulMode(), ingTint);
        s.level.playSound(null, s.anchor(), SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.65f, 1.05f);
        sendEvent(s.level, s.anchor(), BrewWire.EV_DROP_IN, ingTint, 1.0f, 0);
        broadcastStill(s, false);
        return wasPotion ? new ItemStack(Items.GLASS_BOTTLE) : ItemStack.EMPTY;
    }

    void golemStir(Still s, long nowTick) {
        if (!s.active || s.ruined || nowTick - s.lastStirTick < 12) return;
        s.stirNonce++;
        s.lastStirTick = nowTick;
        int beat = windowFor(s);
        boolean timely = beat != 0 && (s.accents & beat) == 0 && s.fuelTicks > 0 && s.temperature >= 0.30f && !s.wrongHeatWarned;
        if (timely) {
            s.accents |= beat;
            s.quality = Math.min(1f, s.quality + 0.075f);
            s.progress = Math.min(0.99f, s.progress + 0.022f);
            s.pressure = Math.max(0f, s.pressure - 0.088f);
            s.level.playSound(null, s.anchor(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f, 1.0f + 0.2f * Integer.bitCount(s.accents));
        }
        s.level.playSound(null, s.anchor(), SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.55f, 1.2f);
        sendEvent(s.level, s.anchor(), BrewWire.EV_STIR, s.mixTint, 1.0f, 0);
        broadcastStill(s, false);
    }

    boolean currentRoute(Still s,long now){
        if(!loaded(s))return false;
        if(s.lastTopologyTick!=now)refreshTopology(s,now);
        return stills.get(s.anchor())==s && s.boundsProblem==null && s.commissioned;
    }
    void stepCircuit(Still s,long now){
        if(!s.commissioned||s.boundsProblem!=null||s.suspended)return;
        if((s.powderFill>=.49f && !s.pressLoaded || s.barrelFill>=.249f&&s.powderFill<=.501f) && !currentRoute(s,now))return;
        if(!s.topo.branches().isEmpty()&&!s.legacyPaidRoute){if(currentRoute(s,now)&&s.branch.advance(s,now))broadcastStill(s,false);return;}
        // Tube travel is paced by real length. Only equivalent units from the same signed batch may share a buffer.
        int toPress=s.circuit.distance(BrewGraph.OUT_POWDER,BrewGraph.OUT_PRESS);
        if(BrewGraph.finalForm(s.powderRecipeId)==BrewGraph.OUT_PRESS&&toPress>0 && now/20%Math.max(1,(toPress+3)/4)==0 && !s.pressLoaded && s.powderFill>=.49f){
            s.powderFill=Math.max(0,s.powderFill-.5f);s.pressLoaded=true;s.pressHits=0;
            s.pressStamp=s.powderStamp;s.pressTint=s.powderTint;s.pressRecipeId=s.powderRecipeId;s.pressQuality=s.powderQuality;
            sendEvent(s.level,s.topo.pressPos(),BrewWire.EV_DROP_IN,s.pressTint,.45f,0);broadcastStill(s,false);
        }
        int toTray=s.circuit.distance(BrewGraph.OUT_BARREL,BrewGraph.OUT_POWDER);
        if(s.legacyPaidRoute&&toTray>0 && now/20%Math.max(1,(toTray+3)/4)==0 && s.barrelFill>=.249f && s.powderFill<=.501f && (s.powderFill<.001f || s.powderStamp==s.barrelStamp)){
            s.barrelFill=Math.max(0,s.barrelFill-.25f);s.powderFill=Math.min(1,s.powderFill+.5f);
            s.powderStamp=s.barrelStamp;s.powderTint=BrewPalette.blendTint(s.barrelTint,0xF5F8FC,.45f);s.powderRecipeId=s.barrelRecipeId;s.powderQuality=s.barrelQuality;
            sendEvent(s.level,s.topo.powderPos(),BrewWire.EV_SPLASH,s.powderTint,.4f,0);broadcastStill(s,false);
        }
    }

    static boolean wantsAutoValve(Still s,long now,boolean open) {
        if(!s.commissioned||s.topo.valvePos()==null||s.valveOpen==open)return false;
        if(!open&&FactoryFittings.driven(s.level,FactoryFittings.support(s.topo.valvePos(),s.level.getBlockState(s.topo.valvePos())),s.topo.valvePos()))return false;
        if(open&&s.pressure>=.70f)return true; // emergency only; ignore the normal hold-off.
        if(now<s.autoValveNext)return false;
        return open ? s.pressure >= (s.active&&s.progress<1 ? .28f : .18f)
                    : s.autoValveOwned&&s.pressure<=.08f;
    }

    void golemSetValve(Still s, boolean open) {
        if (s.valveOpen == open) return;
        BlockPos vp = s.topo.valvePos() != null ? s.topo.valvePos() : s.anchor();
        if (s.topo.hasPhysicalValve()) {
            BlockState st = s.level.getBlockState(vp);
            if (!BrewGraph.isPhysicalValve(st)||!st.hasProperty(BlockStateProperties.POWERED))return;
            if(!open&&FactoryFittings.driven(s.level,FactoryFittings.support(vp,st),vp))return;
            if (st.getValue(BlockStateProperties.POWERED)!=open) {
                if(st.getBlock() instanceof net.minecraft.world.level.block.LeverBlock lever)lever.pull(st,s.level,vp,null);
                else s.level.setBlock(vp,st.setValue(BlockStateProperties.POWERED,open),3);
            }
        }
        s.valveOpen = open;
        pendingLever.remove(new Site(s.level,vp));
        s.autoValveOwned=open;
        s.autoValveNext=s.level.getGameTime()+(open?80:60);
        onValveToggle(s.level, null, s, vp);
    }

    static boolean pressInput(ItemStack stack){if(!isBrewPowder(stack))return false;
        var t=stack.get(DataComponents.CUSTOM_DATA).copyTag();return t.getBooleanOr("cm_brew_intermediate",false)||!t.contains("cm_brew_route_version")&&BrewGraph.finalForm(t.getStringOr("cm_brew_id",""))==BrewGraph.OUT_PRESS;
    }
    static boolean canBottleVat(Still s) {
        return s.active && s.progress>=1f && (s.legacyPaidRoute?s.topo.barrelPos()==null&&s.topo.powderPos()==null:BrewGraph.finalForm(s.recipeId)==BrewGraph.OUT_BARREL) && s.rackHerbs==0;
    }

    static boolean canScrapeVat(Still s) {
        return s != null && s.active && s.progress >= 1f && water(s) > 0
            && s.topo.powderPos() == null && s.rackHerbs == 0
            && BrewGraph.finalForm(s.recipeId) != BrewGraph.OUT_BARREL;
    }

    ItemStack collectVatPowder(Still s, BlockPos at) {
        if (!canScrapeVat(s)) return ItemStack.EMPTY;
        int ready = completedUnits(s);
        ItemStack out = buildProductStack(s.recipeId, BrewGraph.OUT_POWDER, (byte) 0, s.quality, s.batchTimestamp);
        if (out.isEmpty()) return ItemStack.EMPTY;
        s.pendingUnits = ready - 1;
        s.level.playSound(null, at, SoundEvents.BRUSH_GRAVEL_COMPLETED, SoundSource.BLOCKS, 0.95f, 1.22f);
        sendEvent(s.level, at, BrewWire.EV_SCRAPE, s.mixTint, 1f, 0);
        if (s.pendingUnits == 0) finishBatchReset(s.level, s); else broadcastStill(s, false);
        return out;
    }

    /** One server-thread settlement shared by right click and the worker's completed pouring motion.
     * Revalidate at contact: another player may have claimed the final unit while the worker walked. */
    ItemStack collectVatBottle(Still s, BlockPos at) {
        if (!canBottleVat(s)) return ItemStack.EMPTY;
        int ready = completedUnits(s);
        ItemStack out = buildProductStack(s.recipeId, BrewGraph.OUT_BARREL, (byte)0, s.quality, s.batchTimestamp);
        if (out.isEmpty()) return ItemStack.EMPTY;
        s.pendingUnits = ready - 1;
        s.level.playSound(null, at, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, .95f, 1.05f);
        sendEvent(s.level, at, BrewWire.EV_BOTTLE, s.mixTint, 1, 0);
        if (s.pendingUnits == 0) finishBatchReset(s.level, s); else broadcastStill(s, false);
        return out;
    }

    ItemStack golemCollectBarrel(Still s, ItemStack bottle) {
        if (!bottle.is(Items.GLASS_BOTTLE) || s.barrelFill < 0.24f || s.topo.barrelPos() == null) return bottle;
        ItemStack out = buildProductStack(s.barrelRecipeId, BrewGraph.OUT_BARREL, s.barrelAgingTier, s.barrelQuality, s.barrelStamp);
        s.barrelFill = Math.max(0f, s.barrelFill - 0.25f);
        if (s.barrelFill < 0.05f) { s.barrelAgingTicks = 0; s.barrelAgingTier = 0; }
        s.level.playSound(null, s.topo.barrelPos(), SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.9f, 1.0f);
        sendEvent(s.level, s.topo.barrelPos(), BrewWire.EV_BOTTLE, s.barrelTint, 1.0f, 0);
        broadcastStill(s, false);
        return out;
    }

    ItemStack golemCollectPowder(Still s) {
        if (s.powderFill < 0.45f || s.topo.powderPos() == null) return ItemStack.EMPTY;
        ItemStack out = buildProductStack(s.powderRecipeId, BrewGraph.OUT_POWDER, (byte) 0, s.powderQuality, s.powderStamp);
        s.powderFill = Math.max(0f, s.powderFill - 0.50f);
        s.level.playSound(null, s.topo.powderPos(), SoundEvents.BRUSH_GRAVEL_COMPLETED, SoundSource.BLOCKS, 0.9f, 1.25f);
        sendEvent(s.level, s.topo.powderPos(), BrewWire.EV_SCRAPE, s.powderTint, 1.0f, 0);
        broadcastStill(s, false);
        return out;
    }

    ItemStack golemCollectRack(Still s, ItemStack paper) {
        if (!paper.is(Items.PAPER) || s.rackReady <= 0 || s.rackInfuse < 0.65f || s.topo.rackPos() == null) return paper;
        s.rackHerbs--;
        s.rackReady--;
        if (s.rackReady == 0) s.rackInfuse = 0f;
        ItemStack out = buildProductStack(s.rackRecipe, BrewGraph.OUT_RACK, (byte) 0, s.rackQuality, s.rackStamp);
        s.level.playSound(null, s.topo.rackPos(), SoundEvents.BRUSH_SAND_COMPLETED, SoundSource.BLOCKS, 0.85f, 1.3f);
        sendEvent(s.level, s.topo.rackPos(), BrewWire.EV_ROLL, s.mixTint, 1.0f, 0);
        broadcastStill(s, false);
        return out;
    }

    void golemLoadPress(Still s, ItemStack powder) {
        if (s.pressLoaded || s.topo.pressPos() == null || !pressInput(powder)) return;
        s.pressLoaded = true;
        s.pressHits = 0;
        var material = powder.get(DataComponents.CUSTOM_DATA);
        var trace = material == null ? new CompoundTag() : material.copyTag();
        s.pressRecipeId = trace.getStringOr("cm_brew_id", BrewPalette.ZHUZEVO_ID);
        s.pressStamp = trace.getLongOr("cm_brew_timestamp", stamp());
        s.pressQuality = trace.getIntOr("cm_brew_quality", 50) / 100f;
        s.pressTint = s.mixTint;
        s.level.playSound(null, s.topo.pressPos(), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.7f, 1.35f);
        sendEvent(s.level, s.topo.pressPos(), BrewWire.EV_PRESS, s.pressTint, 0.35f, 0);
        broadcastStill(s, false);
    }

    ItemStack golemStrikePress(Still s, long nowTick) {
        if (!s.pressLoaded || s.topo.pressPos() == null) return ItemStack.EMPTY;
        if (nowTick - s.lastPress < 9) return ItemStack.EMPTY;
        if(s.pressHits>=2&&FactoryHoppers.presentOutput(s,4)&&!FactoryHoppers.room(s,4,buildProductStack(s.pressRecipeId,BrewGraph.OUT_PRESS,(byte)0,s.pressQuality,s.pressStamp)))return ItemStack.EMPTY;
        s.lastPress = nowTick;
        s.pressHits++;
        s.level.playSound(null, s.topo.pressPos(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.85f, 0.9f + s.pressHits * 0.16f);
        sendEvent(s.level, s.topo.pressPos(), BrewWire.EV_PRESS, s.pressTint, 0.5f + s.pressHits * 0.25f, 0);
        if (s.pressHits >= 3) {
            s.pressLoaded = false;
            s.pressHits = 0;
            ItemStack pills = buildProductStack(s.pressRecipeId, BrewGraph.OUT_PRESS, (byte) 0, s.pressQuality, s.pressStamp);
            s.level.playSound(null, s.topo.pressPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.85f, 1.4f);
            broadcastStill(s, false);
            return FactoryHoppers.emit(s,4,pills)?ItemStack.EMPTY:pills;
        }
        broadcastStill(s, false);
        return ItemStack.EMPTY;
    }
}
