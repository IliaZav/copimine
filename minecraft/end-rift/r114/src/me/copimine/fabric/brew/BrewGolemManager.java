package me.copimine.fabric.brew;

import java.util.*;
import me.copimine.fabric.narcotics.BrewCatalogLookup;
import me.copimine.fabric.narcotics.BrewRecipeBridge;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * Autonomous Copper Golem Factory Operator (MC 26.4 native CopperGolem):
 * - Bind via Shift+ПКМ with Iron/Copper Ingot near a brewing factory (unbind with Shift+ПКМ Shears).
 * - Walks with authentic CopperGolemState animations (GETTING_ITEM / DROPPING_ITEM + chest lid opening)
 *   to load fuel (lava/magma cream for magma, coal/wood for campfire/fire), pour ingredients from chests,
 *   stir at golden rhythm windows, vent high pressure, press tablets, bottle distillates, scrape crystals,
 *   and deposit finished elixirs + empty buckets neatly back into nearby chests.
 * - Heavy exhaust steam corrodes the golem over time:
 *     * Unwaxed golems oxidize rapidly (UNAFFECTED -> EXPOSED -> WEATHERED -> OXIDIZED -> seized/stopped!).
 *     * Waxed golems (honeycomb) resist heavy steam ~3.3x longer, but extreme exhaust still eventually
 *       wears away the wax and begins oxidizing the copper until scraped with an Axe and re-waxed!
 */
public final class BrewGolemManager {
    // A one-item loan stays tied to the input chest across retries and cold restarts.
    private static final String TAG_INPUT_CARGO = "cm_brew_input_cargo";
    private static final String TAG_BIND_PREFIX = "cm_brew_golem:";
    private static final String TAG_WAX_PREFIX = "cm_golem_wax:";
    private static final String TAG_RUST_PREFIX = "cm_golem_rust:";

    public static final int MAX_WAX_DURABILITY = 1200;
    public static final int RUST_STEP_THRESHOLD = 260;

    enum TaskKind {
        NONE,
        VALVE_OPEN,
        VALVE_CLOSE,
        STIR,
        REFUEL,
        REFILL_WATER,
        LOAD_INGREDIENT,
        PRESS_STRIKE,
        PRESS_LOAD,
        COLLECT_BARREL,
        COLLECT_VAT,
        COLLECT_POWDER,
        COLLECT_RACK,
        DEPOSIT_CARRY
    }

    enum Phase { IDLE, MOVE_CHEST, LOOT_CHEST, MOVE_WORK, DO_WORK, MOVE_DEPOSIT, DEPOSIT_CHEST }

    public static final class WorkerState {
        public final UUID golemId;
        public BlockPos anchor;
        public TaskKind task = TaskKind.NONE;
        public Phase phase = Phase.IDLE;
        public BlockPos chestPos;
        public BlockPos workPos;
        public String wantedIngredient;
        public ItemStack carry = ItemStack.EMPTY;
        public int timer = 0, workTotal = 1;
        public int moveTicks = 0;
        private BlockPos approach;
        public int workRetries = 0;
        public BrewContracts.Card assignment;
        public String suspended = "";long leaseTick;
        public int waxDurability = MAX_WAX_DURABILITY;
        public int rustAccum = 0;
        public boolean wasWaxed = false;
        public boolean lowWaxWarned = false;
        public boolean seizedNotified = false;
        public long lastWarnTick = -400;

        WorkerState(UUID id, BlockPos anchor) {
            this.golemId = id;
            this.anchor = anchor.immutable();
        }
    }

    private final BrewLabModule lab;
    private final Map<UUID, WorkerState> workers = new LinkedHashMap<>();

    public BrewGolemManager(BrewLabModule lab) {
        this.lab = lab;
    }

    public void register() {
        BrewContracts.registerBlocks();
        BrewSoot.register();
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if(hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
            if(world.isClientSide())return InteractionResult.PASS;
            if (!(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel sl)) return InteractionResult.PASS;
            if (!(entity instanceof CopperGolem golem)) return InteractionResult.PASS;
            ItemStack stack = sp.getItemInHand(hand);

            // Let vanilla Honeycomb waxing and Axe scraping pass through naturally!
            if(sp.isSpectator()||!me.copimine.fabric.auth.AuthModule.isAuthenticated(sp))return InteractionResult.PASS;
            if(BrewSoot.axe(stack)&&BrewContracts.managed(golem)&&BrewSoot.dirt(golem)>0)return BrewSoot.scrape(sp,golem,hand);
            if (!sp.isShiftKeyDown()) return InteractionResult.PASS;

            if (stack.is(Items.SHEARS)) {
                if(!BrewContracts.managed(golem))return InteractionResult.PASS;
                if(!BrewContracts.owns(sp,golem)){BrewContracts.msg(sp,"Отвязать может назначивший игрок или администратор.");return InteractionResult.SUCCESS;}
                var held=golem.getMainHandItem();
                if(!held.isEmpty()){
                    var rest=held.copy();sp.getInventory().add(rest);
                    golem.setItemInHand(InteractionHand.MAIN_HAND,rest.copy());
                    var ws=workers.get(golem.getUUID());if(ws!=null)ws.carry=rest.copy();
                    if(!rest.isEmpty()){BrewContracts.msg(sp,"Нет места для груза. Освободи слот и повтори.");return InteractionResult.SUCCESS;}
                }
                if (unbind(golem)) {
                    sl.playSound(null, golem.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 0.8f, 1.15f);
                    sp.sendSystemMessage(Component.literal("Медный голем отвязан от завода."), true);
                    return InteractionResult.SUCCESS;
                }
                return InteractionResult.PASS;
            }

            if(stack.is(Items.IRON_INGOT)){
                BrewContracts.select(sp,golem,this);return InteractionResult.SUCCESS;
            }
            if (stack.isEmpty()) {
                WorkerState ws = workers.get(golem.getUUID());
                if (ws == null) {
                    BlockPos tagged = readBoundAnchor(golem);
                    if (tagged != null) ws = restoreWorker(golem, tagged);
                }
                if (ws != null) {
                    sp.sendSystemMessage(Component.literal(describeGolem(golem, ws)), true);
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.PASS;
        });
    }

    public WorkerState bind(CopperGolem golem, BlockPos anchor) {
        clearPrefixTag(golem, TAG_BIND_PREFIX);
        golem.addTag(TAG_BIND_PREFIX + anchor.getX() + "," + anchor.getY() + "," + anchor.getZ());
        WorkerState ws = new WorkerState(golem.getUUID(), anchor);
        ws.assignment=BrewContracts.read(golem);
        ws.wasWaxed = golem.isWaxed();
        ws.waxDurability = readIntTag(golem, TAG_WAX_PREFIX, MAX_WAX_DURABILITY);
        ws.rustAccum = readIntTag(golem, TAG_RUST_PREFIX, 0);
        writeIntTag(golem, TAG_WAX_PREFIX, ws.waxDurability);
        writeIntTag(golem, TAG_RUST_PREFIX, ws.rustAccum);
        ws.carry=golem.getMainHandItem().copy();
        workers.put(golem.getUUID(), ws);
        return ws;
    }

    public boolean unbind(CopperGolem golem) {
        boolean had=BrewContracts.managed(golem);workers.remove(golem.getUUID());BrewContracts.clear(golem);
        clearPrefixTag(golem, TAG_BIND_PREFIX);golem.removeTag(TAG_INPUT_CARGO);
        golem.getNavigation().stop();
        golem.clearOpenedChestPos();
        golem.setState(CopperGolemState.IDLE);
        return had;
    }

    void detach(BrewLabModule.Still s){
        BrewContracts.invalidate(s.level,s.anchor());
        for(var worker:List.copyOf(workers.values()))if(worker.anchor.equals(s.anchor())&&s.level.getEntity(worker.golemId) instanceof CopperGolem g)
            suspend(g,worker,"Назначенный котёл разобран.");
    }
    private void suspend(CopperGolem g,WorkerState ws,String reason){
        if(!ws.suspended.equals(reason)||ws.task!=TaskKind.NONE){if(ws.workPos!=null)BrewWork.send((ServerLevel)g.level(),g,ws.workPos,BrewWork.CANCEL,1,0);resetTask(g,ws);}
        ws.suspended=reason;g.getNavigation().stop();g.clearOpenedChestPos();g.setState(CopperGolemState.IDLE);
    }
    public boolean busy(CopperGolem golem){return BrewContracts.managed(golem)||BrewContracts.selecting(golem);}
    public void clear() {
        workers.clear();
    }

    public WorkerState workerState(UUID golemId) {
        return workers.get(golemId);
    }

    public void tick(MinecraftServer srv, long now) {
        // Periodically rediscover persisted tagged golems near active stills (survives server restarts!)
        if (now % 40 == 0) {
            for (BrewLabModule.Still s : lab.activeStillsSnapshot()) {
                if (!BrewLabModule.loaded(s)) continue;
                AABB box = new AABB(s.anchor()).inflate(14.0, 6.0, 14.0);
                for (CopperGolem g : s.level.getEntitiesOfClass(CopperGolem.class, box, Entity::isAlive)) {
                    if (!workers.containsKey(g.getUUID())) {
                        BlockPos tagged = readBoundAnchor(g);
                        if (tagged != null) restoreWorker(g, tagged);
                    }
                }
            }
        }
        if (workers.isEmpty()) return;

        for (var it = workers.entrySet().iterator(); it.hasNext(); ) {
            WorkerState ws = it.next().getValue();
            CopperGolem golem = findGolem(srv, ws.golemId);
            if (golem == null || !golem.isAlive() || !(golem.level() instanceof ServerLevel sl)) {
                if (golem != null && !golem.isAlive()) it.remove();
                continue;
            }
            if (readBoundAnchor(golem) == null) {
                it.remove();
                continue;
            }

            // Detect fresh waxing by player -> restore wax shield cleanly!
            boolean waxedNow = golem.isWaxed();
            if (waxedNow && !ws.wasWaxed) {
                ws.waxDurability = MAX_WAX_DURABILITY;
                ws.lowWaxWarned = false;
                writeIntTag(golem, TAG_WAX_PREFIX, ws.waxDurability);
                notifyNearby(sl, golem.blockPosition(), "Медный голем начищен воском (защита от пара 100%).");
            }
            ws.wasWaxed = waxedNow;

            BrewLabModule.Still still = lab.stillAt(ws.anchor);
            String invalid=BrewContracts.check(ws.assignment,sl,still);if(invalid.isEmpty()&&still.boundsProblem!=null)invalid=still.boundsProblem;
            if(!invalid.isEmpty()){suspend(golem,ws,invalid);continue;}
            if(BrewSoot.cleaning(golem)){suspend(golem,ws,"Очистка топором");continue;}
            ws.suspended="";
            // If fully OXIDIZED -> stalled/broken until scraped with an Axe!
            if (golem.getWeatherState() == WeatheringCopper.WeatherState.OXIDIZED || BrewSoot.fouled(golem)) {
                golem.getNavigation().stop();
                golem.clearOpenedChestPos();
                golem.setState(CopperGolemState.IDLE);
                ws.task = TaskKind.NONE;
                ws.phase = Phase.IDLE;
                if (!ws.seizedNotified || now - ws.lastWarnTick >= 240) {
                    ws.seizedNotified = true;
                    ws.lastWarnTick = now;
                    sl.playSound(null, golem.blockPosition(), SoundEvents.AXE_SCRAPE.value(), SoundSource.NEUTRAL, 0.6f, 0.55f);
                    sl.sendParticles(ParticleTypes.SCRAPE, golem.getX(), golem.getY() + 0.7, golem.getZ(), 5, 0.3, 0.35, 0.3, 0.02);
                    notifyNearby(sl, golem.blockPosition(), BrewSoot.fouled(golem)?"Голем закоптился. Удерживай топор на корпусе.":"Медь полностью окислилась. Окисление снимает топор, обычное удержание топора чистит только сажу.");
                }
                continue;
            }
            if (ws.seizedNotified) {
                ws.seizedNotified = false;
                // Cleaning soot never alters the independent copper wear accumulator.
                notifyNearby(sl, golem.blockPosition(), "Медный голем снова может работать.");
            }

            if (still == null || still.level!=sl || (!still.commissioned||still.boundsProblem!=null) || !BrewLabModule.loaded(still)) {
                golem.setState(CopperGolemState.IDLE);
                golem.clearOpenedChestPos();
                golem.getNavigation().stop();
                continue;
            }

            if(!ItemStack.matches(ws.carry,golem.getMainHandItem())){
                resetTask(golem,ws);
                ws.carry=golem.getMainHandItem().copy();
            }
            if(golem.distanceToSqr(still.anchor().getX()+.5,still.anchor().getY()+.5,still.anchor().getZ()+.5)>16*16){
                golem.getNavigation().stop();resetTask(golem,ws);continue;
            }
            // Apply heavy-exhaust steam corrosion once per second!
            if (now % 20 == 0) {
                applySteamCorrosion(sl, golem, ws, still, now);
                if (golem.getWeatherState() == WeatheringCopper.WeatherState.OXIDIZED) continue;
            }

            // Suppress vanilla random CopperGolem chest sorting while bound to factory


            stepWorker(sl, golem, ws, still, now);
        }
    }

    /** Public helper also callable from tests to simulate heavy exhaust corrosion deterministically. */
    public void applySteamCorrosion(ServerLevel sl, CopperGolem golem, WorkerState ws, BrewLabModule.Still still, long now) {
        BrewRoomManager.Room room = lab.roomManager().roomForAnchor(still.anchor());
        float roomDensity = room == null ? 0f : room.density;
        float steam = still.steamRate();
        // Only VERY heavy exhaust / dense unvented steam corrodes the golem!
        double air = Math.max(BrewAir.concentration(sl,golem.blockPosition()),BrewAir.concentration(sl,golem.blockPosition().above()));
        // At the workstation, its hands and upper body are in the exhaust even when its feet occupy a clear neighbouring cell.
        if(ws.phase==Phase.DO_WORK && ws.workPos!=null && golem.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(ws.workPos))<9)
            air=Math.max(air,.88*BrewAir.concentration(sl,ws.workPos));
        float airborneStress=air>.18 ? (float)(.65+5.0*BrewAir.smooth((air-.18)/.82)) : 0f;
        if (steam < 0.70f && roomDensity < 0.45f) { if(airborneStress>0) BrewSoot.exhaust(golem,airborneStress); return; }

        float stress = Math.max(0f, (steam - 0.55f) * 9.0f) + Math.max(0f, (roomDensity - 0.38f) * 24.0f);
        stress = Math.clamp(stress, 0f, 30f);
        if(airborneStress>0 || stress>=1f)BrewSoot.exhaust(golem,Math.max(airborneStress,stress));
        if (stress < 1.0f) return;

        if (golem.isWaxed()) {
            // Waxed golems last ~3.3x longer, but extreme heavy exhaust still burns off the wax!
            int wear = Math.max(1, Math.round(stress * 0.30f));
            ws.waxDurability = Math.max(0, ws.waxDurability - wear);
            writeIntTag(golem, TAG_WAX_PREFIX, ws.waxDurability);
            if (now % 60 == 0 && ws.waxDurability < MAX_WAX_DURABILITY / 2) {
                sl.sendParticles(ParticleTypes.WAX_OFF, golem.getX(), golem.getY() + 0.7, golem.getZ(), 3, 0.25, 0.25, 0.25, 0.02);
            }
            if (!ws.lowWaxWarned && ws.waxDurability > 0 && ws.waxDurability <= MAX_WAX_DURABILITY / 4) {
                ws.lowWaxWarned = true;
                sl.sendParticles(ParticleTypes.WAX_OFF, golem.getX(), golem.getY() + 0.75, golem.getZ(), 8, 0.3, 0.3, 0.3, 0.03);
                notifyNearby(sl, golem.blockPosition(), "Воск на медном големе почти стёрся (25%) — обнови сотами!");
            }
            if (ws.waxDurability <= 0) {
                golem.setWaxed(false);
                ws.wasWaxed = false;
                ws.lowWaxWarned = false;
                sl.playSound(null, golem.blockPosition(), SoundEvents.HONEYCOMB_WAX_ON, SoundSource.NEUTRAL, 0.8f, 0.58f);
                sl.sendParticles(ParticleTypes.WAX_OFF, golem.getX(), golem.getY() + 0.75, golem.getZ(), 12, 0.35, 0.35, 0.35, 0.04);
                notifyNearby(sl, golem.blockPosition(), "От густого выхлопа воск на медном големе сошёл — он начинает ржаветь!");
            }
        } else {
            int rustGain = Math.max(1, Math.round(stress));
            ws.rustAccum += rustGain;
            if (ws.rustAccum >= RUST_STEP_THRESHOLD) {
                ws.rustAccum -= RUST_STEP_THRESHOLD;
                WeatheringCopper.WeatherState cur = golem.getWeatherState();
                WeatheringCopper.WeatherState next = cur.next();
                if (next != cur) {
                    golem.setWeatherState(next);
                    sl.playSound(null, golem.blockPosition(), SoundEvents.AXE_SCRAPE.value(), SoundSource.NEUTRAL, 0.8f, 0.72f);
                    sl.sendParticles(ParticleTypes.SCRAPE, golem.getX(), golem.getY() + 0.7, golem.getZ(), 10, 0.32, 0.35, 0.32, 0.03);
                    if (next == WeatheringCopper.WeatherState.OXIDIZED) {
                        ws.seizedNotified = false;
                    }
                }
            }
            writeIntTag(golem, TAG_RUST_PREFIX, ws.rustAccum);
        }
    }

    private void stepWorker(ServerLevel sl, CopperGolem golem, WorkerState ws, BrewLabModule.Still still, long now) {
        ws.leaseTick=now;
        if (ws.phase == Phase.IDLE) {
            if (ws.timer > 0) { ws.timer--; return; }
            if (!ws.carry.isEmpty()) {
                BlockPos chest = depositChest(sl,ws,golem);
                if (chest != null) {
                    ws.task = TaskKind.DEPOSIT_CARRY;
                    ws.chestPos = chest;
                    ws.phase = Phase.MOVE_DEPOSIT;
                    ws.moveTicks = 0;
                    return;
                }
            }
            if(!ws.carry.isEmpty()){ws.timer=16;return;}
            pickNextTask(sl, golem, ws, still);
            if (ws.phase == Phase.IDLE) ws.timer = still.active?4:20;
            return;
        }

        switch (ws.phase) {
            case MOVE_CHEST -> {
                if (ws.chestPos == null) { resetTask(golem, ws); return; }
                if (moveToward(golem, ws.chestPos, ws, 2.35)) {
                    golem.getNavigation().stop();
                    golem.getLookControl().setLookAt(ws.chestPos.getX() + 0.5, ws.chestPos.getY() + 0.5, ws.chestPos.getZ() + 0.5);
                    golem.setOpenedChestPos(ws.chestPos);
                    golem.setState(CopperGolemState.GETTING_ITEM);
                    sl.playSound(null, ws.chestPos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.45f, 1.15f);
                    ws.phase = Phase.LOOT_CHEST;
                    ws.timer = 14;
                }
            }
            case LOOT_CHEST -> {
                if (ws.chestPos != null) {
                    golem.getLookControl().setLookAt(ws.chestPos.getX() + 0.5, ws.chestPos.getY() + 0.5, ws.chestPos.getZ() + 0.5);
                }
                if (--ws.timer > 0) return;
                if(!canUseFace(golem,ws.chestPos,2.50)){resetTask(golem,ws);return;}
                ItemStack pulled = extractForTask(sl, ws, still);
                golem.clearOpenedChestPos();
                if (pulled.isEmpty()) {
                    golem.setState(CopperGolemState.GETTING_NO_ITEM);
                    resetTask(golem, ws);
                    ws.timer = 20;
                    return;
                }
                ws.carry = pulled;
                golem.addTag(TAG_INPUT_CARGO);
                golem.setItemInHand(InteractionHand.MAIN_HAND, ws.carry.copy());
                golem.setState(CopperGolemState.IDLE);
                ws.phase = Phase.MOVE_WORK;
                ws.moveTicks = 0;
            }
            case MOVE_WORK -> {
                if (ws.workPos == null) { resetTask(golem, ws); return; }
                if ((ws.task==TaskKind.VALVE_OPEN||ws.task==TaskKind.VALVE_CLOSE)&&!BrewLabModule.wantsAutoValve(still,now,ws.task==TaskKind.VALVE_OPEN)){resetTask(golem,ws);return;}
                if (moveToward(golem, ws.workPos, ws, 2.55)) {
                    braceFeet(golem);
                    golem.getLookControl().setLookAt(ws.workPos.getX() + 0.5, ws.workPos.getY() + 0.65, ws.workPos.getZ() + 0.5);
                    golem.setState(CopperGolemState.IDLE);
                    golem.setState(CopperGolemState.DROPPING_ITEM);
                    ws.phase = Phase.DO_WORK;
                    ws.workTotal=ws.timer=Math.max(1,(int)Math.ceil(duration(ws.task)/Math.min(BrewAir.workRate(sl,golem.blockPosition()),BrewAir.workRate(sl,ws.workPos))));
                    int tint=ws.task==TaskKind.REFILL_WATER?0x58a8df:ws.task==TaskKind.REFUEL?0xff9a34:still.mixTint;
                    BrewWork.send(sl,golem,ws.workPos,action(ws),ws.timer,tint);
                }
            }
            case DO_WORK -> {
                if(!still.ownsWork(ws.workPos)){BrewWork.send(sl,golem,ws.workPos,BrewWork.CANCEL,1,0);resetTask(golem,ws);return;}
                if(!canUseFace(golem,ws.workPos,2.20)){
                    BrewWork.send(sl,golem,ws.workPos,BrewWork.CANCEL,1,0);
                    if(++ws.workRetries>3){resetTask(golem,ws);ws.timer=25;return;}
                    golem.setState(CopperGolemState.IDLE);ws.phase=Phase.MOVE_WORK;ws.moveTicks=0;return;
                }
                braceFeet(golem);
                lookAtWork(golem,ws);
                emitMidWorkCue(sl, golem, ws);
                if (--ws.timer > 0) return;
                if(!lab.currentRoute(still,now)||!canUseFace(golem,ws.workPos,2.75)||!still.ownsWork(ws.workPos)){resetTask(golem,ws);return;}
                ItemStack before = ws.carry;
                ItemStack returned = executeWork(sl, golem, ws, still, now);
                if (returned.isEmpty() || returned != before) golem.removeTag(TAG_INPUT_CARGO);
                golem.setState(CopperGolemState.IDLE);
                if (!returned.isEmpty()) {
                    ws.carry = returned;
                    golem.setItemInHand(InteractionHand.MAIN_HAND, ws.carry.copy());
                    if (ws.task == TaskKind.COLLECT_POWDER && routePowderToPress(ws, still)) return;
                    BlockPos chest = depositChest(sl,ws,golem);
                    if (chest != null) {
                        ws.chestPos = chest;
                        ws.phase = Phase.MOVE_DEPOSIT;
                        ws.moveTicks = 0;
                        return;
                    }
                }
                if (ws.task == TaskKind.STIR) {
                    golem.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                }
                resetTask(golem, ws);
                ws.timer = 8;
            }
            case MOVE_DEPOSIT -> {
                if (ws.chestPos == null) { resetTask(golem, ws); return; }
                if (moveToward(golem, ws.chestPos, ws, 2.35)) {
                    golem.getNavigation().stop();
                    golem.getLookControl().setLookAt(ws.chestPos.getX() + 0.5, ws.chestPos.getY() + 0.5, ws.chestPos.getZ() + 0.5);
                    golem.setOpenedChestPos(ws.chestPos);
                    golem.setState(CopperGolemState.DROPPING_ITEM);
                    ws.phase = Phase.DEPOSIT_CHEST;
                    ws.timer = 12;
                }
            }
            case DEPOSIT_CHEST -> {
                if (--ws.timer > 0) return;
                boolean returnToInput = golem.entityTags().contains(TAG_INPUT_CARGO);
                Container c = ws.chestPos == null ? null : BrewContracts.store(ws.assignment,sl,ws.chestPos,!returnToInput);
                if (c != null && canUseFace(golem,ws.chestPos,2.50) && !ws.carry.isEmpty()) {
                    ItemStack rem = HopperBlockEntity.addItem(null, c, ws.carry.copy(), null);
                    ws.carry = rem;
                    if (rem.isEmpty()) golem.removeTag(TAG_INPUT_CARGO);
                    golem.setItemInHand(InteractionHand.MAIN_HAND, rem.copy());
                    sl.playSound(null, ws.chestPos, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.45f, 1.15f);
                }
                golem.clearOpenedChestPos();
                golem.setState(CopperGolemState.IDLE);
                resetTask(golem, ws);
                ws.timer = 8;
            }
            case IDLE -> {}
        }
    }

    /** Carry the actual signed powder from the tray to this plant's press; never read the output
     * chest as an input. An occupied press falls back to the assigned output without losing cargo. */
    private boolean routePowderToPress(WorkerState ws, BrewLabModule.Still still) {
        if(!BrewLabModule.pressInput(ws.carry)||ws.workPos==null)return false;
        BlockPos tray=still.branch.extraForWork(still,ws.workPos);if(tray==null&&still.topo.powderPos()!=null&&ws.workPos.equals(still.atMachine(still.topo.powderPos())))tray=still.topo.powderPos();
        if(tray==null)return false;int from=StillCircuit.node(still.topo,tray);
        BlockPos press=still.branch.nodes(still,BrewGraph.OUT_PRESS,from).stream()
           .filter(e->still.branch.qty(still,e.getValue())==0&&free(ws,still.atMachine(e.getValue()),still.level.getGameTime()))
           .sorted(java.util.Comparator.<java.util.Map.Entry<Integer,BlockPos>>comparingInt(e->still.circuit.distance(from,e.getKey())).thenComparingInt(java.util.Map.Entry::getKey))
           .map(java.util.Map.Entry::getValue).findFirst().orElse(null);if(press==null)return false;
        ws.task = TaskKind.PRESS_LOAD;
        ws.workPos = still.atMachine(press);
        ws.phase = Phase.MOVE_WORK;
        ws.moveTicks = ws.workRetries = 0;
        return true;
    }

    /** Main-thread leases are for actual occupied hands/workpoints. They expire on unload without consuming or spawning cargo. */
    private boolean free(WorkerState me,BlockPos pos, long tick){if(pos==null)return false;
        for(var other:workers.values()){if(other==me||other.assignment==null||me.assignment==null||other.phase==Phase.IDLE||tick-other.leaseTick>80||!me.assignment.station().equals(other.assignment.station()))continue;
            if(pos.equals(other.workPos)&&other.phase!=Phase.MOVE_DEPOSIT&&other.phase!=Phase.DEPOSIT_CHEST)return false;
        }return true;}
    private boolean safeFoot(WorkerState me,BlockPos pos,long tick){for(var other:workers.values())if(other!=me&&other.phase!=Phase.IDLE&&other.assignment!=null&&me.assignment!=null&&me.assignment.station().equals(other.assignment.station())&&tick-other.leaseTick<=80&&pos.equals(other.approach))return false;return true;}
    private void pickNextTask(ServerLevel sl, CopperGolem golem, WorkerState ws, BrewLabModule.Still still) {
        // 1. Pressure safety valve management!
        if (free(ws,still.actionValve(),sl.getGameTime())&&BrewLabModule.wantsAutoValve(still,sl.getGameTime(),true)) {
            ws.task = TaskKind.VALVE_OPEN;
            ws.workPos = still.actionValve();
            ws.phase = Phase.MOVE_WORK;
            ws.moveTicks = 0;
            return;
        }
        if (free(ws,still.actionValve(),sl.getGameTime())&&BrewLabModule.wantsAutoValve(still,sl.getGameTime(),false)) {
            ws.task = TaskKind.VALVE_CLOSE;
            ws.workPos = still.actionValve();
            ws.phase = Phase.MOVE_WORK;
            ws.moveTicks = 0;
            return;
        }

        // 2. Golden beat stirring!
        if (free(ws,still.workMouth(),sl.getGameTime())&&still.active && !still.ruined && still.progress < 1f && BrewLabModule.water(still) > 0 && !still.topo.hasAutoMixer()) {
            int beat = lab.windowForStill(still);
            if (beat != 0 && (still.accents & beat) == 0 && still.fuelTicks > 0 && still.temperature >= 0.30f) {
                ws.task = TaskKind.STIR;
                ws.workPos = still.workMouth();
                ws.phase = Phase.MOVE_WORK;
                ws.moveTicks = 0;
                return;
            }
        }

        // 3. Refuel heat source / firebox if heatCharge < 40% or fuelTicks < 360!
        if (free(ws,still.workMouth(),sl.getGameTime())&&(still.active || still.heatCharge<.4f || !still.ingredientKeys.isEmpty() || findNextNeededIngredientKey(sl,still,ws)!=null) && (still.heatCharge < 0.40f || still.fuelTicks < 360)) {
            BlockPos chest = findChestWithFuel(sl,still,ws);
            if (chest != null) {
                ws.task = TaskKind.REFUEL;
                ws.chestPos = chest;
                // Fuel a buried hearth at its connected vat's visible loading mouth;
                // targeting the middle of solid masonry makes the worker climb then lose sight.
                BlockPos bed = still.topo.heatBeds().isEmpty() ? still.anchor() : still.topo.heatBeds().getFirst();
                ws.workPos = still.topo.vats().contains(bed.above()) ? still.workMouth() : bed;
                ws.phase = Phase.MOVE_CHEST;
                ws.moveTicks = 0;
                return;
            }
        }

        // Use the physical public-facing hatch of THIS branch. Jobs are leased by that exact hatch,
        // not by product type, so three registered workers may operate different simultaneous presses.
        for(var port:still.topo.branches()){BlockPos core=port.core(),work=still.atMachine(core);if(!free(ws,work,sl.getGameTime()))continue;
          int role=port.kind(),qty=still.branch.qty(still,core);TaskKind job=null;BlockPos store=null;
          if(role==4&&qty>0)job=TaskKind.PRESS_STRIKE;
          else if(role==1&&qty>0){store=findChestWithItem(sl,still,ws,x->x.is(Items.GLASS_BOTTLE));if(store!=null)job=TaskKind.COLLECT_BARREL;}
          else if(role==2&&qty>0){var b=still.branch.batch(still,core);if(b!=null&&(BrewGraph.finalForm(b.name())!=4||!still.branch.connectedPress(still,core)))job=TaskKind.COLLECT_POWDER;}
          else if(role==4&&qty==0){store=findChestWithItem(sl,still,ws,BrewLabModule::pressInput);if(store!=null)job=TaskKind.PRESS_LOAD;}
          if(job!=null){ws.task=job;ws.chestPos=store;ws.workPos=work;ws.phase=store==null?Phase.MOVE_WORK:Phase.MOVE_CHEST;ws.moveTicks=0;return;}
        }
        // 4. Strike loaded tablet press (3 hammer blows)!
        if (free(ws,still.atMachine(still.topo.pressPos()),sl.getGameTime())&&still.pressLoaded && still.topo.pressPos() != null) {
            ws.task = TaskKind.PRESS_STRIKE;
            ws.workPos = still.atMachine(still.topo.pressPos());
            ws.phase = Phase.MOVE_WORK;
            ws.moveTicks = 0;
            return;
        }

        // 5. Bottle finished distillate from barrel (if chest has glass bottles)!
        boolean fromVat = BrewLabModule.canBottleVat(still);
        if (free(ws,fromVat?still.workMouth():still.atMachine(still.topo.barrelPos()),sl.getGameTime())&&(fromVat || (still.barrelFill >= 0.24f && still.topo.barrelPos() != null))) {
            BlockPos chest = findChestWithItem(sl,still,ws, s -> s.is(Items.GLASS_BOTTLE));
            if (chest != null) {
                ws.task = fromVat ? TaskKind.COLLECT_VAT : TaskKind.COLLECT_BARREL;
                ws.chestPos = chest;
                ws.workPos = fromVat ? still.workMouth() : still.atMachine(still.topo.barrelPos());
                ws.phase = Phase.MOVE_CHEST;
                ws.moveTicks = 0;
                return;
            }
        }

        // 6. Scrape crystallized powder from tray!
        if (free(ws,still.atMachine(still.topo.powderPos()),sl.getGameTime())&&still.powderFill >= 0.45f && still.topo.powderPos() != null && (BrewGraph.finalForm(still.powderRecipeId)!=BrewGraph.OUT_PRESS||!still.branch.connectedPress(still,still.topo.powderPos()))) {
            ws.task = TaskKind.COLLECT_POWDER;
            ws.workPos = still.atMachine(still.topo.powderPos());
            ws.phase = Phase.MOVE_WORK;
            ws.moveTicks = 0;
            return;
        }

        // 7. Load brewed powder from chest onto Anvil Press (if press exists and is empty)!
        if (free(ws,still.atMachine(still.topo.pressPos()),sl.getGameTime())&&!still.pressLoaded && still.topo.pressPos() != null) {
            BlockPos chest = findChestWithItem(sl,still,ws, BrewLabModule::pressInput);
            if (chest != null) {
                ws.task = TaskKind.PRESS_LOAD;
                ws.chestPos = chest;
                ws.workPos = still.atMachine(still.topo.pressPos());
                ws.phase = Phase.MOVE_CHEST;
                ws.moveTicks = 0;
                return;
            }
        }

        // 8. Harvest cured herbs from drying rack (if chest has paper)!
        if (free(ws,still.atMachine(still.topo.rackPos()),sl.getGameTime())&&still.rackReady > 0 && still.rackInfuse >= 0.65f && still.topo.rackPos() != null) {
            BlockPos chest = findChestWithItem(sl,still,ws, s -> s.is(Items.PAPER));
            if (chest != null) {
                ws.task = TaskKind.COLLECT_RACK;
                ws.chestPos = chest;
                ws.workPos = still.atMachine(still.topo.rackPos());
                ws.phase = Phase.MOVE_CHEST;
                ws.moveTicks = 0;
                return;
            }
        }

        // 9. Refill water cauldron if low (< 2)!
        if (free(ws,still.workMouth(),sl.getGameTime())&&BrewLabModule.water(still) < 2) {
            BlockPos chest = findChestWithItem(sl,still,ws, s -> s.is(Items.WATER_BUCKET));
            if (chest != null) {
                ws.task = TaskKind.REFILL_WATER;
                ws.chestPos = chest;
                ws.workPos = still.workMouth();
                ws.phase = Phase.MOVE_CHEST;
                ws.moveTicks = 0;
                return;
            }
        }

        // 10. Load ingredients for next recipe from nearby chests!
        if (free(ws,still.workMouth(),sl.getGameTime())&&(!still.active || still.progress<.24f) && still.fuelTicks>0 && BrewLabModule.water(still) > 0 && still.heatCharge > 0.15f && still.ingredientKeys.size() < 6) {
            String nextKey = findNextNeededIngredientKey(sl,still,ws);
            if (nextKey != null) {
                BlockPos chest = findChestWithItem(sl,still,ws, s -> nextKey.equals(BrewRecipeBridge.ingredientKey(s)));
                if (chest != null) {
                    ws.task = TaskKind.LOAD_INGREDIENT;
                    ws.wantedIngredient = nextKey;
                    ws.chestPos = chest;
                    ws.workPos = still.workMouth();
                    ws.phase = Phase.MOVE_CHEST;
                    ws.moveTicks = 0;
                }
            }
        }
    }

    private ItemStack extractForTask(ServerLevel sl, WorkerState ws, BrewLabModule.Still still) {
        Container c = ws.chestPos == null ? null : BrewContracts.store(ws.assignment,sl,ws.chestPos,false);
        if (c == null) return ItemStack.EMPTY;
        return switch (ws.task) {
            case REFUEL -> takeFirstMatching(c, st -> BrewPalette.heatChargeGain(still.heatKind, st) > 0f && !BrewLabModule.recipeInput(st));
            case COLLECT_BARREL, COLLECT_VAT -> takeFirstMatching(c, st -> st.is(Items.GLASS_BOTTLE));
            case COLLECT_RACK -> takeFirstMatching(c, st -> st.is(Items.PAPER));
            case PRESS_LOAD -> takeFirstMatching(c, BrewLabModule::pressInput);
            case REFILL_WATER -> takeFirstMatching(c, st -> st.is(Items.WATER_BUCKET));
            case LOAD_INGREDIENT -> takeFirstMatching(c, st -> ws.wantedIngredient != null && ws.wantedIngredient.equals(BrewRecipeBridge.ingredientKey(st)));
            default -> ItemStack.EMPTY;
        };
    }

    private ItemStack executeWork(ServerLevel sl, CopperGolem golem, WorkerState ws, BrewLabModule.Still still, long now) {
        ItemStack carried = ws.carry;
        ws.carry = ItemStack.EMPTY;
        golem.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos ext=still.branch.extraForWork(still,ws.workPos);
        if(ext!=null)return still.branch.worker(lab,still,ext,ws.task,carried,now);
        return switch (ws.task) {
            case VALVE_OPEN -> { if(BrewLabModule.wantsAutoValve(still,now,true))lab.golemSetValve(still, true); yield ItemStack.EMPTY; }
            case VALVE_CLOSE -> { if(BrewLabModule.wantsAutoValve(still,now,false))lab.golemSetValve(still, false); yield ItemStack.EMPTY; }
            case STIR -> { lab.golemStir(still, now); yield ItemStack.EMPTY; }
            case REFUEL -> lab.golemStoke(still, ws.workPos, carried);
            case REFILL_WATER -> lab.golemFillWater(still, carried);
            case LOAD_INGREDIENT -> lab.golemAddIngredient(still, carried);
            case COLLECT_BARREL -> lab.golemCollectBarrel(still, carried);
            case COLLECT_VAT -> {
                if (!carried.is(Items.GLASS_BOTTLE) || carried.getCount() != 1) yield carried;
                ItemStack out = lab.collectVatBottle(still, still.anchor());
                yield out.isEmpty() ? carried : out;
            }
            case COLLECT_POWDER -> lab.golemCollectPowder(still);
            case COLLECT_RACK -> lab.golemCollectRack(still, carried);
            case PRESS_LOAD -> {
                if(still.pressLoaded||still.topo.pressPos()==null)yield carried;
                lab.golemLoadPress(still, carried); yield still.pressLoaded?ItemStack.EMPTY:carried;
            }
            case PRESS_STRIKE -> lab.golemStrikePress(still, now);
            default -> carried;
        };
    }

    private String findNextNeededIngredientKey(ServerLevel sl,BrewLabModule.Still still,WorkerState ws) {
        List<List<String>> recipes = BrewCatalogLookup.enabledRecipes(still.topo.soulMode());
        if (recipes.isEmpty()) return null;
        // Count available ingredient keys across all nearby supply chests
        Map<String, Integer> available = new HashMap<>();
        for (BlockPos cp : inputChests(sl,ws)) {
            Container c = BrewContracts.store(ws.assignment,sl,cp,false);
            if (c == null) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                if (st.isEmpty()) continue;
                String k = BrewRecipeBridge.ingredientKey(st);
                if (!k.isEmpty()) available.merge(k, st.getCount(), Integer::sum);
            }
        }
        Set<String> alreadyIn = new HashSet<>(still.ingredientKeys);
        for (List<String> recipe : recipes) {
            if (!recipe.containsAll(alreadyIn)) continue;
            boolean hasAllMissing = true;
            String firstMissing = null;
            for (String reqKey : recipe) {
                if (alreadyIn.contains(reqKey)) continue;
                if (available.getOrDefault(reqKey, 0) <= 0) {
                    hasAllMissing = false;
                    break;
                }
                if (firstMissing == null) firstMissing = reqKey;
            }
            if (hasAllMissing && firstMissing != null) return firstMissing;
        }
        return null;
    }

    /** Both the navigation and the actual hand action use the same physical line-of-sight test. */
    static boolean canUseFace(CopperGolem golem, BlockPos target, double reach) {
        if(target==null||!golem.level().hasChunkAt(target)||
            golem.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(target))>reach*reach)return false;
        var hit=golem.level().clip(new net.minecraft.world.level.ClipContext(golem.getEyePosition(),
            net.minecraft.world.phys.Vec3.atCenterOf(target),net.minecraft.world.level.ClipContext.Block.COLLIDER,
            net.minecraft.world.level.ClipContext.Fluid.NONE,golem));
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS||target.equals(hit.getBlockPos());
    }

    private static void emitMidWorkCue(ServerLevel sl, CopperGolem golem, WorkerState ws) {
        if (ws.workPos == null || ws.workTotal < 4) return;
        int elapsed = ws.workTotal - ws.timer;
        double x = ws.workPos.getX() + 0.5, y = ws.workPos.getY() + 0.75, z = ws.workPos.getZ() + 0.5;
        switch (ws.task) {
            case STIR -> {
                if (elapsed == ws.workTotal / 3 || elapsed == (ws.workTotal * 2) / 3) {
                    sl.playSound(null, ws.workPos, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.32f, 1.24f);
                    sl.sendParticles(ParticleTypes.BUBBLE_POP, x, y + 0.2, z, 4, 0.22, 0.08, 0.22, 0.02);
                }
            }
            case VALVE_OPEN, VALVE_CLOSE -> {
                if (elapsed == ws.workTotal / 2) {
                    sl.playSound(null, ws.workPos,
                        ws.task == TaskKind.VALVE_OPEN ? SoundEvents.COPPER_BULB_TURN_ON : SoundEvents.COPPER_BULB_TURN_OFF,
                        SoundSource.BLOCKS, 0.40f, ws.task == TaskKind.VALVE_OPEN ? 1.22f : 0.88f);
                    if (ws.task == TaskKind.VALVE_OPEN) {
                        sl.sendParticles(ParticleTypes.CLOUD, x, y + 0.1, z, 3, 0.16, 0.12, 0.16, 0.03);
                    }
                }
            }
            case PRESS_STRIKE -> {
                if (elapsed == Math.max(1, (int) Math.round(ws.workTotal * 0.58))) {
                    sl.playSound(null, ws.workPos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.42f, 1.46f);
                    sl.sendParticles(ParticleTypes.CRIT, x, y + 0.22, z, 6, 0.24, 0.10, 0.24, 0.08);
                }
            }
            case COLLECT_POWDER -> {
                if (elapsed == ws.workTotal / 2) {
                    sl.playSound(null, ws.workPos, SoundEvents.BRUSH_GRAVEL, SoundSource.BLOCKS, 0.36f, 1.32f);
                    sl.sendParticles(ParticleTypes.WHITE_ASH, x, y + 0.15, z, 5, 0.25, 0.08, 0.25, 0.02);
                }
            }
            case REFILL_WATER, REFUEL, COLLECT_BARREL, COLLECT_VAT -> {
                if (elapsed == ws.workTotal / 2) {
                    sl.playSound(null, ws.workPos,
                        ws.task == TaskKind.REFUEL ? SoundEvents.LAVA_POP : SoundEvents.POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON,
                        SoundSource.BLOCKS, 0.38f, 1.12f);
                }
            }
            default -> {}
        }
    }

    /** Vanilla arm poses with a short, mechanically distinct follow-through, in world space. */
    static int duration(TaskKind k){return switch(k){case STIR->34;case VALVE_OPEN,VALVE_CLOSE->38;case REFILL_WATER,REFUEL,COLLECT_BARREL,COLLECT_VAT->26;case PRESS_STRIKE->18;default->18;};}
    static int action(WorkerState w){return switch(w.task){case STIR->BrewWork.STIR;case VALVE_OPEN->BrewWork.VALVE_OPEN;case VALVE_CLOSE->BrewWork.VALVE_CLOSE;case PRESS_STRIKE->BrewWork.PRESS;case REFUEL,REFILL_WATER->BrewWork.POUR;case COLLECT_BARREL,COLLECT_VAT->BrewWork.BOTTLE;case COLLECT_POWDER,COLLECT_RACK->BrewWork.SCRAPE;case LOAD_INGREDIENT->w.carry.is(Items.POTION)?BrewWork.POUR:BrewWork.LOAD;default->BrewWork.LOAD;};}
    private static void lookAtWork(CopperGolem golem, WorkerState ws) {
        var p=ws.workPos;if(p==null)return;
        double dx=0,dy=.63,dz=0,a=1.0-(double)Math.clamp(ws.timer,0,Math.max(1,ws.workTotal))/Math.max(1,ws.workTotal);
        switch(ws.task){
            case STIR -> {dx=.22*Math.cos(a*2*Math.PI);dz=.22*Math.sin(a*2*Math.PI);dy+=.07*Math.sin(a*2*Math.PI);}
            case PRESS_STRIKE -> dy+=.43*Math.max(0,1-Math.abs(a-.34)*2.8)-.24*Math.max(0,1-Math.abs(a-.72)*4);
            case REFILL_WATER, REFUEL, LOAD_INGREDIENT, PRESS_LOAD -> dy+=.15*Math.sin(Math.PI*a);
            default -> {}
        }
        float yaw=(float)(Math.toDegrees(Math.atan2(p.getZ()+.5-golem.getZ(),p.getX()+.5-golem.getX()))-90.0);
        golem.yBodyRot+=Math.clamp(net.minecraft.util.Mth.wrapDegrees(yaw-golem.yBodyRot),-12f,12f);
        golem.getLookControl().setLookAt(p.getX()+.5+dx,p.getY()+dy,p.getZ()+.5+dz);
    }

    /** Cancel residual horizontal path velocity at a workstation; gravity still acts. */
    private static void braceFeet(CopperGolem g) {
        g.getNavigation().stop();g.getMoveControl().setWantedPosition(g.getX(),g.getY(),g.getZ(),0);
        var v=g.getDeltaMovement();g.setDeltaMovement(0,v.y,0);
    }
    private boolean moveToward(CopperGolem golem, BlockPos target, WorkerState ws, double reach) {
        boolean turn=ws.phase==Phase.MOVE_WORK&&(ws.task==TaskKind.VALVE_OPEN||ws.task==TaskKind.VALVE_CLOSE);
        var mount=golem.level().getBlockState(target);
        var attachment=net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE;
        var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        var front=turn&&mount.hasProperty(attachment)&&mount.hasProperty(facing)&&mount.getValue(attachment)==net.minecraft.world.level.block.state.properties.AttachFace.WALL?mount.getValue(facing):null;
        // A lever's mounted wheel is on the outside of its actual face; a gesture from two
        // blocks away reads as waving. Walk right up to the grip before broadcasting the cue.
        double px=target.getX()+.5+(front==null?0:.86*front.getStepX()),pz=target.getZ()+.5+(front==null?0:.86*front.getStepZ());
        double dx=px-golem.getX(),dz=pz-golem.getZ();
        double service=turn?(front==null?1.27:.23):ws.phase==Phase.MOVE_WORK?1.72:1.84;
        double contactReach=Math.min(reach,turn?1.62:ws.phase==Phase.MOVE_WORK?2.08:2.40);
        if(golem.onGround()&&dx*dx+dz*dz<=service*service&&canUseFace(golem,target,contactReach))return true;
        ws.moveTicks++;
        // PathNavigation may stop up to one voxel short of an adjacent service tile. Walk the last
        // fraction at normal ground speed. Test the next swept box and its support; never teleport or cross a wall.
        double range=Math.hypot(dx,dz);
        if(range>service&&range<2.65&&golem.onGround()&&canUseFace(golem,target,2.80)){
            var sl=(ServerLevel)golem.level();double step=Math.min(.09,range-service+.025),sx=step*dx/range,sz=step*dz/range;
            var floor=BlockPos.containing(golem.getX()+sx,golem.getY()-.07,golem.getZ()+sz);
            if(!sl.getBlockState(floor).getCollisionShape(sl,floor).isEmpty()&&sl.noCollision(golem,golem.getBoundingBox().move(sx,0,sz))){
                golem.getMoveControl().setWantedPosition(golem.getX()+sx*4,golem.getY(),golem.getZ()+sz*4,.85);
                var speed=golem.getDeltaMovement();golem.setDeltaMovement(sx,speed.y,sz);
            }
        }
        if(ws.moveTicks==1||ws.moveTicks%15==0){
            // Aim at a real walkable service face, not the solid machine centre. No teleport.
            var w=(ServerLevel)golem.level();var valid=new java.util.ArrayList<BlockPos>();
            double eye=golem.getEyeY()-golem.getY();
            for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){if(x==0&&z==0||x*x+z*z>3)continue;
                if(front!=null&&(x!=front.getStepX()||z!=front.getStepZ()))continue;
                for(int dy=-1;dy<=1;dy++){var foot=target.offset(x,dy,z);
                    if(!w.hasChunkAt(foot)||!w.getBlockState(foot).getCollisionShape(w,foot).isEmpty())continue;
                    var support=w.getBlockState(foot.below()).getCollisionShape(w,foot.below());if(support.isEmpty())continue;
                    double surface=foot.getY()-1+support.max(net.minecraft.core.Direction.Axis.Y);
                    var center=new net.minecraft.world.phys.Vec3(foot.getX()+.5,surface,foot.getZ()+.5);
                    if(!w.noCollision(golem,golem.getBoundingBox().move(center.subtract(golem.position()))))continue;
                    double ax=center.x-px,az=center.z-pz;
                    if(ax*ax+az*az>service*service)continue;
                    var sight=center.add(0,eye,0);
                    if(sight.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(target))>contactReach*contactReach)continue;
                    var ray=w.clip(new net.minecraft.world.level.ClipContext(sight,net.minecraft.world.phys.Vec3.atCenterOf(target),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,golem));
                    if(ray.getType()==net.minecraft.world.phys.HitResult.Type.MISS||target.equals(ray.getBlockPos()))valid.add(foot);
                }}
            // Prefer a real aisle on the working level. A shortest path to the top of an
            // adjacent pipe or valve gave an apparently reachable path but not a reachable handle.
            int serviceY=turn&&front==null?target.getY()-1:target.getY();
            valid.sort(java.util.Comparator.comparingDouble(p -> 48*Math.abs(p.getY()-serviceY)
                    + golem.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(p))));
            ws.approach=null;
            for(var foot:valid){
                var path=golem.getNavigation().createPath(foot,0);
                if(path!=null&&path.canReach()&&safeFoot(ws,foot,w.getGameTime())){ws.approach=foot;golem.getNavigation().moveTo(path,1.05*BrewAir.workRate(w,golem.blockPosition()));break;}
            }
        }
        // Vanilla pathfinding accepts the edge of a cell. In that last cell, step to its
        // centre on the real floor rather than trying the same already-complete path forever.
        if(ws.approach!=null&&golem.blockPosition().equals(ws.approach)&&golem.onGround()){
            var center=net.minecraft.world.phys.Vec3.atBottomCenterOf(ws.approach);
            var delta=center.subtract(golem.position());var len=Math.hypot(delta.x,delta.z);
            if(len>.04){double f=Math.min(.072,len)/len,sx=f*delta.x,sz=f*delta.z;
                if(golem.level().noCollision(golem,golem.getBoundingBox().move(sx,0,sz))){
                    golem.getMoveControl().setWantedPosition(center.x,golem.getY(),center.z,.8);
                    var old=golem.getDeltaMovement();golem.setDeltaMovement(sx,old.y,sz);
                }
            }
        }
        golem.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
        // Gentle fallback if trapped by custom basement geometry while still inside factory area

        if (ws.moveTicks >= 110) {
            resetTask(golem, ws);
            return false;
        }
        return false;
    }

    private void resetTask(CopperGolem golem, WorkerState ws) {
        ws.task = TaskKind.NONE;
        ws.phase = Phase.IDLE;
        ws.chestPos = null;
        ws.workPos = null;
        ws.approach = null;
        ws.wantedIngredient = null;
        ws.workRetries=0;
        ws.moveTicks = 0;
        golem.clearOpenedChestPos();
        golem.setState(CopperGolemState.IDLE);
    }

    private static List<BlockPos> inputChests(ServerLevel world,WorkerState worker){
        if(worker.assignment==null)return List.of();var p=BlockPos.of(worker.assignment.input());return BrewContracts.store(worker.assignment,world,p,false)==null?List.of():List.of(p);
    }
    private static BlockPos depositChest(ServerLevel world, WorkerState worker, CopperGolem golem) {
        if (!golem.entityTags().contains(TAG_INPUT_CARGO)) return outputChest(world, worker);
        var inputs = inputChests(world,worker);
        return inputs.isEmpty() ? null : inputs.getFirst();
    }
    private static BlockPos outputChest(ServerLevel world,WorkerState worker){
        if(worker.assignment==null)return null;var p=BlockPos.of(worker.assignment.output());return BrewContracts.store(worker.assignment,world,p,true)==null?null:p;
    }
    private BlockPos findChestWithFuel(ServerLevel sl,BrewLabModule.Still still,WorkerState ws) {
        for (BlockPos cp : inputChests(sl,ws)) {
            Container c = BrewContracts.store(ws.assignment,sl,cp,false);
            if (c == null) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                if (st.isEmpty()) continue;
                if (BrewPalette.heatChargeGain(still.heatKind, st) > 0f&&!BrewLabModule.recipeInput(st))return cp;
            }
        }
        return null;
    }

    private BlockPos findChestWithItem(ServerLevel sl,BrewLabModule.Still still,WorkerState ws, java.util.function.Predicate<ItemStack> pred) {
        for (BlockPos cp : inputChests(sl,ws)) {
            Container c = BrewContracts.store(ws.assignment,sl,cp,false);
            if (c == null) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                if (!st.isEmpty() && pred.test(st)) return cp;
            }
        }
        return null;
    }

    private static ItemStack takeFirstMatching(Container c, java.util.function.Predicate<ItemStack> pred) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack st = c.getItem(i);
            if (!st.isEmpty() && pred.test(st)) {
                ItemStack one = st.split(1);
                c.setChanged();
                return one;
            }
        }
        return ItemStack.EMPTY;
    }

    private WorkerState restoreWorker(CopperGolem g, BlockPos anchor) {
        WorkerState ws = new WorkerState(g.getUUID(), anchor);
        ws.assignment=BrewContracts.read(g);
        ws.wasWaxed = g.isWaxed();
        ws.waxDurability = readIntTag(g, TAG_WAX_PREFIX, MAX_WAX_DURABILITY);
        ws.rustAccum = readIntTag(g, TAG_RUST_PREFIX, 0);
        ws.carry=g.getMainHandItem().copy();
        workers.put(g.getUUID(), ws);
        return ws;
    }

    private static CopperGolem findGolem(MinecraftServer srv, UUID id) {
        for (ServerLevel sl : srv.getAllLevels()) {
            Entity e = sl.getEntity(id);
            if (e instanceof CopperGolem g) return g;
        }
        return null;
    }

    private static BlockPos findNearbyCauldron(ServerLevel sl, BlockPos center, int r) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (sl.hasChunkAt(p) && BrewGraph.isCauldron(sl.getBlockState(p))) {
                        double d = p.distSqr(center);
                        if (d < bestD) { bestD = d; best = p.immutable(); }
                    }
                }
            }
        }
        return best;
    }

    static BlockPos readBoundAnchor(CopperGolem g) {
        for (String t : g.entityTags()) {
            if (t.startsWith(TAG_BIND_PREFIX)) {
                String[] parts = t.substring(TAG_BIND_PREFIX.length()).split(",");
                if (parts.length == 3) {
                    try {
                        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
                    } catch (NumberFormatException ignored) {}
                }
            }
        }
        return null;
    }

    private static int readIntTag(CopperGolem g, String prefix, int def) {
        for (String t : g.entityTags()) {
            if (t.startsWith(prefix)) {
                try { return Integer.parseInt(t.substring(prefix.length())); }
                catch (NumberFormatException ignored) {}
            }
        }
        return def;
    }

    private static void writeIntTag(CopperGolem g, String prefix, int val) {
        clearPrefixTag(g, prefix);
        g.addTag(prefix + val);
    }

    private static void clearPrefixTag(CopperGolem g, String prefix) {
        for (String t : List.copyOf(g.entityTags())) {
            if (t.startsWith(prefix)) g.removeTag(t);
        }
    }

    private static String describeGolem(CopperGolem g, WorkerState ws) {
        String ox = switch (g.getWeatherState()) {
            case UNAFFECTED -> "чистая медь";
            case EXPOSED -> "слегка потемнел";
            case WEATHERED -> "сильно окислился";
            case OXIDIZED -> "полностью окислился (для меди — топор)";
        };
        String wax = g.isWaxed() ? ("воск " + Math.round(ws.waxDurability * 100f / MAX_WAX_DURABILITY) + "%") : "без воска";
        if(!ws.suspended.isEmpty())return "Голем на паузе · "+ws.suspended;
        return "Медный голем · сажа "+BrewSoot.percent(g)+"% · " + ox + " · " + wax + " · задача: " + ws.task.name().toLowerCase(Locale.ROOT);
    }

    private static void notifyNearby(ServerLevel sl, BlockPos pos, String msg) {
        for (ServerPlayer sp : sl.players()) {
            if (sp.blockPosition().distSqr(pos) <= 20 * 20) {
                sp.sendSystemMessage(Component.literal("⚙ " + msg), true);
            }
        }
    }
}
