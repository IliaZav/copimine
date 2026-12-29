package me.copimine.client.brew;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import me.copimine.fabric.brew.BrewGraph;
import me.copimine.fabric.brew.BrewWire;
import me.copimine.fabric.brew.StillFlow;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * R89 Minecraft-Voxel Pixel-Art Industrial Brewing Renderer:
 * - 100% 1/16th-block Minecraft voxel geometry with 11 crisp 16x16 pixel-art textures (zero smooth cylinders/strips).
 * - Monolithic riveted cast-iron boiler tank stitching merged cauldrons + open firebox arch + geared voxel agitator.
 * - Voxel chamfered brass barometer with 16x16 pixel dial + voxel octagonal valve handwheel + snug copper conduits.
 * - Live dynamic color-shifting water (raw blue -> steeped -> vibrant recipe -> overheat ember) & color-shifting steam.
 * - Zero blockstate edits, zero vanilla texture overrides, shared client particle budget for 20+ hangar stills.
 */
public final class BrewLabClient implements ClientModInitializer {
    private static final int TEX_WHITE    = 0;
    private static final int TEX_IRON     = 1;
    private static final int TEX_COPPER   = 2;
    private static final int TEX_OXIDIZED = 3;
    private static final int TEX_BRASS    = 4;
    private static final int TEX_VALVE    = 5;
    private static final int TEX_WOOD     = 6;
    private static final int TEX_DIAL     = 7;
    private static final int TEX_LIQUID   = 8;
    private static final int TEX_CRYSTAL  = 9;
    private static final int TEX_HERB     = 10;
    private static final int TEX_SOOT     = 11;
    private static final int TEX_FILM = 12;
    private static final int TEX_FLUE = 13, TEX_RIVET = 14;private static final int TEX_COUNT = 15;

    private static final Identifier[] TEXTURES = new Identifier[] {
        Identifier.fromNamespaceAndPath("copimine", "textures/effect/white.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/boiler_iron.png"),
        Identifier.fromNamespaceAndPath("minecraft","textures/block/copper_block.png"),
        Identifier.fromNamespaceAndPath("minecraft","textures/block/weathered_copper.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/brass_plate.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/valve_iron.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/wood_paddle.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/barometer_dial.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/brew_liquid.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/crystal_facet.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/herb_bundle.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/soot_stain.png"),
        Identifier.fromNamespaceAndPath("copimine", "textures/brew/industrial_soot.png"),
        Identifier.fromNamespaceAndPath("minecraft","textures/block/deepslate_bricks.png"),Identifier.fromNamespaceAndPath("minecraft","textures/block/polished_deepslate.png"),
    };

    private static final int BUDGET_LOW = 60;
    private static final int BUDGET_HIGH = 180;
    private static final double PX = 1.0 / 16.0;
    private final Random rng = new Random();
    private long lastParticleTick = -1L;

    private record Face(
        Vec3 a, Vec3 b, Vec3 c, Vec3 d,
        int tint, boolean emissive, boolean soft,
        int texId, float u0, float v0, float u1, float v1
    ) {}

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(me.copimine.fabric.narcotics.ElixirQuality.Frame.ID,(p,ctx)->ctx.client().execute(()->me.copimine.client.TripVisuals.grade(p)));
        ClientPlayNetworking.registerGlobalReceiver(me.copimine.fabric.brew.BrewAirFrame.ID,(p,ctx)->ctx.client().execute(()->BrewAirView.accept(p)));
        ClientPlayNetworking.registerGlobalReceiver(me.copimine.fabric.brew.BrewWork.ID,(cue,ctx)->ctx.client().execute(()->WorkerMotion.accept(cue)));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.RoomFrame.ID, (p, ctx) -> ctx.client().execute(() -> BrewSteamState.acceptRoom(p)));
        ClientPlayNetworking.registerGlobalReceiver(me.copimine.fabric.brew.FactoryFittings.Frame.ID,(p,ctx)->ctx.client().execute(()->FactorySkin.fittings(ctx.client().level,p)));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.BranchFrame.ID,(p,ctx)->ctx.client().execute(()->BrewSteamState.acceptBranches(p)));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.BankFrame.ID,(p,ctx)->ctx.client().execute(()->BrewSteamState.acceptStill(p.frame())));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.StillFrame.ID, (p, ctx) -> ctx.client().execute(() -> BrewSteamState.acceptStill(p)));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.EventFrame.ID, (p, ctx) -> ctx.client().execute(() -> {
            BrewSteamState.acceptEvent(p);
            spawnBurstParticles(p);
        }));
        ClientPlayConnectionEvents.JOIN.register((h, s, m) -> { BrewSteamState.clear(); WorkerMotion.clear(); });
        ClientPlayConnectionEvents.DISCONNECT.register((h, m) -> { BrewSteamState.clear(); WorkerMotion.clear(); });
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            var q = ctx.levelState();
            draw(ctx.submitNodeCollector(), q.cameraRenderState.pos, q.gameTime + q.worldPartialTicks);
        });
    }

    /** Live water color progression: raw blue (0%) -> murky steep (42%) -> vibrant recipe (85%) -> luminous ready (100%) -> ruined sludge / overheat ember. */
    private static int liveBrewRgb(BrewSteamState.StillView sv) {
        var f = sv.frame;
        if (f.ruined()) {
            return lerpRgb(0x5E4C20, 0x8C6B28, 0.45f + 0.35f * Math.clamp(sv.smoothProgress, 0f, 1f));
        }
        int recipe = f.mixTint() & 0xFFFFFF;
        if (!f.active() && sv.smoothProgress < 0.02f) {
            return f.ingredients() > 0 ? lerpRgb(0x3A73D9, recipe, 0.24f) : 0x3A73D9;
        }
        float u = Math.clamp(sv.smoothProgress, 0f, 1f);
        int mid = lerpRgb(0x4A6D54, recipe, 0.58f);
        int col = u < 0.42f
            ? lerpRgb(0x3A73D9, mid, u / 0.42f)
            : lerpRgb(mid, recipe, (u - 0.42f) / 0.58f);
        if (u > 0.84f) {
            col = lerpRgb(col, 0xFFF5D8, ((u - 0.84f) / 0.16f) * 0.34f);
        }
        if (sv.smoothPressure > 0.78f) {
            col = lerpRgb(col, 0xFF4E24, Math.clamp((sv.smoothPressure - 0.78f) / 0.22f, 0f, 0.65f));
        }
        return col;
    }

    /** Live steam color progression: cool white-blue vapor -> recipe-tinted alchemical mist -> murky ruined fume -> dark scorched overheat smoke. */
    private static int liveSteamRgb(BrewSteamState.StillView sv) {
        if (sv.frame.ruined()) {
            return 0x7A683E;
        }
        int recipe = sv.frame.mixTint() & 0xFFFFFF;
        float u = Math.clamp(sv.smoothProgress, 0f, 1f);
        int col = u < 0.28f ? 0xDCEBF5 : lerpRgb(0xDCEBF5, lerpRgb(recipe, 0xFFFFFF, 0.26f), Math.clamp((u - 0.28f) / 0.55f, 0f, 0.88f));
        if (sv.smoothPressure > 0.76f) {
            col = lerpRgb(col, 0x6E3A2C, Math.clamp((sv.smoothPressure - 0.76f) / 0.24f, 0f, 0.82f));
        }
        return col;
    }

    private void onClientTick(Minecraft m) {
        BrewAirView.tick(m);
        if (m == null || m.level == null) return;
        BrewSteamState.ensureWorld(m.level);
        long now = m.level.getGameTime();WorkerMotion.tick(now);
        for(var s:BrewSteamState.STILLS.values())if((s.frame.active()||s.frame.fuelRatio()>.001||s.smoothPressure>.16)&&now%7==0)for(var cap:s.flues){
            if(m.player==null||m.player.distanceToSqr(Vec3.atCenterOf(cap))>42*42)continue;
            double drift=Math.sin((now+cap.getX()*3L+cap.getZ()*7L)*.13)*.045;
            m.level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,cap.getX()+.5+drift,cap.getY()+.97,cap.getZ()+.5-drift*.6,drift*.12,.058,0);
            if(s.frame.active()&&s.smoothTemp>.35f){
                int stRgb=liveSteamRgb(s);
                m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT,stRgb|0xFF000000),
                    cap.getX()+.5-drift*.6,cap.getY()+1.05,cap.getZ()+.5+drift*.6,0,.048,0);
                if(s.smoothPressure>.62f)m.level.addParticle(ParticleTypes.FLAME,cap.getX()+.5,cap.getY()+.88,cap.getZ()+.5,drift*.18,.04,0);
            }}

        BrewSteamState.ROOMS.entrySet().removeIf(e -> now - e.getValue().receivedTick > 180);
        for (BrewSteamState.RoomView rv : BrewSteamState.ROOMS.values()) {
            rv.smoothDensity += (rv.frame.density() - rv.smoothDensity) * 0.10f;
        }
        BrewSteamState.STILLS.entrySet().removeIf(e -> {if(now-e.getValue().receivedTick <= 160)return false;FactorySkin.remove(Minecraft.getInstance().level,e.getKey());return true;});
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            sv.smoothProgress = sv.smoothProgress > sv.frame.progress() ? sv.frame.progress()
                : sv.smoothProgress + (sv.frame.progress() - sv.smoothProgress) * 0.28f;
            sv.smoothPressure += (sv.frame.pressure() - sv.smoothPressure) * 0.16f;
            sv.smoothTemp += (sv.frame.temp() - sv.smoothTemp) * 0.12f;
            for (var r : sv.frame.receivers()){sv.fills[r.kind()] += (r.fill()-sv.fills[r.kind()])*.14f;float old=sv.outputLevels.getOrDefault(r.pos(),r.fill());sv.outputLevels.put(r.pos(),old+(r.fill()-old)*.14f);}
            drive(sv);
            sv.stirPulse = Math.max(0f, sv.stirPulse - 0.025f);
            sv.pressByCore.replaceAll((key,value)->Math.max(0f,value-1f/9));
            sv.pressByCore.values().removeIf(value->value<=0);
            sv.pressSlam = Math.max(0f, sv.pressSlam - 1f / 9);
            sv.blastPulse = Math.max(0f, sv.blastPulse - 0.04f);
            sv.dropPulse = Math.max(0f, sv.dropPulse - 0.05f);
            sv.commissionPulse = Math.max(0f, sv.commissionPulse - 0.028f);
            sv.drainPulse = Math.max(0f, sv.drainPulse - 0.045f);
            sv.autoStirPulse = Math.max(0f, sv.autoStirPulse - 0.028f);
        }
        BrewSteamState.BURSTS.removeIf(b -> now - b.bornTick() > 40);

        if (now == lastParticleTick) return;
        lastParticleTick = now;

        int budget = m.options.particles().get().toString().equals("ALL") ? BUDGET_HIGH : BUDGET_LOW;
        int spent = 0;

        // Shared particle budget across ALL rooms (20+ hangar boilers stay silky smooth!).
        for (BrewSteamState.RoomView rv : BrewSteamState.ROOMS.values()) {
            var rf = rv.frame;
            if (rf.density() < 0.05f && rf.exhausts().isEmpty()) continue;
            int roomTint = lerpRgb(0xDCEBF5, rf.mixTint() & 0xFFFFFF, Math.clamp(0.32f + rv.smoothDensity * 0.55f, 0f, 0.88f));
            for (int i = 0; i < rf.exhausts().size() && spent < budget; i++) {
                BlockPos ex = rf.exhausts().get(i);
                byte kind = i < rf.exhaustTypes().size() ? rf.exhaustTypes().get(i) : 0;
                double cx = ex.getX() + 0.5, cy = ex.getY() + 0.5, cz = ex.getZ() + 0.5;
                if (kind == BrewGraph.EXHAUST_OUTDOOR && now % 3 == 0) {
                    m.level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, cx, cy + 0.12, cz,
                        Math.sin(now * 0.07 + i) * 0.012, 0.065 + rf.density() * 0.03, Math.cos(now * 0.06 + i) * 0.012);
                    m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, roomTint | 0xFF000000),
                        cx + (rng.nextDouble() - 0.5) * 0.25, cy + 0.35, cz + (rng.nextDouble() - 0.5) * 0.25, 0, 0.05, 0);
                    spent += 2;
                } else if (kind == BrewGraph.EXHAUST_WATER && now % 2 == 0) {
                    m.level.addParticle(ParticleTypes.BUBBLE_POP, cx + (rng.nextDouble() - 0.5) * 0.5,
                        cy + 0.2, cz + (rng.nextDouble() - 0.5) * 0.5, 0, 0.06, 0);
                    m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xFF9EEFFF),
                        cx, cy + 0.08, cz, 0.02, 0.035, 0);
                    spent += 2;
                }
            }
            int puffs = Math.min(4, Math.max(0, Math.round(rv.smoothDensity * 3.5f)));
            if (now % 3 == 0 && puffs > 0) {
                for (int k = 0; k < puffs && spent < budget; k++) {
                    double x = rf.minX() + rng.nextDouble() * Math.max(1, rf.maxX() - rf.minX() + 1);
                    double z = rf.minZ() + rng.nextDouble() * Math.max(1, rf.maxZ() - rf.minZ() + 1);
                    double y = rf.ceilingY() - 0.25 - rng.nextDouble() * (0.4 + rv.smoothDensity * 2.2);
                    if (rv.smoothDensity > 0.62f && k == 0) {
                        m.level.addParticle(ParticleTypes.NOXIOUS_GAS_CLOUD, x, y, z, 0.008, -0.006, 0.006);
                    } else if (k % 2 == 0) {
                        m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, roomTint | 0xFF000000),
                            x, y, z, (rng.nextDouble() - 0.5) * 0.01, -0.004, (rng.nextDouble() - 0.5) * 0.01);
                    } else {
                        m.level.addParticle(ParticleTypes.WHITE_SMOKE, x, y, z,
                            (rng.nextDouble() - 0.5) * 0.01, -0.005, (rng.nextDouble() - 0.5) * 0.01);
                    }
                    spent++;
                }
            }
        }

        // Still bubbles, dynamic colored mist, live hearth embers, overheat warnings & aging sparkles!
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            if (spent >= budget) break;
            var f = sv.frame;
            if (!f.active() && sv.smoothTemp < 0.20f && f.agingTier() == 0) continue;

            int brewRgb = liveBrewRgb(sv);
            int steamRgb = liveSteamRgb(sv);

            // Live vat boiling + color-shifting mist + rising hearth embers beneath heated cauldrons!
            if (f.waterLevel() > 0 && now % 3 == 0 && spent < budget) {
                BlockPos v = f.vats().get((int) (now % Math.max(1, f.vats().size())));
                int local = BrewGraph.waterLevel(m.level.getBlockState(v));
                if (local > 0 && (f.ingredients()>0||sv.smoothTemp>.12||f.active())) {
                    double topY = v.getY() + liquidHeight(local);
                    double ox = (rng.nextDouble() - 0.5) * 0.55;
                    double oz = (rng.nextDouble() - 0.5) * 0.55;
                    m.level.addParticle(f.soulMode() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.BUBBLE_POP,
                        v.getX() + 0.5 + ox, topY + 0.04, v.getZ() + 0.5 + oz, 0, 0.042, 0);
                    spent++;
                    if (sv.smoothTemp > 0.35f && spent < budget) {
                        // Color-shifting alchemical mist rising right off the cauldron!
                        m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, steamRgb | 0xFF000000),
                            v.getX() + 0.5 + ox * 0.7, topY + 0.16, v.getZ() + 0.5 + oz * 0.7,
                            0, 0.032 + sv.smoothTemp * 0.025, 0);
                        spent++;
                    }
                    // Live thermal ember sparks on vanilla hearth block underneath (dims into ash as magma cools!)
                    if (sv.smoothTemp > 0.40f && now % 6 == 0 && spent < budget) {
                        if (f.heatCharge() < 0.35f) {
                            m.level.addParticle(ParticleTypes.SMOKE,
                                v.getX() + 0.5 + (rng.nextDouble() - 0.5) * 0.65, v.getY() - 0.35,
                                v.getZ() + 0.5 + (rng.nextDouble() - 0.5) * 0.65,
                                0, 0.022, 0);
                        } else {
                            m.level.addParticle(f.soulMode() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                                v.getX() + 0.5 + (rng.nextDouble() - 0.5) * 0.65, v.getY() - 0.45,
                                v.getZ() + 0.5 + (rng.nextDouble() - 0.5) * 0.65,
                                0, 0.025 + sv.smoothTemp * 0.02, 0);
                        }
                        spent++;
                    }
                }
            }
            // High-pressure (>75%) scorched warning smoke & fiery sparks around valve!
            if (sv.smoothPressure >= 0.75f && f.valvePos() != null && now % 2 == 0 && spent < budget) {
                BlockPos vp = f.valvePos();
                m.level.addParticle(ParticleTypes.FLAME, vp.getX() + 0.5, vp.getY() + 0.72, vp.getZ() + 0.5,
                    (rng.nextDouble() - 0.5) * 0.08, 0.07, (rng.nextDouble() - 0.5) * 0.08);
                if (sv.smoothPressure >= 0.84f) {
                    m.level.addParticle(ParticleTypes.LARGE_SMOKE, vp.getX() + 0.5, vp.getY() + 0.88, vp.getZ() + 0.5, 0, 0.08, 0);
                }
                spent += 2;
            }
            if (f.agingTier() > 0 && f.outputPos() != null && f.outputKind() == BrewGraph.OUT_BARREL && now % 14 == 0 && spent < budget) {
                BlockPos op = f.outputPos();
                m.level.addParticle(ParticleTypes.ENCHANT, op.getX() + 0.5, op.getY() + 1.15, op.getZ() + 0.5,
                    (rng.nextDouble() - 0.5) * 0.25, 0.08, (rng.nextDouble() - 0.5) * 0.25);
                spent++;
            }
        }
    }

    private void spawnBurstParticles(BrewWire.EventFrame e) {
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null) return;
        double x = e.pos().getX() + 0.5, y = e.pos().getY() + 0.5, z = e.pos().getZ() + 0.5;
        switch (e.kind()) {
            case BrewWire.EV_VALVE_BLAST -> {
                for (int i = 0; i < 16; i++) {
                    double a = i * (Math.PI * 2 / 16);
                    m.level.addParticle(ParticleTypes.CLOUD, x, y + 0.35, z,
                        Math.cos(a) * 0.11 * e.power(), 0.08 + rng.nextDouble() * 0.06, Math.sin(a) * 0.11 * e.power());
                }
            }
            case BrewWire.EV_DROP_IN, BrewWire.EV_SPLASH -> {
                for (int i = 0; i < 10; i++) {
                    m.level.addParticle(ParticleTypes.SPLASH, x + (rng.nextDouble() - 0.5) * 0.4,
                        y + 0.55, z + (rng.nextDouble() - 0.5) * 0.4,
                        (rng.nextDouble() - 0.5) * 0.08, 0.12, (rng.nextDouble() - 0.5) * 0.08);
                }
            }
            case BrewWire.EV_STIR -> {
                for (int i = 0; i < 10; i++) {
                    double a = i * (Math.PI * 2 / 10);
                    m.level.addParticle(ParticleTypes.BUBBLE_POP, x + Math.cos(a) * 0.30, y + 0.45, z + Math.sin(a) * 0.30, 0, 0.045, 0);
                }
            }
            case BrewWire.EV_AUTO_STIR -> {
                for (int i = 0; i < 12; i++) {
                    double a = i * (Math.PI * 2 / 12);
                    m.level.addParticle(ParticleTypes.BUBBLE_POP, x + Math.cos(a) * 0.34, y + 0.48, z + Math.sin(a) * 0.34, 0, 0.055, 0);
                    if (i % 2 == 0) {
                        m.level.addParticle(ParticleTypes.WAX_ON, x + Math.cos(a) * 0.42, y + 1.45, z + Math.sin(a) * 0.42, 0, 0.04, 0);
                    }
                }
            }
            case BrewWire.EV_DRAIN -> {
                int cnt = e.power() > 1.2f ? 18 : 10;
                for (int i = 0; i < cnt; i++) {
                    double a = i * (Math.PI * 2 / cnt);
                    m.level.addParticle(ParticleTypes.FALLING_WATER, x + Math.cos(a) * 0.36, y + 0.45, z + Math.sin(a) * 0.36,
                        Math.cos(a) * 0.05, 0.08, Math.sin(a) * 0.05);
                    if (i % 2 == 0) {
                        m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, e.tint() | 0xFF000000),
                            x + Math.cos(a) * 0.25, y + 0.55, z + Math.sin(a) * 0.25, 0, 0.05, 0);
                    }
                }
            }
            case BrewWire.EV_COMMISSION -> {
                for (int i = 0; i < 16; i++) {
                    double a = i * (Math.PI * 2 / 16);
                    m.level.addParticle(ParticleTypes.WAX_ON, x + Math.cos(a) * 0.65, y + 0.55 + (i % 3) * 0.35, z + Math.sin(a) * 0.65,
                        Math.cos(a) * 0.04, 0.05, Math.sin(a) * 0.04);
                    if (i % 2 == 0) {
                        m.level.addParticle(ParticleTypes.ELECTRIC_SPARK, x + Math.cos(a) * 0.55, y + 0.85, z + Math.sin(a) * 0.55,
                            0, 0.06, 0);
                    }
                }
            }
            case BrewWire.EV_RUINED -> {
                for (int i = 0; i < 14; i++) {
                    double a = i * (Math.PI * 2 / 14);
                    m.level.addParticle(ParticleTypes.ITEM_SLIME, x + Math.cos(a) * 0.28, y + 0.55, z + Math.sin(a) * 0.28,
                        Math.cos(a) * 0.04, 0.09, Math.sin(a) * 0.04);
                    if (i % 2 == 0) {
                        m.level.addParticle(ParticleTypes.SMOKE, x + Math.cos(a) * 0.32, y + 0.65, z + Math.sin(a) * 0.32, 0, 0.05, 0);
                    }
                }
            }
            case BrewWire.EV_PRESS -> {
                for (int i = 0; i < 12; i++) {
                    double a = i * (Math.PI * 2 / 12);
                    m.level.addParticle(ParticleTypes.CRIT, x, y + 0.55, z,
                        Math.cos(a) * 0.12 * e.power(), 0.08, Math.sin(a) * 0.12 * e.power());
                }
            }
            case BrewWire.EV_SCRAPE, BrewWire.EV_ROLL -> {
                for (int i = 0; i < 10; i++) {
                    m.level.addParticle(ParticleTypes.WHITE_ASH, x + (rng.nextDouble() - 0.5) * 0.5,
                        y + 0.5, z + (rng.nextDouble() - 0.5) * 0.5, 0, 0.05, 0);
                }
            }
            case BrewWire.EV_BOTTLE -> {
                for (int i = 0; i < 10; i++) {
                    m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, e.tint() | 0xFF000000),
                        x + (rng.nextDouble() - 0.5) * 0.4, y + 0.65, z + (rng.nextDouble() - 0.5) * 0.4, 0, 0.07, 0);
                }
            }
            case BrewWire.EV_FUEL -> {
                for (int i = 0; i < 12; i++) {
                    m.level.addParticle(ParticleTypes.FLAME, x + (rng.nextDouble() - 0.5) * 0.5,
                        y + 0.1, z + (rng.nextDouble() - 0.5) * 0.5,
                        (rng.nextDouble() - 0.5) * 0.05, 0.09, (rng.nextDouble() - 0.5) * 0.05);
                }
            }
            case BrewWire.EV_PLUME_FAR -> {
                for (int i = 0; i < 3; i++) {
                    m.level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x, y + 0.3 + i * 0.4, z, 0, 0.09, 0);
                }
            }
            case BrewWire.EV_DETONATE, BrewWire.EV_RUPTURE -> {
                for (int i = 0; i < 22; i++) {
                    double a = i * (Math.PI * 2 / 22);
                    m.level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x, y + 0.5, z,
                        Math.cos(a) * 0.16 * e.power(), 0.14 + rng.nextDouble() * 0.1, Math.sin(a) * 0.16 * e.power());
                }
            }
        }
    }

    private static double liquidHeight(int waterLevel) {
        return switch (waterLevel) {
            case 1 -> 0.5625;
            case 2 -> 0.75;
            case 3 -> 0.9375;
            default -> 0.30;
        };
    }

    private static int rgba(int rgb, double alpha) {
        int a = Math.clamp((int) Math.round(alpha * 255.0), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    /** Authentic Minecraft directional face shading (matches vanilla block shading). */
    private static int shadeDir(int argb, Vec3 n, boolean em) {
        if (em) return argb;
        double shade;
        if (n.y > 0.6) shade = 1.00;
        else if (n.y < -0.6) shade = 0.52;
        else if (Math.abs(n.z) >= Math.abs(n.x)) shade = n.z > 0 ? 0.90 : 0.80;
        else shade = n.x > 0 ? 0.72 : 0.82;
        int a = argb & 0xFF000000;
        int r = Math.clamp((int) Math.round(((argb >> 16) & 255) * shade), 0, 255);
        int g = Math.clamp((int) Math.round(((argb >> 8) & 255) * shade), 0, 255);
        int b = Math.clamp((int) Math.round((argb & 255) * shade), 0, 255);
        return a | (r << 16) | (g << 8) | b;
    }

    private static void quadTex(List<Face> out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int col, boolean em, int texId, float u0, float v0, float u1, float v1) {
        Vec3 n = b.subtract(a).cross(c.subtract(a));
        if (n.lengthSqr() > 1e-8) n = n.normalize();
        else n = new Vec3(0, 1, 0);
        out.add(new Face(a, b, c, d, shadeDir(col, n, em), em, false, texId, u0, v0, u1, v1));
    }

    /** Axis-aligned Minecraft voxel box centered at c with half-extents (hx, hy, hz) and 1/16 pixel UV mapping! */
    private static void voxBox(List<Face> out, Vec3 c, double w, double h, double d, int texId, int col, boolean em) {
        double hx = w * 0.5, hy = h * 0.5, hz = d * 0.5;
        Vec3 v000 = c.add(-hx, -hy, -hz), v100 = c.add(hx, -hy, -hz);
        Vec3 v010 = c.add(-hx,  hy, -hz), v110 = c.add(hx,  hy, -hz);
        Vec3 v001 = c.add(-hx, -hy,  hz), v101 = c.add(hx, -hy,  hz);
        Vec3 v011 = c.add(-hx,  hy,  hz), v111 = c.add(hx,  hy,  hz);
        float uw = (float) Math.clamp(w, 0.125, 1.0), uh = (float) Math.clamp(h, 0.125, 1.0), ud = (float) Math.clamp(d, 0.125, 1.0);
        // +Y top, -Y bottom, +Z south, -Z north, +X east, -X west
        quadTex(out, v011, v111, v110, v010, col, em, texId, 0, 0, uw, ud);
        quadTex(out, v000, v100, v101, v001, col, em, texId, 0, 0, uw, ud);
        quadTex(out, v001, v101, v111, v011, col, em, texId, 0, 0, uw, uh);
        quadTex(out, v100, v000, v010, v110, col, em, texId, 0, 0, uw, uh);
        quadTex(out, v101, v100, v110, v111, col, em, texId, 0, 0, ud, uh);
        quadTex(out, v000, v001, v011, v010, col, em, texId, 0, 0, ud, uh);
    }

    /** Oriented Minecraft voxel box along local orthonormal basis (rx, ry, rz) with full sizes (w, h, d). */
    private static void voxBoxBasis(List<Face> out, Vec3 c, Vec3 rx, Vec3 ry, Vec3 rz, double w, double h, double d, int texId, int col, boolean em) {
        Vec3 hx = rx.scale(w * 0.5), hy = ry.scale(h * 0.5), hz = rz.scale(d * 0.5);
        Vec3 v000 = c.subtract(hx).subtract(hy).subtract(hz);
        Vec3 v100 = c.add(hx).subtract(hy).subtract(hz);
        Vec3 v010 = c.subtract(hx).add(hy).subtract(hz);
        Vec3 v110 = c.add(hx).add(hy).subtract(hz);
        Vec3 v001 = c.subtract(hx).subtract(hy).add(hz);
        Vec3 v101 = c.add(hx).subtract(hy).add(hz);
        Vec3 v011 = c.subtract(hx).add(hy).add(hz);
        Vec3 v111 = c.add(hx).add(hy).add(hz);
        float uw = (float) Math.clamp(w, 0.125, 1.0), uh = (float) Math.clamp(h, 0.125, 1.0), ud = (float) Math.clamp(d, 0.125, 1.0);
        quadTex(out, v011, v111, v110, v010, col, em, texId, 0, 0, uw, ud);
        quadTex(out, v000, v100, v101, v001, col, em, texId, 0, 0, uw, ud);
        quadTex(out, v001, v101, v111, v011, col, em, texId, 0, 0, uw, uh);
        quadTex(out, v100, v000, v010, v110, col, em, texId, 0, 0, uw, uh);
        quadTex(out, v101, v100, v110, v111, col, em, texId, 0, 0, ud, uh);
        quadTex(out, v000, v001, v011, v010, col, em, texId, 0, 0, ud, uh);
    }

    /** Voxel square-section beam connecting a -> b with cross-section thickness width. */
    private static void voxBeam(List<Face> out, Vec3 a, Vec3 b, double width, int texId, int col, boolean em) {
        Vec3 diff = b.subtract(a);
        double len = diff.length();
        if (len < 0.004) return;
        Vec3 ry = diff.scale(1.0 / len);
        Vec3 ref = Math.abs(ry.y) > 0.92 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 rx = ry.cross(ref).normalize();
        Vec3 rz = rx.cross(ry).normalize();
        voxBoxBasis(out, a.lerp(b, 0.5), rx, ry, rz, width, len, width, texId, col, em);
    }

    private static Vec3 plane(Vec3 c, Vec3 right, Vec3 up, double ang, double rad) {
        return c.add(right.scale(Math.cos(ang) * rad)).add(up.scale(Math.sin(ang) * rad));
    }

    // Radial soft steam puff with per-vertex edge fade.
    static void puff(List<Face> out, Vec3 eye, Vec3 center, double width, double height, int tint, double alpha) {
        Vec3 front = eye.subtract(center);
        if (front.lengthSqr() < 1e-6) front = new Vec3(0, 0, 1);
        else front = front.normalize();
        Vec3 right = front.cross(Math.abs(front.y) > 0.94 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(width);
        Vec3 up = right.normalize().cross(front).scale(height);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI * 0.25;
            out.add(new Face(
                center, plane(center, right, up, a, 1), plane(center, right, up, a + Math.PI * 0.25, 1), center,
                rgba(tint, alpha), false, true, TEX_WHITE, 0, 0, 1, 1
            ));
        }
    }

    /** Unified Minecraft pixel-art liquid surface with animated UV scroll and live color tint! */
    static void drawLiquidPool(List<Face> faces, Vec3 center, double w, double d, int brewRgb, double time, double boil) {
        float offU = (float) ((time * 0.008 * (0.6 + boil)) % 1.0);
        float offV = (float) ((time * 0.005 * (0.6 + boil)) % 1.0);
        double hx = w * 0.5, hz = d * 0.5;
        int col = rgba(brewRgb, 0.96);
        // Tile per-block so 16x16 texels stay crisp on 1..9 cauldron merged basins!
        int nx = Math.max(1, (int) Math.round(w));
        int nz = Math.max(1, (int) Math.round(d));
        double sx = w / nx, sz = d / nz;
        for (int ix = 0; ix < nx; ix++) {
            for (int iz = 0; iz < nz; iz++) {
                double x0 = center.x - hx + ix * sx, x1 = x0 + sx;
                double z0 = center.z - hz + iz * sz, z1 = z0 + sz;
                double y = center.y + Math.sin(time * 0.24 + ix * 1.4 + iz * 1.1) * (0.006 + boil * 0.008);
                quadTex(faces,
                    new Vec3(x0, y, z1), new Vec3(x1, y, z1), new Vec3(x1, y, z0), new Vec3(x0, y, z0),
                    col, false, TEX_LIQUID, offU, offV, offU + (float) sx, offV + (float) sz);
            }
        }
    }

    /** Every mapped lightning rod becomes a branch/union, including dead ends and runs attached through the shell. */
    static void sockets(List<Face> solid, BrewSteamState.StillView v, Vec3 eye) {
        var f=v.frame;
        var world=Minecraft.getInstance().level;if(world==null)return;
        int white=rgba(0xffffff,1);
        for(var p:f.pipes()) {
            var state=world.getBlockState(p);if(!(state.getBlock() instanceof net.minecraft.world.level.block.LightningRodBlock))continue;
            Vec3 center=Vec3.atCenterOf(p);double d=eye.distanceToSqr(center);if(d>96*96)continue;
            String material=BrewGraph.blockPath(state);int metal=material.contains("oxidized")||material.contains("weathered")?TEX_OXIDIZED:TEX_COPPER;
            int mask=v.socketMasks.getOrDefault(p,0);
            if(mask==0&&state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING))mask=1<<state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING).getOpposite().ordinal();
            // R107: sleek industrial copper tubing (3.5px straight, 4.5px elbow/T union + riveted casing flange collars).
            int cnt=Integer.bitCount(mask);
            boolean straight=cnt==2&&(mask==3||mask==12||mask==48);
            double pipeWidth=3.5*PX;
            double centerWidth=straight?pipeWidth:4.5*PX;
            voxBox(solid,center,centerWidth,centerWidth,centerWidth,metal,white,false);
            boolean isCoupler=v.layout!=null&&v.layout.couplers().contains(p);
            for(var dir:Direction.values())if((mask&(1<<dir.ordinal()))!=0){
                Vec3 n=new Vec3(dir.getStepX(),dir.getStepY(),dir.getStepZ());
                voxBeam(solid,center.add(n.scale(centerWidth*.5)),center.add(n.scale(.50)),pipeWidth,metal,white,false);
                if(isCoupler){
                    var adj=p.relative(dir);
                    if(!f.pipes().contains(adj)){
                        Vec3 up=dir.getAxis().isVertical()?new Vec3(1,0,0):new Vec3(0,1,0);
                        Vec3 side=n.cross(up).normalize();
                        voxBoxBasis(solid,center.add(n.scale(.455)),side,up,n,4.9*PX,4.9*PX,1.2*PX,TEX_IRON,white,false);
                        voxBoxBasis(solid,center.add(n.scale(.385)),side,up,n,4.3*PX,4.3*PX,0.9*PX,TEX_BRASS,white,false);
                    }
                }
            }
        }
    }

    /** The module itself remains a vanilla block. Gauge marks are in front of actual installed windows;
     * a tinted, submerged bar underneath the glass uses the authoritative receiver fill, never a fake idle animation. */
    static void casing(List<Face> out,BrewSteamState.StillView v,Vec3 eye){casing(out,null,v,eye,0);}
    static void casing(List<Face> out,List<Face> glow,BrewSteamState.StillView v,Vec3 eye,double now){
        if(v.hatch!=null)servicePlate(out,v.hatch,eye);
        var f=v.frame;
        if(v.layout!=null)for(var entry:v.layout.windows().entrySet()){
            sight(out,entry.getKey(),entry.getValue(),Math.clamp(f.waterLevel()/3f,0f,1f),f.ingredients()>0?f.mixTint():0x378fab,eye);
        }
        for(var sk:v.sleeves){if(sk.hatch()!=null)servicePlate(out,sk.hatch(),eye);float fill=0;int rgb=0x9ca8a6;
            for(var r:f.receivers())if(r.pos().equals(sk.core())){fill=r.fill();rgb=r.tint();break;}
            for(var w:sk.windows().entrySet())sight(out,w.getKey(),w.getValue(),Math.clamp(fill,0f,1f),rgb,eye);
        }
        // R114: visible living steam & recipe-tinted mist pulsing behind copper grates in shell/pipes!
        var world=Minecraft.getInstance()==null?null:Minecraft.getInstance().level;
        if(glow!=null&&world!=null&&(f.active()||v.smoothTemp>0.26f||v.smoothPressure>0.15f)){
            int mistRgb=liveSteamRgb(v);
            int brewRgb=liveBrewRgb(v);
            double power=Math.clamp(0.28+v.smoothTemp*0.45+v.smoothPressure*0.35,0.18,0.92);
            int grates=0;
            for(var p:f.shell()){
                if(grates>=10)break;
                if(!BrewGraph.blockPath(world.getBlockState(p)).endsWith("copper_grate"))continue;
                Vec3 gc=Vec3.atCenterOf(p);if(eye.distanceToSqr(gc)>36*36)continue;
                grates++;
                double rise=((now*0.045+p.getX()*0.37+p.getZ()*0.51)%1.0);
                double bandA=power*(0.30+0.26*Math.sin(now*0.16+grates));
                voxBox(glow,gc.add(0,-0.22+rise*0.44,0),10.5*PX,5.2*PX,10.5*PX,TEX_LIQUID,rgba(lerpRgb(mistRgb,brewRgb,0.42f),bandA),true);
                if(v.smoothPressure>0.58f){
                    voxBox(glow,gc,6.5*PX,6.5*PX,6.5*PX,TEX_WHITE,rgba(0xFF9C44,0.22*(v.smoothPressure-0.50f)),true);
                }
            }
        }
    }
    static void servicePlate(List<Face> out,me.copimine.fabric.brew.StillCircuit.Port p,Vec3 eye){
        var n=new Vec3(p.face().getStepX(),p.face().getStepY(),p.face().getStepZ());var up=p.face().getAxis().isVertical()?new Vec3(0,0,1):new Vec3(0,1,0);var x=up.cross(n);var mid=Vec3.atCenterOf(p.pos()).add(n.scale(.524));if(eye.distanceToSqr(mid)>40*40)return;
        int w=rgba(0xffffff,1);voxBoxBasis(out,mid,x,up,n,.55,.49,.055,TEX_IRON,w,false);
        voxBoxBasis(out,mid.add(n.scale(.047)),x,up,n,.44,.38,.055,TEX_COPPER,w,false);
        // Asymmetric square handle; two hinges are flush with the selected housing face.
        for(int side:new int[]{-1,1}){voxBoxBasis(out,mid.add(x.scale(side*.12)).add(n.scale(.095)),x,up,n,.055,.085,.10,TEX_BRASS,w,false);}
        voxBoxBasis(out,mid.add(n.scale(.15)),x,up,n,.29,.061,.055,TEX_BRASS,w,false);
    }
    static void sight(List<Face> out,BlockPos p,Direction d,float fill,int tint,Vec3 eye){
        Vec3 n=new Vec3(d.getStepX(),d.getStepY(),d.getStepZ()),up=d.getAxis().isVertical()?new Vec3(0,0,1):new Vec3(0,1,0),x=up.cross(n);Vec3 mid=Vec3.atCenterOf(p).add(n.scale(.494));if(eye.distanceToSqr(mid)>40*40)return;
        int w=rgba(0xffffff,1);voxBoxBasis(out,mid.subtract(n.scale(.17)),x,up,n,.95,.95,.055,TEX_IRON,rgba(0x46525a,1),false);for(int side:new int[]{-1,1})voxBoxBasis(out,mid.add(x.scale(side*.27)),x,up,n,.043,.80,.054,TEX_IRON,w,false);
        for(int side:new int[]{-1,1})voxBoxBasis(out,mid.add(up.scale(side*.38)),x,up,n,.58,.051,.056,TEX_COPPER,w,false);
        for(int i=1;i<=3;i++)voxBoxBasis(out,mid.add(x.scale(.21)).add(up.scale(i*.18-.36)).add(n.scale(.024)),x,up,n,.09,.024,.03,TEX_BRASS,w,false);
        if(fill>.005){double height=.69*fill;var center=mid.add(up.scale(-.345+height/2)).subtract(n.scale(.085));
            voxBoxBasis(out,center,x,up,n,.445,height,.10,TEX_LIQUID,rgba(tint,.88),false);
            voxBoxBasis(out,center.add(up.scale(height*.5)),x,up,n,.445,.023,.10,TEX_LIQUID,rgba(lerpRgb(tint,0xffe6be,.25f),.92),false);}
    }

    /** Exterior plumbing is static and opaque. Active carrying runs pulse with compact pressure bands & sight flow. */
    static void plumbing(List<Face> solid,List<Face> glow,BrewSteamState.StillView v,Vec3 eye,double now){
        opaquePipes(solid,glow,v,eye,now);
        casing(solid,glow,v,eye,now);
        handwheel(solid,glow,v,eye,now);
    }
    static void opaquePipes(List<Face> solid,BrewSteamState.StillView v,Vec3 eye){opaquePipes(solid,null,v,eye,0);}
    static void opaquePipes(List<Face> solid,List<Face> glow,BrewSteamState.StillView v,Vec3 eye,double now){
        sockets(solid,v,eye);var level=Minecraft.getInstance().level;if(level==null)return;
        final int white=rgba(0xffffff,1);var drawn=new java.util.HashSet<BlockPos>();
        boolean liveFlow=glow!=null&&v.frame.active()&&v.smoothTemp>0.25f&&v.frame.fuelRatio()>0f;
        int flowRgb=liveFlow?lerpRgb(liveBrewRgb(v),0xFFE7A8,0.28f):0;
        for(var edge:v.flow.edges()){
            var a=edge.a();var b=edge.b();var mid=Vec3.atCenterOf(a).lerp(Vec3.atCenterOf(b),.5);
            if(eye.distanceToSqr(mid)>40*40||a.distManhattan(b)!=1)continue;
            var near=level.getBlockState(a);var far=level.getBlockState(b);
            if(near.is(net.minecraft.world.level.block.Blocks.HOPPER)||far.is(net.minecraft.world.level.block.Blocks.HOPPER))continue;
            // R114: living directional flow pulse gliding along active carrying copper pipe edges (even lightning_rods!)
            if(liveFlow&&edge.carries()&&eye.distanceToSqr(mid)<28*28){
                double flowPhase=(now*0.09-edge.depth()*0.28);
                double frac=flowPhase-Math.floor(flowPhase);
                Vec3 pulseAt=Vec3.atCenterOf(a).lerp(Vec3.atCenterOf(b),frac);
                Vec3 dir=Vec3.atCenterOf(b).subtract(Vec3.atCenterOf(a));
                Vec3 up=Math.abs(dir.y)>0.5?new Vec3(1,0,0):new Vec3(0,1,0);
                Vec3 side=dir.cross(up).normalize();
                double bandA=Math.sin(frac*Math.PI)*(0.45+0.40*v.smoothTemp);
                if(bandA>0.08){
                    voxBoxBasis(glow,pulseAt,side,up,dir,4.2*PX,4.2*PX,1.8*PX,TEX_WHITE,rgba(flowRgb,bandA),true);
                }
            }
            if(!BrewGraph.isThinPipe(far)||far.getBlock() instanceof net.minecraft.world.level.block.LightningRodBlock)continue;
            int metal=BrewGraph.blockPath(far).matches(".*(weathered|oxidized).*")?TEX_OXIDIZED:TEX_COPPER;
            // R107: slim industrial copper pipe runs (3.5px tube, 4.4px union sockets).
            var end=Vec3.atCenterOf(b);
            voxBeam(solid,mid,end,3.5*PX,metal,white,false);
            if(BrewGraph.isThinPipe(near)&&!(near.getBlock() instanceof net.minecraft.world.level.block.LightningRodBlock))
                voxBeam(solid,Vec3.atCenterOf(a),mid,3.5*PX,metal,white,false);
            if(drawn.add(b))voxBox(solid,end,4.4*PX,4.4*PX,4.4*PX,metal,white,false);
        }
    }

    static void handwheel(List<Face> solid,List<Face> glow,BrewSteamState.StillView v,Vec3 eye,double now){
        var f=v.frame;var level=Minecraft.getInstance().level;if(level==null)return;int white=rgba(0xffffff,1), steamRgb=liveSteamRgb(v);
        // 100% Minecraft-Voxel Octagonal Valve Handwheel (replaces smooth 16-segment ring!)
        if (f.valvePos() == null) return;
        var vp = f.valvePos();
        Direction open = Direction.UP;
        Direction preferred = Direction.from3DDataValue(Math.clamp(f.frontFace(), 2, 5));
        for (Direction dir : new Direction[]{preferred, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP}) {
            var adjacent = vp.relative(dir);
            if (level.getBlockState(adjacent).isAir() && !f.pipes().contains(adjacent) && !f.shell().contains(adjacent)) {
                open = dir;
                break;
            }
        }
        var mountState=level.getBlockState(vp);
        var attach=net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE;
        boolean mounted=f.hasPhysicalValve()&&mountState.hasProperty(attach);
        Direction front=mounted?switch(mountState.getValue(attach)){
            case WALL -> mountState.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            case FLOOR,CEILING -> open.getAxis().isVertical()?preferred:open;
        }:open;
        if(v.wheel!=null){vp=v.wheel.pos();front=v.wheel.face();}
        Vec3 n=new Vec3(front.getStepX(),front.getStepY(),front.getStepZ());
        Vec3 u0 = n.cross(Math.abs(n.y) == 1 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 w0 = n.cross(u0).normalize();
        double angle=WorkerMotion.wheel(vp,now,v.prevAngle+(v.valveAngle-v.prevAngle)*(now-Math.floor(now)));
        double ca=Math.cos(angle),sa=Math.sin(angle);
        Vec3 ru = u0.scale(ca).add(w0.scale(sa));
        Vec3 rw = w0.scale(ca).subtract(u0.scale(sa));

        Vec3 base=Vec3.atCenterOf(vp).add(n.scale((v.wheel!=null?.04:mounted?-.73:BrewGraph.isThinPipe(mountState)?-.10:.26)-.20*(1-deploy(v,now))));
        Vec3 wheelC=base.add(n.scale(.56+.037*angle/Math.PI));
        boolean isTap = vp.equals(f.tapPos());
        if (!isTap) {
            int wheelTex = f.valveOpen() ? TEX_OXIDIZED : TEX_VALVE;
            // The underlying lever keeps its vanilla hitbox, attachment, power and drops.
            if(mounted){
                var middle=Vec3.atCenterOf(vp);var hub=middle.subtract(n.scale(.19));
                if(mountState.getValue(attach)!=net.minecraft.world.level.block.state.properties.AttachFace.WALL){
                    double sign=mountState.getValue(attach)==net.minecraft.world.level.block.state.properties.AttachFace.FLOOR?-1:1;
                    var foot=middle.add(0,sign*.46,0);hub=middle.add(0,sign*.09,0);base=hub.subtract(n.scale(.26));
                    voxBox(solid,foot,.48,.08,.48,TEX_IRON,white,false);voxBeam(solid,foot,hub,.25,TEX_COPPER,white,false);
                }
                voxBoxBasis(solid,hub,u0,w0,n,.63,.74,.53,TEX_IRON,white,false);
                voxBoxBasis(solid,hub.add(n.scale(.27)),u0,w0,n,.54,.59,.07,TEX_COPPER,white,false);
                voxBoxBasis(solid,hub.add(n.scale(.36)),u0,w0,n,.23,.23,.18,TEX_BRASS,white,false);
                wheelC=hub.add(n.scale(.52+.028*angle/Math.PI));
            }
            // Bolted bonnet + brass gland stem
            voxBoxBasis(solid, base.add(n.scale(0.32)), u0, w0, n, 4.2 * PX, 4.2 * PX, 2.2 * PX, TEX_IRON, white, false);
            voxBoxBasis(solid, base.add(n.scale(0.45)), u0, w0, n, 2.2 * PX, 2.2 * PX, 3.6 * PX, TEX_BRASS, white, false);
            // 4 cardinal rim bars + 4 corner bevel voxel cubes = authentic Minecraft pixel wheel!
            double r = f.shell().size() >= 6 ? 5.1 * PX : 4.65 * PX;
            double barL = r * 1.45;
            voxBoxBasis(solid, wheelC.add(rw.scale(r)),  ru, rw, n, barL, 1.6 * PX, 1.6 * PX, wheelTex, white, false);
            voxBoxBasis(solid, wheelC.subtract(rw.scale(r)), ru, rw, n, barL, 1.6 * PX, 1.6 * PX, wheelTex, white, false);
            voxBoxBasis(solid, wheelC.add(ru.scale(r)),  ru, rw, n, 1.6 * PX, barL, 1.6 * PX, wheelTex, white, false);
            voxBoxBasis(solid, wheelC.subtract(ru.scale(r)), ru, rw, n, 1.6 * PX, barL, 1.6 * PX, wheelTex, white, false);
            double cd = r * 0.70;
            for (int su : new int[]{-1, 1}) for (int sw : new int[]{-1, 1}) {
                voxBoxBasis(solid, wheelC.add(ru.scale(su * cd)).add(rw.scale(sw * cd)),
                    ru, rw, n, 1.8 * PX, 1.8 * PX, 1.6 * PX, wheelTex, white, false);
            }
            voxBoxBasis(solid,wheelC.add(rw.scale(r)).add(n.scale(.064)),ru,rw,n,1.9*PX,1.9*PX,3.8*PX,TEX_BRASS,white,false);
            // An asymmetric bright witness stripe on the knob and a stationary point on the bonnet.
            // Unlike four symmetric spokes, the indicator makes a full half-turn readable at a glance.
            Vec3 lug=wheelC.add(rw.scale(r)).add(n.scale(.182));
            voxBoxBasis(solid,lug,ru,rw,n,.128,.10,.045,TEX_WHITE,rgba(0xffebaa,1),false);
            voxBoxBasis(solid,wheelC.add(w0.scale(r+.086)).subtract(n.scale(.14)),u0,w0,n,.085,.12,.08,TEX_BRASS,white,false);
            // Cross spokes + center brass nut
            voxBoxBasis(solid, wheelC, ru, rw, n, r * 1.85, 1.2 * PX, 1.1 * PX, TEX_IRON, white, false);
            voxBoxBasis(solid, wheelC, ru, rw, n, 1.2 * PX, r * 1.85, 1.1 * PX, TEX_IRON, white, false);
            voxBoxBasis(solid, wheelC.add(n.scale(0.3 * PX)), ru, rw, n, 2.4 * PX, 2.4 * PX, 2.0 * PX, TEX_BRASS, white, false);
        }
        if (v.blastPulse > 0) {
            n=new Vec3(open.getStepX(),open.getStepY(),open.getStepZ());
            u0=n.cross(Math.abs(n.y)==1?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
            w0=n.cross(u0);
            for (int i = 0; i < 7; i++) {
                double travel = (now * 0.102 + i / 7.0) % 1.0;
                var p = plane(wheelC.add(n.scale(0.16 + travel * 1.43)), u0, w0, i * 2.4, 0.33 * travel);
                puff(solid, eye, p, 0.18 + travel * 0.37, 0.18 + travel * 0.37, steamRgb, v.blastPulse * (1 - travel));
            }
        }
    }

    /** Square-beveled pixel timing rim (32 segments total so BrewMeshCheck taken.size()==32, plus golden voxel sparks on active windows!). */
    static void timing(List<Face> glow, Vec3 center, Vec3 x, Vec3 z, BrewSteamState.StillView v, double now) {
        var f = v.frame;
        int live = f.fuelRatio() > 0 && f.temp() >= 0.30f ? BrewWire.window(f.progress()) & ~f.accents() : 0;
        double half = 0.465;
        double thick = 0.055;
        for (int i = 0; i < 32; i++) {
            int side = i / 8;
            double t0 = -half + (i % 8) * (half * 2.0 / 8.0);
            double t1 = -half + ((i % 8) + 1) * (half * 2.0 / 8.0);
            int bit = i == 8 ? 1 : i == 16 ? 2 : i == 24 ? 4 : 0;
            boolean bright = (live & bit) != 0;
            int tint = bright ? 0xFFD852 : (f.accents() & bit) != 0 ? 0x5EFFD4 : bit != 0 ? 0xFFEBCD
                : i < 32 * v.smoothProgress ? 0xD29352 : 0x5A463A;
            Vec3 p0, p1, p2, p3;
            if (side == 0) {
                p0 = center.add(x.scale(t0)).add(z.scale(half));
                p1 = center.add(x.scale(t1)).add(z.scale(half));
                p2 = center.add(x.scale(t1)).add(z.scale(half + thick));
                p3 = center.add(x.scale(t0)).add(z.scale(half + thick));
            } else if (side == 1) {
                p0 = center.add(x.scale(half)).add(z.scale(-t0));
                p1 = center.add(x.scale(half)).add(z.scale(-t1));
                p2 = center.add(x.scale(half + thick)).add(z.scale(-t1));
                p3 = center.add(x.scale(half + thick)).add(z.scale(-t0));
            } else if (side == 2) {
                p0 = center.add(x.scale(-t0)).add(z.scale(-half));
                p1 = center.add(x.scale(-t1)).add(z.scale(-half));
                p2 = center.add(x.scale(-t1)).add(z.scale(-half - thick));
                p3 = center.add(x.scale(-t0)).add(z.scale(-half - thick));
            } else {
                p0 = center.add(x.scale(-half)).add(z.scale(t0));
                p1 = center.add(x.scale(-half)).add(z.scale(t1));
                p2 = center.add(x.scale(-half - thick)).add(z.scale(t1));
                p3 = center.add(x.scale(-half - thick)).add(z.scale(t0));
            }
            quadTex(glow, p0, p1, p2, p3, rgba(tint, bright ? 1.0 : 0.86), true, TEX_WHITE, 0, 0, 1, 1);
            if (bright) {
                Vec3 mid = p0.lerp(p2, 0.5).add(0, 0.06 + 0.04 * Math.sin(0.32 * now), 0);
                voxBox(glow, mid, 1.5 * PX, 3.0 * PX, 1.5 * PX, TEX_WHITE, rgba(tint, 0.95), true);
            }
        }
    }

    /** Voxel framed sight-glass column on barrel/boiler (oriented along front face). */
    static void sightGlass(List<Face> solid, List<Face> glow, Vec3 top, double fill, int tint) {
        sightGlass(solid, glow, top.add(0, -0.5, 0), new Vec3(0, 0, 1), new Vec3(1, 0, 0), fill, tint);
    }

    static void sightGlass(List<Face> solid, List<Face> glow, Vec3 blockC, Vec3 fn, Vec3 fu, double fill, int tint) {
        int white = rgba(0xFFFFFF, 1.0);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 low = blockC.add(fn.scale(0.55)).add(fu.scale(0.30)).add(0, -0.34, 0);
        Vec3 high = low.add(0, 0.68, 0);
        Vec3 mid = low.lerp(high, 0.5);
        voxBoxBasis(solid, mid, fu, up, fn, 2.2 * PX, 0.68, 2.2 * PX, TEX_WHITE, rgba(0xB8ECF2, 0.30), false);
        if (fill > 0.01) {
            double fh = 0.64 * Math.clamp(fill, 0.02, 1.0);
            voxBoxBasis(glow, low.add(0, fh * 0.5 + 0.02, 0), fu, up, fn, 1.5 * PX, fh, 1.5 * PX, TEX_LIQUID, rgba(tint, 0.95), true);
        }
        voxBoxBasis(solid, low,  fu, up, fn, 2.8 * PX, 1.4 * PX, 2.8 * PX, TEX_BRASS, white, false);
        voxBoxBasis(solid, high, fu, up, fn, 2.8 * PX, 1.4 * PX, 2.8 * PX, TEX_BRASS, white, false);
        voxBoxBasis(solid, mid,  fu, up, fn, 2.6 * PX, 0.9 * PX, 2.6 * PX, TEX_IRON, white, false);
    }

    private static Direction approxDir(Vec3 v) {
        double ax = Math.abs(v.x), ay = Math.abs(v.y), az = Math.abs(v.z);
        if (ax >= ay && ax >= az) return v.x >= 0 ? Direction.EAST : Direction.WEST;
        if (ay >= ax && ay >= az) return v.y >= 0 ? Direction.UP : Direction.DOWN;
        return v.z >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /**
     * Monolithic Industrial Factory Stitching:
     * - Unified riveted cast-iron boiler jacket wrapping merged cauldrons (1..9) + firebox corner posts.
     * - Clean exterior riveted angle-iron brackets on copper/stone shell (zero weird floating strips!).
     * - Overhead Minecraft-voxel geared agitator + spoked cogwheel + pixel-wood 4-blade whisk paddle!
     * - Framed sight-glass boiler column + wooden cask iron hoops + voxel brass spigot tap.
     */
    static void stitchStation(List<Face> solid, List<Face> glow, BrewSteamState.StillView v, Vec3 eye, double now) {
        var f = v.frame;
        if (eye.distanceToSqr(Vec3.atCenterOf(f.anchor())) >= 26 * 26) return;
        int white = rgba(0xFFFFFF, 1.0);
        int brewRgb = liveBrewRgb(v);

        // 1. Unified Cast-Iron Monolithic Boiler Tank wrapping the entire merged cauldron cluster!
        if (!f.vats().isEmpty()) {
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            int minY = Integer.MAX_VALUE;
            double sumX = 0, sumZ = 0;
            for (var vat : f.vats()) {
                minX = Math.min(minX, vat.getX()); maxX = Math.max(maxX, vat.getX());
                minZ = Math.min(minZ, vat.getZ()); maxZ = Math.max(maxZ, vat.getZ());
                minY = Math.min(minY, vat.getY());
                sumX += vat.getX() + 0.5; sumZ += vat.getZ() + 0.5;
            }
            // Build the iron apron on the exposed contour, including re-entrant L corners.
            if (f.vats().size()>1 || !f.shell().isEmpty()) {
                var outline=new HashSet<>(f.vats());
                for(var vat:f.vats())for(var side:Direction.Plane.HORIZONTAL){
                    if(outline.contains(vat.relative(side)))continue;
                    Vec3 n=new Vec3(side.getStepX(),0,side.getStepZ());
                    Vec3 up=new Vec3(0,1,0),across=n.cross(up);
                    var seam=Vec3.atCenterOf(vat).add(n.scale(.527));
                    for(double h:new double[]{.39,-.28,-1.415})
                        voxBoxBasis(solid,seam.add(0,h,0),across,up,n,1,2*PX,1.35*PX,TEX_IRON,white,false);
                    var leg=seam.add(across.scale(.476));
                    voxBox(solid,leg.add(0,-.46,0),2*PX,1.88,2*PX,TEX_IRON,white,false);
                    voxBox(solid,leg.add(0,.41,0),2.6*PX,1.65*PX,2.6*PX,TEX_BRASS,white,false);
                    if(v.commissionPulse>.02f)voxBox(glow,leg.add(0,.493,0),2.25*PX,.7*PX,2.25*PX,
                        TEX_WHITE,rgba(0xffcf58,v.commissionPulse*.66),true);
                }
            }

            // Dimming magma / cooling crust overlay beneath cauldrons as heatCharge fades 0.92 -> 0.0!
            var clientLvl = Minecraft.getInstance() == null ? null : Minecraft.getInstance().level;
            if (clientLvl != null && f.heatCharge() < 0.92f) {
                double coolFrac = Math.clamp((0.92 - f.heatCharge()) / 0.92, 0.0, 1.0);
                int crustTint = lerpRgb(0x4E2822, 0x2E1919, (float) coolFrac);
                double crustAlpha = 0.14 + coolFrac * 0.68;
                for (var vat : f.vats()) {
                    BlockPos hb = vat.below();
                    if (!clientLvl.getBlockState(hb).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) continue;
                    Vec3 hc = Vec3.atCenterOf(hb);
                    voxBox(solid, hc, 1.008, 1.008, 1.008, TEX_SOOT, rgba(crustTint, crustAlpha), false);
                    if (f.heatCharge() > 0.08f) {
                        double heatFrac = Math.clamp(f.heatCharge() / 0.92, 0.0, 1.0);
                        double pulse = (0.28 + 0.72 * heatFrac) * (0.70 + 0.30 * Math.sin(now * 0.20 + hb.getX()));
                        int crackCol = lerpRgb(0xCC3410, 0xFF8C24, (float) heatFrac);
                        voxBox(glow, hc, 1.012, 2.2 * PX, 1.012, TEX_WHITE, rgba(crackCol, pulse * 0.48), true);
                        voxBox(glow, hc.add(0, 0.24, 0), 1.010, 1.2 * PX, 5.5 * PX, TEX_WHITE, rgba(crackCol, pulse * 0.36), true);
                    }
                }
            }

            // 2. Expensive Vanilla Auto-Stirrer (only mounted when player built gold/diamond/netherite + redstone/piston drive!)
            if (f.hasAutoMixer()) {
                double mcx = sumX / f.vats().size(), mcz = sumZ / f.vats().size();
                double gearY = minY + 2.05;
                var client=Minecraft.getInstance();
                var level=client==null?null:client.level;
                if(level!=null)search:for(var vat:f.vats())for(int dy=1;dy<=3;dy++){
                    var pin=vat.above(dy);
                    if(BrewGraph.isMixerAxle(level.getBlockState(pin))&&BrewGraph.hasAutoMixerDrive(level,pin)){
                        mcx=pin.getX()+.5;mcz=pin.getZ()+.5;gearY=pin.getY()+.18;
                        break search;
                    }
                }
                // Heavy riveted gearbox + gold/brass crown cap + redstone status pip
                voxBox(solid, new Vec3(mcx, gearY, mcz), 9 * PX, 6 * PX, 9 * PX, TEX_IRON, white, false);
                voxBox(solid, new Vec3(mcx, gearY + 2.5 * PX, mcz), 10 * PX, 2 * PX, 10 * PX, TEX_BRASS, white, false);
                voxBox(solid, new Vec3(mcx, gearY - 2.5 * PX, mcz), 10 * PX, 2 * PX, 10 * PX, TEX_COPPER, white, false);
                int statusCol = v.autoStirPulse > 0.1f ? 0x58FFBE : (f.active() ? 0xFF5238 : 0x8A3224);
                voxBox(glow, new Vec3(mcx, gearY, mcz + 4.8 * PX), 2.2 * PX, 2.2 * PX, 0.9 * PX, TEX_WHITE, rgba(statusCol, 0.96), true);
                voxBox(glow, new Vec3(mcx, gearY, mcz - 4.8 * PX), 2.2 * PX, 2.2 * PX, 0.9 * PX, TEX_WHITE, rgba(statusCol, 0.96), true);

                // Rotating voxel spoked brass/iron cogwheel on top of gearbox
                double spin=v.orbit+(now-Math.floor(now))*(v.speed+v.stirPulse*.34);
                Vec3 rx = new Vec3(Math.cos(spin), 0, Math.sin(spin));
                Vec3 rz = new Vec3(-Math.sin(spin), 0, Math.cos(spin));
                Vec3 ry = new Vec3(0, 1, 0);
                Vec3 cogC = new Vec3(mcx, gearY + 4.2 * PX, mcz);
                voxBoxBasis(solid, cogC, rx, ry, rz, 7 * PX, 2 * PX, 7 * PX, TEX_BRASS, white, false);
                voxBoxBasis(solid, cogC, rx, ry, rz, 11 * PX, 1.5 * PX, 2.2 * PX, TEX_IRON, white, false);
                voxBoxBasis(solid, cogC, rx, ry, rz, 2.2 * PX, 1.5 * PX, 11 * PX, TEX_IRON, white, false);

                if (v.autoStirPulse > 0.05f) {
                    for (int k = 0; k < 4; k++) {
                        double a = spin + k * Math.PI * 0.5;
                        voxBox(glow, cogC.add(Math.cos(a) * 0.42, 0.08, Math.sin(a) * 0.42),
                            1.4 * PX, 1.4 * PX, 1.4 * PX, TEX_WHITE, rgba(0xFFD858, v.autoStirPulse), true);
                    }
                }

                // Stepped cast-iron drive shaft + pixel-wood 4-blade agitator paddle dipping into liquid!
                if (f.waterLevel() > 0) {
                    double drop = 0.04 * Math.sin(now * 0.16) + v.stirPulse * 0.14;
                    double headY = minY + liquidHeight(f.waterLevel()) + 0.02 - drop;
                    double shaftLen = Math.max(0.25, gearY - headY);
                    Vec3 head = new Vec3(mcx, headY, mcz);
                    voxBox(solid, head.add(0, shaftLen * 0.5, 0), 2.2 * PX, shaftLen, 2.2 * PX, TEX_IRON, white, false);
                    voxBox(solid, head.add(0, 0.24, 0), 3.6 * PX, 2.0 * PX, 3.6 * PX, TEX_BRASS, white, false);
                    voxBoxBasis(solid, head, rx, ry, rz, 11 * PX, 2.4 * PX, 2.0 * PX, TEX_WOOD, white, false);
                    voxBoxBasis(solid, head, rx, ry, rz, 2.0 * PX, 2.4 * PX, 11 * PX, TEX_WOOD, white, false);
                    voxBoxBasis(solid, head, rx, ry, rz, 3.4 * PX, 3.0 * PX, 3.4 * PX, TEX_IRON, white, false);
                }
            }
        }

        // 3. Clean Outer Riveted Angle-Iron Corner Brackets on Factory Casing (reads as ONE heavy riveted boiler!)
        if (!f.shell().isEmpty()) {
            var shellSet = new HashSet<>(f.shell());
            int trimTex = f.styleKind() == BrewGraph.STYLE_OXIDIZED ? TEX_OXIDIZED : TEX_IRON;
            int drawn = 0;
            for (BlockPos p : f.shell()) {
                if (drawn++ >= 28) break;
                Vec3 c = Vec3.atCenterOf(p);
                boolean hasUp = shellSet.contains(p.above());
                for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                    if (shellSet.contains(p.relative(d))) continue;
                    Vec3 n = new Vec3(d.getStepX(), 0, d.getStepZ());
                    Vec3 u = n.cross(new Vec3(0, 1, 0)).normalize();
                    Direction uDir = approxDir(u);
                    // Top riveted cornice bar on exterior top edge
                    if (!hasUp) {
                        voxBoxBasis(solid, c.add(n.scale(0.47)).add(0, 0.46, 0), u, new Vec3(0, 1, 0), n,
                            1.02, 1.5 * PX, 1.6 * PX, trimTex, white, false);
                    }
                    // Vertical riveted corner angle-iron ONLY on true outer vertical edges
                    if (!shellSet.contains(p.relative(uDir))) {
                        voxBoxBasis(solid, c.add(n.scale(0.475)).add(u.scale(0.475)), u, new Vec3(0, 1, 0), n,
                            1.5 * PX, 1.01, 1.5 * PX, trimTex, white, false);
                    }
                }
            }
        }

        // 4. Riveted Iron Barrel Hoops on multi-block wooden casks
        if (f.cask().size() >= 2) {
            var caskSet = new HashSet<>(f.cask());
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            for (BlockPos p : f.cask()) { minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY()); }
            for (BlockPos p : f.cask()) {
                if (p.getY() != minY && p.getY() != maxY) continue;
                Vec3 c = Vec3.atCenterOf(p);
                for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                    if (caskSet.contains(p.relative(d))) continue;
                    Vec3 n = new Vec3(d.getStepX(), 0, d.getStepZ());
                    Vec3 u = n.cross(new Vec3(0, 1, 0)).normalize();
                    voxBoxBasis(solid, c.add(n.scale(0.51)).add(0, -0.18, 0), u, new Vec3(0, 1, 0), n,
                        1.02, 1.8 * PX, 1.2 * PX, TEX_IRON, white, false);
                }
            }
        }

        // 5. Framed Voxel Sight-Glass Boiler Window with live color-shifting brew column!
        if (!f.glass().isEmpty()) {
            double levelFrac = f.active() ? Math.clamp(0.18 + v.smoothProgress * 0.78, 0.15, 0.96)
                : Math.clamp(f.outputFill(), 0.22, 0.92);
            int gTint = f.soulMode() ? lerpRgb(0x45E5FF, brewRgb, 0.45f) : brewRgb;
            var sorted = new ArrayList<>(f.glass());
            sorted.sort(Comparator.comparingInt(BlockPos::getY));
            int nCols = sorted.size();
            for (int i = 0; i < nCols; i++) {
                BlockPos gp = sorted.get(i);
                Vec3 gc = Vec3.atCenterOf(gp);
                double band = Math.clamp(levelFrac * nCols - i, 0, 1);
                if (band > 0.02) {
                    double h = 0.84 * band;
                    voxBox(glow, gc.add(0, -0.42 + h * 0.5, 0), 9 * PX, h, 9 * PX, TEX_LIQUID, rgba(gTint, 0.82), true);
                    double ph = (now * 0.08 + i * 0.37) % 1.0;
                    voxBox(glow, gc.add(Math.sin(now * 0.2 + i) * 0.10, -0.38 + ph * h, Math.cos(now * 0.17 + i) * 0.10),
                        1.4 * PX, 1.4 * PX, 1.4 * PX, TEX_WHITE, rgba(0xFFFFFF, 0.85), true);
                }
                for (double ox : new double[]{-0.45, 0.45}) for (double oz : new double[]{-0.45, 0.45}) {
                    voxBox(solid, gc.add(ox, 0, oz), 1.6 * PX, 1.01, 1.6 * PX, TEX_IRON, white, false);
                }
                voxBox(solid, gc.add(0,  0.45, 0), 14 * PX, 1.8 * PX, 14 * PX, TEX_BRASS, white, false);
                voxBox(solid, gc.add(0, -0.45, 0), 14 * PX, 1.8 * PX, 14 * PX, TEX_BRASS, white, false);
            }
        }

        // Compact external outlet; the actual recipe colour is read through the glass.
        if (f.tapPos() != null) {
            Vec3 spout = Vec3.atCenterOf(f.tapPos());
            voxBox(solid, spout.add(0, -0.02, 0), 3.0 * PX, 3.0 * PX, 4.0 * PX, TEX_BRASS, white, false);
            voxBox(solid, spout.add(0, -0.14, 0), 2.0 * PX, 2.8 * PX, 2.0 * PX, TEX_BRASS, white, false);

        }
    }

    static void module(List<Face> solid, List<Face> glow, BrewSteamState.StillView v, Vec3 eye, double now) {
        for (var r : v.frame.receivers()) receiver(solid, glow, v, eye, now, r);
    }

    /** Receiver support follows the actual vanilla outline: both slab halves, both horizontal trapdoor
     * halves and a pressed/unpressed weighted plate all have different top faces. */
    record TraySeat(double height,double rim,boolean hinged,Vec3 hinge){}
    static TraySeat traySeat(net.minecraft.world.phys.shapes.VoxelShape shape){
        if(shape==null||shape.isEmpty())return new TraySeat(.5,.46,false,Vec3.ZERO);
        var b=shape.bounds();boolean hinged=Math.min(b.getXsize(),b.getZsize())<.35;
        return new TraySeat(Math.clamp(b.maxY,0,1),Math.min(.46,Math.max(b.getXsize(),b.getZsize())*.5-.027),hinged,new Vec3((b.minX+b.maxX)*.5-.5,0,(b.minZ+b.maxZ)*.5-.5));
    }
    static void receiver(List<Face> solid, List<Face> glow, BrewSteamState.StillView v, Vec3 eye, double now, BrewWire.Receiver r) {
        var f = v.frame;
        var pos = r.pos();
        int aging=r.tier()<0?f.agingTier():r.tier();
        int hits=r.kind()==BrewGraph.OUT_PRESS?Math.max(0,Math.round(r.fill()*4)-1):0;
        Vec3 blockC = Vec3.atCenterOf(pos);
        Vec3 top = blockC.add(0, 0.50, 0);
        int white = rgba(0xFFFFFF, 1.0);
        int color = r.tint() & 0xFFFFFF;
        double fill = v.outputLevels.getOrDefault(r.pos(),r.fill());
        TraySeat seat=null;Vec3 surface=blockC;
        if(r.kind()==BrewGraph.OUT_POWDER){var mc=Minecraft.getInstance();var world=mc==null?null:mc.level;
            var shape=world!=null&&world.hasChunkAt(pos)?world.getBlockState(pos).getShape(world,pos):null;
            seat=traySeat(shape);surface=Vec3.atBottomCenterOf(pos).add(0,seat.height()+.001,0);}


        // Ready indicator: subtle glowing corner pixels around base instead of giant round ring
        if (fill >= 0.92 || (r.kind() == BrewGraph.OUT_BARREL && aging > 0) || (r.kind() == BrewGraph.OUT_PRESS && hits >= 3)) {
            double pulse = 0.55 + 0.38 * Math.sin(now * 0.18);
            int readyCol = r.kind() == BrewGraph.OUT_BARREL && aging > 0 ? 0xFFD25A : 0x5EFFC8;
            for (double ox : new double[]{-0.48, 0.48}) for (double oz : new double[]{-0.48, 0.48}) {
                voxBox(glow, seat==null?blockC.add(ox,-.44,oz):surface.add(ox*seat.rim()/.48,.065,oz*seat.rim()/.48), 2.0 * PX, 1.4 * PX, 2.0 * PX, TEX_WHITE, rgba(readyCol, pulse), true);
            }
        }

        switch (r.kind()) {
            case BrewGraph.OUT_BARREL -> {
                // Riveted iron hoops + voxel brass spigot tap + aging pips + top sight basin + stepped condenser!
                voxBox(solid, blockC.add(0,  0.28, 0), 1.03, 1.8 * PX, 1.03, TEX_IRON, white, false);
                voxBox(solid, blockC.add(0, -0.28, 0), 1.03, 1.8 * PX, 1.03, TEX_IRON, white, false);
                Direction ff = Direction.from3DDataValue(Math.clamp(f.frontFace(), 2, 5));
                Vec3 fn = new Vec3(ff.getStepX(), 0, ff.getStepZ());
                Vec3 fu = fn.cross(new Vec3(0, 1, 0)).normalize();
                Vec3 tapBase = blockC.add(fn.scale(0.55)).add(0, -0.06, 0);
                voxBoxBasis(solid, tapBase, fu, new Vec3(0, 1, 0), fn, 3 * PX, 3 * PX, 3 * PX, TEX_BRASS, white, false);
                voxBoxBasis(solid, tapBase.add(fn.scale(0.08)).add(0, -0.10, 0), fu, new Vec3(0, 1, 0), fn, 2 * PX, 2.6 * PX, 2 * PX, TEX_BRASS, white, false);
                voxBoxBasis(solid, tapBase.add(0, 0.10, 0), fu, new Vec3(0, 1, 0), fn, 4 * PX, 1.2 * PX, 1.2 * PX, TEX_IRON, white, false);
                // 3 gold aging tier voxel pips (I -> II -> III)
                for (int i = 0; i < Math.min(3, aging); i++) {
                    voxBoxBasis(glow, blockC.add(fn.scale(0.53)).add(fu.scale((i - 1) * 0.22)).add(0, 0.30, 0),
                        fu, new Vec3(0, 1, 0), fn, 1.8 * PX, 1.8 * PX, 1.0 * PX, TEX_WHITE, rgba(0xFFD65E, 0.95), true);
                }
                // Voxel copper funnel rim on top of barrel + dynamic brew level
                voxBox(solid, top.add(0, 1.2 * PX, 0), 8 * PX, 2.4 * PX, 8 * PX, TEX_COPPER, white, false);
                if (fill > 0.01) {
                    drawLiquidPool(solid, top.add(0, 2.5 * PX, 0), 6.2 * PX, 6.2 * PX, color, now, 0.25);
                }
                boolean near = eye.distanceToSqr(top) < 144;
                if (near) sightGlass(solid, glow, blockC, fn, fu, fill, color);
                boolean sleeved = v.sleeves.stream().anyMatch(sk -> sk.core().equals(pos));
                if (!sleeved) {
                    var route = v.layout != null ? v.layout.routes().get(pos) : null;
                    BlockPos nearest = (route != null && !route.isEmpty()) ? route.getLast() : v.flow.spout();
                    if (nearest != null && nearest.distManhattan(pos) <= 2) {
                        Vec3 pipe = Vec3.atCenterOf(nearest);
                        Vec3 bend = new Vec3(pipe.x, Math.max(pipe.y, top.y + 0.48), pipe.z);
                        Vec3 nozzle = new Vec3(top.x, bend.y, top.z);
                        voxBeam(solid, pipe, bend, 2.0 * PX, TEX_COPPER, white, false);
                        voxBeam(solid, bend, nozzle, 1.9 * PX, TEX_COPPER, white, false);
                        voxBox(solid, nozzle.add(0, -1.1 * PX, 0), 2.6 * PX, 2.2 * PX, 2.6 * PX, TEX_BRASS, white, false);
                        // R114: living distillate droplet falling from condenser spout into funnel while brewing!
                        if (f.active() && v.smoothTemp > 0.28f) {
                            double dropU = (now * 0.085 + pos.getX() * 0.31) % 1.0;
                            Vec3 dropP = nozzle.add(0, -2.0 * PX - dropU * Math.max(0.18, nozzle.y - (top.y + 2.5 * PX)), 0);
                            voxBox(glow, dropP, 1.3 * PX, 2.0 * PX, 1.3 * PX, TEX_LIQUID, rgba(lerpRgb(color, 0xFFF4D0, 0.25f), 0.94), true);
                        }
                    }
                }
            }
            case BrewGraph.OUT_POWDER -> {
                // Copper crystallizing tray border + stepped Minecraft voxel crystal clusters (NO smooth cones!)
                Vec3 slabTop=surface;double edge=seat.rim(),width=2*edge+.065;
                // Full-width clear contact; the thin inner lip also supports the rim on narrow plates.
                voxBox(solid,slabTop.add(0,.15*PX,0),width,.30*PX,width,TEX_IRON,white,false);
                for(int sign:new int[]{-1,1}){
                    voxBox(solid,slabTop.add(0,.78*PX,sign*edge),width,1.56*PX,1.4*PX,TEX_COPPER,white,false);
                    voxBox(solid,slabTop.add(sign*edge,.78*PX,0),1.4*PX,1.56*PX,width,TEX_COPPER,white,false);}
                if(seat.hinged()){
                    var at=seat.hinge();var strut=at.lengthSqr()>1.e-7?at.normalize():new Vec3(0,0,1);var cross=new Vec3(strut.z,0,-strut.x);
                    for(int sign:new int[]{-1,1}){var side=cross.scale(sign*.31);
                        voxBeam(solid,slabTop.add(at).add(side).add(0,-.52,0),slabTop.subtract(strut.scale(.28)).add(side),1.3*PX,TEX_IRON,white,false);}}
                slabTop=slabTop.add(0,.3*PX,0);
                if (fill < 0.02) return;
                double[][] pts = {{-0.23, -0.18}, {0.22, -0.20}, {0.0, 0.02}, {-0.20, 0.22}, {0.24, 0.18}};
                int count = Math.clamp((int)Math.ceil(fill*5.),0,5);
                for (int i = 0; i < count; i++) {
                    double growth = Math.clamp(fill * 1.4 - i * 0.14, 0.35, 1.0);
                    double h = (4.8 * PX) * growth;
                    Vec3 cp = slabTop.add(pts[i][0], 0, pts[i][1]);
                    int cCol = rgba(lerpRgb(color, 0xD8FBFF, 0.22f), 0.96);
                    voxBox(solid, cp.add(0, h * 0.5, 0), 2.3 * PX, h, 2.3 * PX, TEX_CRYSTAL, cCol, false);
                    voxBox(glow,  cp.add(0, h + 1.1 * PX, 0), 1.4 * PX, 2.2 * PX, 1.4 * PX, TEX_CRYSTAL, rgba(0xE2FCFF, 0.90), true);
                    voxBox(solid, cp.add(1.4 * PX, h * 0.30, 0.7 * PX), 1.6 * PX, h * 0.60, 1.6 * PX, TEX_CRYSTAL, cCol, false);
                }
            }
            case BrewGraph.OUT_RACK -> {
                // Voxel iron drying crossbar + swaying pixel-textured herb bundles shifting fresh green -> cured amber!
                int cnt = Math.clamp(f.rackCount(),0,4); // no phantom herbs when the rack is empty
                Vec3 bar = blockC.add(0, -0.38, 0);
                voxBox(solid, bar, 14 * PX, 1.8 * PX, 1.8 * PX, TEX_IRON, white, false);
                int leafRgb = lerpRgb(0x69B842, lerpRgb(color, 0xC88A34, 0.65f), (float) Math.clamp(fill, 0, 1));
                for (int i = 0; i < cnt; i++) {
                    double ox = 0.22 * (i - (cnt - 1) * 0.5);
                    double sway = Math.sin(now * 0.11 + i * 1.3) * 0.045;
                    Vec3 tie = bar.add(ox, 0, 0);
                    voxBox(solid, tie.add(sway * 0.3, -1.2 * PX, 0), 0.9 * PX, 2.4 * PX, 0.9 * PX, TEX_BRASS, white, false);
                    voxBox(solid, tie.add(sway, -4.4 * PX, 0), 3.0 * PX, 4.6 * PX, 2.6 * PX, TEX_HERB, rgba(leafRgb, 1.0), false);
                    voxBox(solid, tie.add(sway * 1.3, -7.0 * PX, 0), 2.2 * PX, 2.2 * PX, 2.2 * PX, TEX_HERB, rgba(leafRgb, 1.0), false);
                }
            }
            case BrewGraph.OUT_PRESS -> {
                // Bolted Cast-Iron U-Gantry Tablet Press on Anvil + 3 pixel status bulbs + threaded screw + voxel tablets!
                for (int side : new int[]{-1, 1}) {
                    voxBox(solid, top.add(side * 0.38, 7 * PX, 0), 2.2 * PX, 14 * PX, 2.6 * PX, TEX_IRON, white, false);
                    voxBox(solid, top.add(side * 0.38, 1 * PX, 0), 3.4 * PX, 2.4 * PX, 4.0 * PX, TEX_BRASS, white, false);
                }
                // Copper hydraulic crosshead + dark-iron top cap
                voxBox(solid, top.add(0, 14 * PX, 0), 15 * PX, 3.8 * PX, 5.0 * PX, TEX_COPPER, white, false);
                voxBox(solid, top.add(0, 16.2 * PX, 0), 15.6 * PX, 1.4 * PX, 5.6 * PX, TEX_IRON, white, false);
                // 3 glowing pixel status lamps on front & back of crosshead (1/3, 2/3, 3/3 hits)
                for (int i = -1; i <= 1; i++) {
                    int light = hits > i + 1 ? 0x58FFBE : (fill > 0.02 ? 0xFFBB52 : 0x6A4E3B);
                    for (int fz : new int[]{-1, 1}) {
                        voxBox(glow, top.add(i * 0.20, 14 * PX, fz * 2.8 * PX),
                            1.8 * PX, 1.8 * PX, 0.9 * PX, TEX_WHITE, rgba(light, 0.96), true);
                    }
                }
                // Animated vertical brass screw + heavy riveted steel stamping ram + side brass flywheel!
                double pressPulse = v.pressByCore.getOrDefault(pos, v.pressSlam);
                double t = Math.clamp((1.0 - pressPulse) + (now - Math.floor(now)) / 9.0, 0, 1);
                double fall = t < 0.30 ? Math.pow(t / 0.30, 2) : 1.0 - smooth((t - 0.34) / 0.66);
                double wheelSpin = now * (0.04 + pressPulse * 0.48);
                Vec3 fwC = top.add(0.49, 10.5 * PX, 0);
                Vec3 fwU = new Vec3(0, Math.cos(wheelSpin), Math.sin(wheelSpin));
                Vec3 fwV = new Vec3(0, -Math.sin(wheelSpin), Math.cos(wheelSpin));
                voxBoxBasis(solid, fwC, new Vec3(1, 0, 0), fwU, fwV, 1.4 * PX, 5.4 * PX, 1.4 * PX, TEX_BRASS, white, false);
                voxBoxBasis(solid, fwC, new Vec3(1, 0, 0), fwU, fwV, 1.4 * PX, 1.4 * PX, 5.4 * PX, TEX_BRASS, white, false);
                Vec3 head = top.add(0, (8.2 * PX) - 0.34 * fall, 0);
                voxBox(solid, head.add(0, 4.0 * PX, 0), 2.8 * PX, 8.0 * PX, 2.8 * PX, TEX_BRASS, white, false);
                voxBox(solid, head, 9.0 * PX, 3.4 * PX, 7.0 * PX, TEX_IRON, white, false);
                voxBox(solid, head.add(0, -2.0 * PX, 0), 9.4 * PX, 1.2 * PX, 7.4 * PX, TEX_BRASS, white, false);
                // Dark-iron stamping die + 4 crisp Minecraft voxel tablet cubes (NO smooth disc!)
                voxBox(solid, top.add(0, 0.6 * PX, 0), 8.6 * PX, 1.2 * PX, 6.4 * PX, TEX_IRON, white, false);
                if (fill > 0.02 || t < 0.45) {
                    double pillH = Math.max(0.6 * PX, (1.4 - 0.6 * fall) * PX);
                    for (double tx : new double[]{-2.1 * PX, 2.1 * PX}) {
                        for (double tz : new double[]{-1.2 * PX, 1.2 * PX}) {
                            voxBox(solid, top.add(tx, 1.2 * PX + pillH * 0.5, tz),
                                2.1 * PX, pillH, 2.1 * PX, TEX_CRYSTAL, rgba(color, 1.0), false);
                        }
                    }
                }
                if (t > 0.28 && t < 0.56) {
                    for (int j = 0; j < 8; j++) {
                        double ang = j * (Math.PI * 0.25);
                        Vec3 p = top.add(Math.cos(ang) * (0.20 + (t - 0.28) * 1.2), 0.12, Math.sin(ang) * (0.20 + (t - 0.28) * 1.2));
                        voxBox(glow, p, 1.2 * PX, 1.2 * PX, 1.2 * PX, TEX_WHITE, rgba(0xFFD25A, 0.95), true);
                    }
                }
            }
        }
    }

    static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Voxel copper/iron debris burst + fiery spark cubes + soft radial smoke on overpressure explosion! */
    static void rupture(List<Face> mist, List<Face> light, Vec3 eye, Vec3 base, double t, boolean heavy) {
        if (t < 0 || t >= 40 || base.distanceToSqr(eye) > 48 * 48) return;
        double scale = heavy ? 1.32 : 0.76;
        double flash = Math.max(0, 1.0 - t / 7.0);
        if (flash > 0) puff(mist, eye, base.add(0, 0.64, 0), 2.6 * scale, 2.1 * scale, 0xFFD69A, flash * 0.81);
        int pieces = heavy ? 12 : 8;
        int white = rgba(0xFFFFFF, 0.96);
        for (int i = 0; i < pieces; i++) {
            double a = 2.399963 * i, age = t - (i % 3) * 0.65;
            if (age < 0) continue;
            double d = 0.24 + age * (0.16 + 0.032 * (i % 5)) * scale;
            double h = 0.38 + (0.28 + 0.047 * (i % 6)) * age - 0.022 * age * age;
            if (h >= 0) {
                Vec3 p = base.add(d * Math.cos(a), h, d * Math.sin(a));
                int dTex = i % 3 == 0 ? TEX_COPPER : (i % 3 == 1 ? TEX_IRON : TEX_BRASS);
                voxBox(mist, p, 0.18 * scale, 0.18 * scale, 0.18 * scale, dTex, white, false);
                voxBox(light, p.add(-0.22 * Math.cos(a), -0.06, -0.22 * Math.sin(a)),
                    0.10 * scale, 0.10 * scale, 0.10 * scale, TEX_WHITE, rgba(0xFFAE46, Math.max(0, 1.0 - age / 20.0)), true);
            }
            double q = age / 40.0;
            Vec3 smoke = base.add(scale * (0.42 + 0.11 * age) * Math.cos(a), 0.29 + 0.141 * age + 0.37 * (i % 4), scale * (0.42 + 0.11 * age) * Math.sin(a));
            puff(mist, eye, smoke, scale * (0.8 + q * 1.63), scale * (0.8 + q * 2.35),
                lerpRgb(heavy ? 0xFF932D : 0xF7E6BD, heavy ? 0x3C3536 : 0xB1B5B6, (float) Math.min(1, q * 4)),
                0.58 * Math.sin(Math.PI * Math.sqrt(q)) * (1.0 - smooth((t - 31) / 9.0)));
        }
    }

    /** 100% Minecraft-Voxel Chamfered Brass Barometer with crisp 16x16 pixel-art dial & chunky voxel needle! */
    static boolean running(BrewWire.StillFrame f){
        return f.active()&&f.progress()<1&&f.temp()>=.30f&&f.fuelRatio()>0&&f.waterLevel()>0;
    }
    static void drive(BrewSteamState.StillView v){
        double rpm=running(v.frame)?.105+.12*v.smoothTemp:0;
        v.speed+=(rpm-v.speed)*.18;
        v.orbit=(v.orbit+v.speed+v.stirPulse*.34)%(2*Math.PI);
        v.prevAngle=v.valveAngle;
        var world=Minecraft.getInstance()==null?null:Minecraft.getInstance().level;
        double held=world==null?Double.NaN:WorkerMotion.wheel(v.frame.valvePos(),world.getGameTime(),Double.NaN);
        if(Double.isFinite(held)){v.valveAngle=(float)held;v.angular=0;return;}
        v.angular=(v.angular+((v.frame.valveOpen()?(float)Math.PI:0f)-v.valveAngle)*.19f)*.63f;
        v.valveAngle+=v.angular;
    }
    record Mount(BlockPos block,Direction dir){}
    static Mount mount(BrewWire.StillFrame f,java.util.function.Predicate<BlockPos> clear){
        Direction front=Direction.from3DDataValue(Math.clamp(f.frontFace(),2,5));
        BlockPos target=f.hasPhysicalValve()&&f.valvePos()!=null?f.valvePos().relative(front.getOpposite()).above():f.anchor().above();
        var seats=new ArrayList<>(f.shell());
        seats.addAll(f.vats());
        Mount best=null;
        double cost=Double.MAX_VALUE;
        for(var dir:new Direction[]{front,front.getClockWise(),front.getCounterClockWise(),front.getOpposite()}){
            for(var p:seats){
                double score=p.distSqr(target)+(dir!=front?40:0)+(f.vats().contains(p)?6:0);
                if(score>=cost||p.equals(f.valvePos())&&!f.hasPhysicalValve()&&dir==front)continue;
                var out=p.relative(dir);
                if(out.equals(f.valvePos())||!clear.test(out))continue;
                best=new Mount(p,dir);cost=score;
            }
        }
        return best;
    }
    static double deploy(BrewSteamState.StillView v,double now){
        double k=Math.clamp((now-v.installedAt)/14.,0,1);
        return k*k*(3-2*k);
    }
    private static final Identifier PRESSURE_SCALE=Identifier.fromNamespaceAndPath("copimine","textures/brew/pressure_scale.png");
    static int dialFrame(float pressure){return Math.clamp(Math.round(63*Math.clamp(pressure,0f,1f)),0,63);}
    static void drawVoxelBarometer(SubmitNodeCollector collector,List<Face> solid, Vec3 eye, Vec3 p, Vec3 n, BrewSteamState.StillView v, double gs,float reading) {
        // R107: full 3D orientation supporting side AND top-of-casing mounted barometers!
        final Vec3 r=Math.abs(n.y)>0.5?new Vec3(1,0,0):new Vec3(n.z,0,-n.x);
        final Vec3 u=Math.abs(n.y)>0.5?new Vec3(0,0,-Math.signum(n.y)):new Vec3(0,1,0);
        final int w=rgba(0xffffff,1);double k=gs;
        // Stationary square flange, short visibly joined copper neck and a compact chamfered bezel.
        voxBoxBasis(solid,p.subtract(n.scale(.113*k)),r,u,n,.60*k,.60*k,.23*k,TEX_IRON,w,false);
        voxBoxBasis(solid,p.subtract(n.scale(.045*k)),r,u,n,.53*k,.53*k,.14*k,TEX_COPPER,w,false);
        voxBoxBasis(solid,p.add(n.scale(.032*k)),r,u,n,.79*k,.69*k,.155*k,TEX_BRASS,w,false);
        voxBoxBasis(solid,p.add(n.scale(.032*k)),r,u,n,.69*k,.79*k,.155*k,TEX_BRASS,w,false);
        // Authoritative 64-position textured front: one opaque, depth-tested surface containing BOTH
        // enamel scale and pointer. Never let a translucent effect batch cover the markings or hub.
        final Vec3 f=p.add(n.scale(.123*k));final double h=.355*k;final int frame=dialFrame(reading);
        final float left=(32*(frame%8)+.5f)/256f,right=(32*(frame%8)+31.5f)/256f,top=(32*(frame/8)+.5f)/256f,base=(32*(frame/8)+31.5f)/256f;
        final Face plate=new Face(f.subtract(r.scale(h)).subtract(u.scale(h)),f.add(r.scale(h)).subtract(u.scale(h)),f.add(r.scale(h)).add(u.scale(h)),f.subtract(r.scale(h)).add(u.scale(h)),w,false,false,0,left,top,right,base);
        collector.submitCustomGeometry(new PoseStack(),RenderTypes.entitySolid(PRESSURE_SCALE),(pose,buf)->emitFace(pose,buf,eye,plate,0x00e000d0));
    }

    record Tap(float origin,boolean open,long since){}
    private final java.util.Map<Long,Tap> movingTaps=new java.util.HashMap<>();
    private static double phase(Tap t,double tick){double k=Math.clamp((tick-t.since)/7.,0.,1.);k=k*k*(3-2*k);return t.origin+( (t.open?1:0)-t.origin)*k;}
    private void drawFittings(SubmitNodeCollector out,List<Face> faces,List<Face> glow,BrewSteamState.StillView v,Vec3 eye,double now){
        var f=FactorySkin.panels.get(v.frame.anchor());if(f==null&&v.smokeRuns.isEmpty())return;int wh=rgba(0xffffff,1);var world=Minecraft.getInstance().level;
        // R107+R114: render ALL casing-mounted barometers (side walls AND top roof) + crisp glowing status LED pip!
        if(f!=null)for(var m:f.meters()){if(eye.distanceToSqr(Vec3.atCenterOf(m.backing()))>42*42)continue;
            var n=new Vec3(m.face().getStepX(),m.face().getStepY(),m.face().getStepZ());
            var center=Vec3.atCenterOf(m.backing()).add(n.scale(.535));
            drawVoxelBarometer(out,faces,eye,center,n,v,.92,m.level()/15f);
            if(glow!=null){
                Vec3 r=Math.abs(n.y)>0.5?new Vec3(1,0,0):new Vec3(n.z,0,-n.x);
                Vec3 u=Math.abs(n.y)>0.5?new Vec3(0,0,-Math.signum(n.y)):new Vec3(0,1,0);
                float reading=m.level()/15f;
                int pipRgb=m.mode()==1?0x4EE8FF:(reading>=0.80f?0xFF3A24:(reading>=0.60f?0xFFBE42:0x4BE88A));
                double pipAlpha=reading>=0.80f?(0.55+0.45*Math.sin(now*0.48)):0.92;
                voxBoxBasis(glow,center.add(u.scale(0.39)).add(n.scale(0.06)),r,u,n,1.8*PX,1.4*PX,1.4*PX,TEX_WHITE,rgba(pipRgb,pipAlpha),true);
            }}
        // R107+R114: refined industrial exhaust flue/chimney (7.6px duct + riveted collars + 4-post rain hood + spinning damper vane!)
        for(var run:v.smokeRuns){var cap=run.cap();if(eye.distanceToSqr(Vec3.atCenterOf(cap))>56*56)continue;var path=run.shaft();
            final double duct=7.6*PX, halfDuct=duct*0.5;
            for(int i=0;i<path.size();i++){var pos=path.get(i);var mid=Vec3.atCenterOf(pos);var prev=i>0?path.get(i-1):pos.below();var next=i+1<path.size()?path.get(i+1):cap;
                voxBox(faces,mid,duct,duct,duct,TEX_FLUE,wh,false);
                if(i==0){
                    // Flared dark-iron base mounting flange on boiler roof
                    voxBox(faces,mid.add(0,-.42,0),10.2*PX,2.0*PX,10.2*PX,TEX_IRON,wh,false);
                    voxBox(faces,mid.add(0,-.28,0),8.8*PX,1.3*PX,8.8*PX,TEX_BRASS,wh,false);
                }
                for(var adj:List.of(prev,next)){var axis=Vec3.atCenterOf(adj).subtract(mid);if(axis.lengthSqr()!=1)continue;
                    voxBeam(faces,mid.add(axis.scale(halfDuct)),mid.add(axis.scale(.50)),duct,TEX_FLUE,wh,false);
                    // Riveted steel band collar at every segment seam
                    Vec3 up=Math.abs(axis.y)>0.5?new Vec3(1,0,0):new Vec3(0,1,0);
                    Vec3 side=axis.cross(up).normalize();
                    voxBoxBasis(faces,mid.add(axis.scale(.44)),side,up,axis,8.8*PX,8.8*PX,1.5*PX,TEX_IRON,wh,false);
                }
            }
            // Industrial vented chimney cowl with open throat, 4 corner stanchions, spinning exhaust damper & stepped rain-hood!
            var capC=Vec3.atCenterOf(cap);
            voxBox(faces,capC.add(0,-.34,0),duct,5.2*PX,duct,TEX_FLUE,wh,false);
            voxBox(faces,capC.add(0,-.14,0),9.2*PX,1.8*PX,9.2*PX,TEX_IRON,wh,false);
            var throat=capC.add(0,.02,0);
            for(int sign:new int[]{-1,1}){
                voxBox(faces,throat.add(sign*3.1*PX,0,0),1.4*PX,2.8*PX,7.6*PX,TEX_FLUE,wh,false);
                voxBox(faces,throat.add(0,0,sign*3.1*PX),4.8*PX,2.8*PX,1.4*PX,TEX_FLUE,wh,false);
            }
            // Animated spinning brass/iron exhaust turbine vane inside the chimney vent gap!
            double vaneSpeed=(v.frame.active()||v.smoothTemp>0.22f)?(0.08+v.smoothTemp*0.24+v.smoothPressure*0.28):0.015;
            double vaneAng=now*vaneSpeed+(cap.getX()+cap.getZ());
            Vec3 vr=new Vec3(Math.cos(vaneAng),0,Math.sin(vaneAng)),vz=new Vec3(-Math.sin(vaneAng),0,Math.cos(vaneAng)),vy=new Vec3(0,1,0);
            voxBoxBasis(faces,capC.add(0,.20,0),vr,vy,vz,6.4*PX,1.4*PX,1.4*PX,TEX_BRASS,wh,false);
            voxBoxBasis(faces,capC.add(0,.20,0),vr,vy,vz,1.4*PX,1.4*PX,6.4*PX,TEX_IRON,wh,false);
            // 4 corner cast-iron stanchions supporting rain hood with open exhaust vent gap
            for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
                voxBox(faces,capC.add(sx*3.6*PX,.22,sz*3.6*PX),1.3*PX,4.6*PX,1.3*PX,TEX_IRON,wh,false);
            }
            // Stepped industrial rain-hood canopy + riveted crown
            voxBox(faces,capC.add(0,.39,0),11.2*PX,1.5*PX,11.2*PX,TEX_IRON,wh,false);
            voxBox(faces,capC.add(0,.47,0),7.6*PX,1.3*PX,7.6*PX,TEX_RIVET,wh,false);
        }
        // R107+R114: custom industrial pipe shutoff valves (bolted brass/iron housing + rotating T-handle + glowing flow jewel!)
        if(f!=null)for(var g:f.gates()){if(eye.distanceToSqr(Vec3.atCenterOf(g.pos()))>42*42)continue;
            long key=g.pos().asLong(),time=world==null?0L:world.getGameTime();if(movingTaps.size()>1024)movingTaps.clear();
            var tap=movingTaps.get(key);if(tap==null)tap=new Tap(g.open()?1:0,g.open(),time-8);
            else if(tap.open()!=g.open())tap=new Tap((float)phase(tap,time),g.open(),time);movingTaps.put(key,tap);
            double frac=phase(tap,time);
            double angle=frac*Math.PI*.5;
            int handleTint=g.open()?rgba(0x4BD98E,1):rgba(0xD94B43,1);
            int jewelCol=g.open()?0x4BFF9A:0xFF4238;
            int handleTex=g.open()?TEX_OXIDIZED:TEX_VALVE;
            if(g.receiver()>=128){
                var p=Vec3.atCenterOf(g.pos());var axis=Vec3.atCenterOf(g.cut()).subtract(p);if(axis.lengthSqr()!=1)continue;
                var up=Math.abs(axis.y)>.5?new Vec3(1,0,0):new Vec3(0,1,0);var side=axis.cross(up).normalize();
                var center=p.add(axis.scale(.20));
                // Compact bolted valve chamber snugly fitted to the 3.5px copper pipe
                voxBoxBasis(faces,center,side,up,axis,4.8*PX,4.8*PX,5.2*PX,TEX_IRON,wh,false);
                voxBoxBasis(faces,center,side,up,axis,4.2*PX,4.2*PX,5.8*PX,TEX_BRASS,wh,false);
                for(double d:new double[]{-.185,.185})voxBoxBasis(faces,center.add(axis.scale(d)),side,up,axis,5.4*PX,5.4*PX,1.1*PX,TEX_RIVET,wh,false);
                // Brass gland bonnet & spindle
                voxBoxBasis(faces,center.add(up.scale(3.0*PX)),side,axis,up,2.6*PX,2.6*PX,2.4*PX,TEX_BRASS,wh,false);
                voxBoxBasis(faces,center.add(up.scale(4.6*PX)),side,axis,up,1.5*PX,1.5*PX,2.2*PX,TEX_IRON,wh,false);
                var spindle=center.add(up.scale(5.4*PX));
                // Smoothly rotating custom T-handle: parallel = OPEN (emerald), perpendicular = CLOSED (crimson-iron)!
                var swing=side.scale(Math.cos(angle)).add(axis.scale(Math.sin(angle)));
                var gripA=spindle.subtract(swing.scale(4.2*PX));
                var gripB=spindle.add(swing.scale(4.8*PX));
                voxBeam(faces,gripA,gripB,1.35*PX,TEX_IRON,wh,false);
                voxBeam(faces,spindle.subtract(swing.scale(4.4*PX)),spindle.subtract(swing.scale(1.6*PX)),1.65*PX,handleTex,handleTint,false);
                voxBeam(faces,spindle.add(swing.scale(1.6*PX)),spindle.add(swing.scale(5.0*PX)),1.65*PX,handleTex,handleTint,false);
                voxBox(faces,spindle.add(up.scale(.7*PX)),1.9*PX,1.4*PX,1.9*PX,TEX_BRASS,wh,false);
                if(glow!=null)voxBox(glow,spindle.add(up.scale(1.5*PX)),1.2*PX,0.8*PX,1.2*PX,TEX_WHITE,rgba(jewelCol,0.95),true);
                continue;
            }
            // Casing / module-side custom rotary shutoff cock (replaces vanilla lever cleanly!)
            Vec3 n=new Vec3(g.pos().getX()-g.cut().getX(),g.pos().getY()-g.cut().getY(),g.pos().getZ()-g.cut().getZ());if(n.lengthSqr()!=1)continue;
            var base=Vec3.atCenterOf(g.cut()).add(n.scale(.515));
            var side=n.cross(Math.abs(n.y)>.5?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
            var up=n.cross(side).normalize();
            var center=base.add(n.scale(.32));
            voxBoxBasis(faces,base.add(n.scale(.06)),side,up,n,5.6*PX,5.6*PX,1.6*PX,TEX_IRON,wh,false);
            voxBoxBasis(faces,base.add(n.scale(.14)),side,up,n,3.8*PX,3.8*PX,2.0*PX,TEX_BRASS,wh,false);
            voxBeam(faces,base.add(n.scale(.16)),center,1.8*PX,TEX_IRON,wh,false);
            var hAxis=side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            voxBeam(faces,center.subtract(hAxis.scale(4.4*PX)),center.add(hAxis.scale(4.8*PX)),1.5*PX,TEX_IRON,wh,false);
            voxBeam(faces,center.subtract(hAxis.scale(4.6*PX)),center.subtract(hAxis.scale(1.6*PX)),1.8*PX,handleTex,handleTint,false);
            voxBeam(faces,center.add(hAxis.scale(1.6*PX)),center.add(hAxis.scale(5.0*PX)),1.8*PX,handleTex,handleTint,false);
            voxBox(faces,center.add(n.scale(.7*PX)),2.1*PX,2.1*PX,1.5*PX,TEX_BRASS,wh,false);
            if(glow!=null)voxBoxBasis(glow,center.add(n.scale(1.6*PX)),side,up,n,1.2*PX,1.2*PX,0.8*PX,TEX_WHITE,rgba(jewelCol,0.95),true);
        }
    }
    private void draw(SubmitNodeCollector out, Vec3 eye, double now) {
        if (BrewSteamState.STILLS.isEmpty() && BrewSteamState.ROOMS.isEmpty() && BrewSteamState.BURSTS.isEmpty() && (BrewAirView.current()==null||BrewAirView.current().marks().isEmpty())) return;
        var emFaces = new ArrayList<Face>(900);
        var trFaces = new ArrayList<Face>(700);
        Vec3 xAxis = new Vec3(1, 0, 0), zAxis = new Vec3(0, 0, 1);

        // 1. Render every active still
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            var f = sv.frame;
            if (eye.distanceToSqr(Vec3.atCenterOf(f.anchor())) > 42*42) {
                // A long builder-designed line can be in view while its vat is outside the detailed range.
                sockets(trFaces,sv,eye);casing(trFaces,emFaces,sv,eye,now);drawFittings(out,trFaces,emFaces,sv,eye,now);if(f.valvePos()!=null && eye.distanceToSqr(Vec3.atCenterOf(f.valvePos()))<64*64)handwheel(trFaces,emFaces,sv,eye,now);
                continue;
            }
            var world = Minecraft.getInstance().level;
            if (world == null) return;

            double shake = sv.smoothPressure > 0.65f
                ? (sv.smoothPressure - 0.65f) * 0.04 * Math.sin(now * 2.1 + f.anchor().hashCode())
                : 0.0;
            int brewRgb = liveBrewRgb(sv);
            int foamRgb = lerpRgb(brewRgb, 0xFFFFFF, 0.64f);
            int warnRgb = sv.smoothPressure > 0.85f ? 0xFF3A1A : 0xFFA524;

            // (a) Unified merged pixel-textured boiling liquid surface across all filled cauldrons!
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            int minY = Integer.MAX_VALUE;
            int deepest = -1;
            BlockPos wet = f.anchor();
            int loadedVats = 0;

            for (BlockPos v : f.vats()) {
                int local = BrewGraph.waterLevel(world.getBlockState(v));
                if (local > deepest) { wet = v; deepest = local; }
                if (local > 0 && (f.ingredients()>0||sv.smoothTemp>.12||f.active())) {
                    minX = Math.min(minX, v.getX()); maxX = Math.max(maxX, v.getX());
                    minZ = Math.min(minZ, v.getZ()); maxZ = Math.max(maxZ, v.getZ());
                    minY = Math.min(minY, v.getY());
                    Vec3 center = new Vec3(v.getX() + 0.5 + shake * 0.4, v.getY() + liquidHeight(local) + 0.022, v.getZ() + 0.5);
                    if (f.active() && eye.distanceToSqr(center) < 144) {
                        timing(emFaces, Vec3.atCenterOf(v).add(0, 0.525, 0), xAxis, zAxis, sv, now);
                    }
                    drawLiquidPool(trFaces,center,.775,.775,brewRgb,now+v.getX()*1.7+v.getZ(),sv.smoothTemp);
                    // Chunky voxel pixel foam squares near vat rim
                    for (int fi = 0; fi < 4; fi++) {
                        double fx = ((fi % 2) * 2 - 1) * 0.24;
                        double fz = ((fi / 2) * 2 - 1) * 0.24;
                        double fy = Math.sin(now * 0.24 + fi * 1.7 + v.getX()) * 0.010;
                        voxBox(trFaces, center.add(fx, 0.015 + fy, fz), 2.2 * PX, 0.6 * PX, 2.2 * PX, TEX_LIQUID, rgba(foamRgb, 0.86), false);
                    }
                    // Popping voxel pixel bubbles
                    int bubCount = 2 + Math.round(sv.smoothTemp * 3);
                    for (int b = 0; b < bubCount; b++) {
                        double phase = (now * (0.067 + b * 0.009) + b * 2.1 + Math.abs(v.getX())) % 1.0;
                        double ba = b * (Math.PI * 2 / bubCount) + now * 0.05;
                        double br = 0.11 + (b % 2) * 0.14;
                        double by = Math.sin(phase * Math.PI) * (0.05 + sv.smoothTemp * 0.08);
                        double bs = (1.1 + 0.5 * (b % 2)) * PX * Math.sin(phase * Math.PI);
                        if (bs > 0.01) {
                            voxBox(emFaces, center.add(Math.cos(ba) * br, by + 0.02, Math.sin(ba) * br),
                                bs, bs, bs, TEX_WHITE, rgba(foamRgb, 0.78 * Math.sin(phase * Math.PI)), true);
                        }
                    }
                    // Dissolving orbiting voxel ingredient chunks (shrink gracefully as progress -> 100%!)
                    int ingCount = loadedVats++ < f.portions() ? Math.min(6, f.ingredients()) : 0;
                    double dissolve = Math.clamp(1.0 - sv.smoothProgress * 0.82, 0.22, 1.0);
                    for (int k = 0; k < ingCount; k++) {
                        double ia = sv.orbit + (now - Math.floor(now)) * (0.07 + sv.stirPulse * 0.34)
                            + k * (Math.PI * 2 / Math.max(1, ingCount)) + v.getZ();
                        double ir = (0.17 + (k % 2) * 0.08) * dissolve;
                        double bob = Math.sin(now * 0.22 + k * 1.6) * 0.018;
                        Vec3 ip = center.add(Math.cos(ia) * ir, 0.018 + bob, Math.sin(ia) * ir);
                        if(k<f.ingredientModels().size()&&ip.distanceToSqr(eye)<196){
                            var type=net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(f.ingredientModels().get(k));
                            if(type!=null&&type!=net.minecraft.world.item.Items.AIR){
                                var pose=new PoseStack();
                                pose.translate(ip.x-eye.x,ip.y+.032-eye.y,ip.z-eye.z);
                                pose.mulPose(new org.joml.Matrix4f().rotateY((float)ia).rotateX((float)(1.14+.26*Math.cos(now*.12+k))));
                                float size=(float)(.22*dissolve);
                                pose.scale(size,size,size);
                                var model=new net.minecraft.client.renderer.item.ItemStackRenderState();
                                Minecraft.getInstance().getItemModelResolver().updateForTopItem(model,new net.minecraft.world.item.ItemStack(type),
                                    net.minecraft.world.item.ItemDisplayContext.GROUND,world,null,k);
                                if(!model.isEmpty()){
                                    int blockLight=Math.max(world.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,v),sv.smoothTemp>0.25f?8:0);
                                    int skyLight=world.getBrightness(net.minecraft.world.level.LightLayer.SKY,v);
                                    model.submit(pose,out,net.minecraft.util.LightCoordsUtil.pack(blockLight,skyLight),OverlayTexture.NO_OVERLAY,0);
                                    continue;
                                }
                            }
                        }
                        int dotCol = lerpRgb(brewRgb, 0xFFE6A8, (k % 3) * 0.30f);
                        voxBox(trFaces, ip, 1.8 * PX * dissolve, 1.2 * PX * dissolve, 1.8 * PX * dissolve, TEX_HERB, rgba(dotCol, 0.96), false);
                    }
                }
                // Live warm under-glow beneath heated vat (scales with temp, cyan for soul fire!)
                if (sv.smoothTemp > 0.20f) {
                    int heatRgb = f.soulMode() ? 0x3AD7FF : (sv.smoothPressure > 0.85f ? 0xFF3E1C : 0xFF942E);
                    double glowA = Math.min(0.46, (sv.smoothTemp - 0.16f) * 0.44) * (0.78 + 0.22 * Math.sin(now * 0.24 + v.getX()));
                    voxBox(emFaces, new Vec3(v.getX() + 0.5, v.getY() + 0.02, v.getZ() + 0.5),
                        0.84, 0.6 * PX, 0.84, TEX_WHITE, rgba(heatRgb, glowA), true);
                }
                // High-pressure danger corner pulses around cauldron lip
                if (sv.smoothPressure >= 0.74f) {
                    double hp = (sv.smoothPressure - 0.74f) / 0.26f;
                    double pulse = 0.55 + 0.45 * Math.sin(now * 0.142);
                    voxBox(emFaces, new Vec3(v.getX() + 0.5, v.getY() + 1.01, v.getZ() + 0.5),
                        0.96, 1.0 * PX, 0.96, TEX_WHITE, rgba(warnRgb, hp * 0.42 * pulse), true);
                }
            }

            double liqH = liquidHeight(Math.max(0, deepest));
            // (b) Manual Minecraft-voxel wooden stirring ladle on any rig WITHOUT an expensive Auto-Stirrer!
            if (deepest > 0 && sv.stirPulse > 0.02f && !f.hasAutoMixer()) {
                double cxL=wet.getX()+.5,czL=wet.getZ()+.5,vyL=wet.getY();
                double ang = (1.0 - sv.stirPulse + 0.025 * (now - Math.floor(now))) * Math.PI * 5.0;
                double reach = (f.vats().size() > 1 ? 0.34 : 0.20) * Math.min(1f, sv.stirPulse * 2.5f);
                Vec3 tip = new Vec3(cxL + Math.cos(ang) * reach, vyL + liqH - 0.03, czL + Math.sin(ang) * reach);
                Vec3 topH = new Vec3(cxL - Math.cos(ang) * 0.24, vyL + liqH + 0.84, czL - Math.sin(ang) * 0.24);
                double alpha = Math.min(1.0, sv.stirPulse * 2.5);
                voxBeam(trFaces, tip, topH, 1.8 * PX, TEX_WOOD, rgba(0xFFFFFF, alpha), false);
                voxBox(trFaces, tip.add(0, 0.02, 0), 4.6 * PX, 2.4 * PX, 1.6 * PX, TEX_WOOD, rgba(0xFFFFFF, alpha), false);
            }

            // (c) Voxel ingredient drop tumbling arc into cauldron!
            if (sv.dropPulse > 0.02f) {
                BlockPos a = wet;
                double t = Math.min(1, 1 - sv.dropPulse + (now - Math.floor(now)) * 0.05);
                Vec3 center = new Vec3(a.getX() + 0.5, a.getY() + liqH + 0.03, a.getZ() + 0.5);
                if (t < 0.58) {
                    double u = t / 0.58;
                    Vec3 p = center.add(0.32 * (1 - u), 0.88 * (1 - u * u), 0.16 * (1 - u));
                    voxBox(trFaces, p, 2.2 * PX, 2.2 * PX, 2.2 * PX, TEX_HERB, rgba(sv.dropTint, 1.0), false);
                } else {
                    double u = (t - 0.58) / 0.42;
                    for (int j = 0; j < 6; j++) {
                        double ja = j * (Math.PI / 3.0);
                        Vec3 p = center.add(Math.cos(ja) * u * 0.34, 0.95 * u * (1 - u), Math.sin(ja) * u * 0.34);
                        voxBox(emFaces, p, 1.4 * PX, 1.4 * PX, 1.4 * PX, TEX_WHITE, rgba(brewRgb, 1 - u), true);
                    }
                }
            }

            plumbing(trFaces, emFaces, sv, eye, now);
            stitchStation(trFaces, emFaces, sv, eye, now);

            // Only a player-installed item-frame clock is a gauge; no phantom dial on an unmarked wall.
            drawFittings(out,trFaces,emFaces,sv,eye,now);
            module(trFaces, emFaces, sv, eye, now);
        }

        // 2. Room ceiling steam clouds (color-tinted!) + blocky pixel-art wall soot/condensation stains!
        for (var rv : BrewSteamState.ROOMS.values()) {
            var rf = rv.frame;
            double dens = rv.smoothDensity;
            int roomSteamRgb = lerpRgb(0xDCEBF5, rf.mixTint() & 0xFFFFFF, (float) Math.clamp(0.32 + dens * 0.52, 0, 0.86));
            if (dens > 0.025) {
                int count = Math.min(36, (int) (8 + dens * 28));
                for (int j = 0; j < count; j++) {
                    double a = now * 0.014 + j * 2.39996;
                    double x = rf.minX() + 0.5 + (rf.maxX() - rf.minX()) * (0.5 + 0.45 * Math.sin(a * 0.79 + j));
                    double z = rf.minZ() + 0.5 + (rf.maxZ() - rf.minZ()) * (0.5 + 0.45 * Math.cos(a + j * 0.32));
                    double y = rf.ceilingY() - 0.28 - (rf.ceilingY() - rf.minY()) * dens * (0.32 + 0.27 * Math.sin(a * 1.6));
                    Vec3 at = new Vec3(x, y, z);
                    if (eye.distanceToSqr(at) < 30 * 30) {
                        double curl = now * 0.044 + j;
                        double amp = (0.78 + 0.22 * Math.sin(curl)) * 0.21 * dens;
                        puff(trFaces, eye, at, 1.7 + 0.51 * (j % 3), 0.82 + 0.26 * (j % 4), roomSteamRgb, amp);
                    }
                }
            }
            for (int i = 0; BrewAirView.current()==null && i < rf.residues().size(); i++) {
                BlockPos rp = rf.residues().get(i);
                Direction face = Direction.from3DDataValue(i < rf.residueFaces().size() ? rf.residueFaces().get(i) : 0);
                Vec3 center = Vec3.atCenterOf(rp).add(face.getStepX() * 0.512, face.getStepY() * 0.512, face.getStepZ() * 0.512);
                Vec3 n = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
                Vec3 ref = Math.abs(n.y) > 0.9 ? xAxis : new Vec3(0, 1, 0);
                Vec3 u = n.cross(ref).normalize().scale(0.42);
                Vec3 vv = n.cross(u).normalize().scale(0.42);
                int sootRgb = lerpRgb(0x6E7866, rf.mixTint() & 0xFFFFFF, 0.30f);
                quadTex(trFaces, center.subtract(u).subtract(vv), center.add(u).subtract(vv),
                    center.add(u).add(vv), center.subtract(u).add(vv), rgba(sootRgb, 0.65), false, TEX_SOOT, 0, 0, 1, 1);
            }
        }

        // Visible air volumes: three wisps per actually visible polluted cell (never a black HUD overlay).
        var ve=BrewAirView.current();if(ve!=null)for(var particle:ve.puffs()){double d=Byte.toUnsignedInt(particle.level())/100.;if(d<.045)continue;
           var cp=BlockPos.of(particle.pos());double salt=(cp.asLong()&1023)*.035+now*.023;
           for(int i=0;i<3;i++){double a=salt+2.094*i;var ctr=Vec3.atCenterOf(cp).add(1.05*Math.cos(a),.25+.52*Math.sin(a*.84),1.04*Math.sin(a));
               if(eye.distanceToSqr(ctr)<1.70||!Minecraft.getInstance().level.getBlockState(BlockPos.containing(ctr)).getCollisionShape(Minecraft.getInstance().level,BlockPos.containing(ctr)).isEmpty())continue;
               puff(trFaces,eye,ctr,1.08+1.9*d,.68+1.26*d,i==0?0x615e58:0x867c70,(.10+.39*d)*(.85+.15*Math.sin(a)));}}
        // Graded soot is attached to the outward face on the original full block. Keep its silhouette and lighting.
        var airFrame=BrewAirView.current();
        if(airFrame!=null&&Minecraft.getInstance().level!=null)for(var mark:airFrame.marks()){
            BlockPos bp=BlockPos.of(mark.pos());var client=Minecraft.getInstance().level;var state=client.getBlockState(bp);
            if(!state.isSolidRender()||net.minecraft.core.registries.BuiltInRegistries.BLOCK.getId(state.getBlock())!=mark.block())continue;
            Direction face=Direction.from3DDataValue(mark.face());Vec3 normal=new Vec3(face.getStepX(),face.getStepY(),face.getStepZ());
            Vec3 center=Vec3.atCenterOf(bp).add(normal.scale(.504));Vec3 basis=face.getStepY()!=0?new Vec3(1,0,0):new Vec3(0,1,0);
            Vec3 u=normal.cross(basis).normalize(),v=normal.cross(u).normalize();long seed=bp.asLong()^(mark.face()*928L);
            if((Long.bitCount(seed)&1)!=0){var swap=u;u=v;v=swap.scale(-1);}
            double size=.35+.021*mark.layer();u=u.scale(size);v=v.scale(size);
            double alpha=.43+.075*mark.layer();
            quadTex(trFaces,center.subtract(u).subtract(v),center.add(u).subtract(v),center.add(u).add(v),center.subtract(u).add(v),rgba(0x615c57,alpha),false,TEX_FILM,0,0,1,1);
        }

        // Thick pixel-art paddle, measured fluid arc and tip of pouring vessel: continuous solid geometry, not billboards.
        var world=Minecraft.getInstance()==null?null:Minecraft.getInstance().level;
        if(world!=null)for(var w:WorkerMotion.cues.values()){
            if(!(world.getEntity(w.entity()) instanceof net.minecraft.world.entity.animal.golem.CopperGolem g))continue;
            if(eye.distanceToSqr(g.position())>36*36)continue;
            double u=WorkerMotion.unit(w,now),reach=WorkerMotion.eased(u/.20)*WorkerMotion.eased((1-u)/.12);
            if(reach<=.01)continue;var at=Vec3.atCenterOf(w.station());
            var dir=new Vec3(at.x-g.getX(),0,at.z-g.getZ()).normalize();var side=new Vec3(-dir.z,0,dir.x);
            var grip=g.position().add(0,g.getBbHeight()*.75,0).add(dir.scale(.28)).add(side.scale(.12));
            if(w.action()==me.copimine.fabric.brew.BrewWork.STIR){
                double a=6.283*1.6*WorkerMotion.eased((u-.08)/.82);
                var edge=at.add(Math.cos(a)*.24,.25+Math.sin(2*a)*.045,Math.sin(a)*.24);
                var upper=grip.add(side.scale(.10*Math.sin(a))).add(0,.15+.11*Math.cos(a),0);
                var submerged=upper.lerp(edge,reach);voxBeam(trFaces,upper,submerged,.065,TEX_WOOD,rgba(0xb5895a,1),false);
                voxBox(trFaces,submerged,.13,.135,.09,TEX_WOOD,rgba(0xd0a47b,1),false);
            } else if((w.action()==me.copimine.fabric.brew.BrewWork.POUR||w.action()==me.copimine.fabric.brew.BrewWork.BOTTLE)&&u>.28&&u<.91){
                boolean fill=w.action()==me.copimine.fabric.brew.BrewWork.BOTTLE;
                Vec3 mouth=fill?at.add(dir.scale(-.48)).add(0,.20,0):grip.add(dir.scale(.21)).add(0,.18,0);
                Vec3 dest=fill?grip.add(0,-.17,0):at.add(dir.scale(-.16)).add(0,.16,0);
                var p0=mouth;double edge=WorkerMotion.eased((u-.28)/.12)*WorkerMotion.eased((.91-u)/.12);
                for(int i=1;i<=5;i++){double f=i/5.;var p1=mouth.lerp(dest,f).add(0,.16*Math.sin(Math.PI*f),0);voxBeam(trFaces,p0,p1,.042*edge,TEX_WHITE,rgba(w.tint(),.93),false);p0=p1;}
            } else if(w.action()==me.copimine.fabric.brew.BrewWork.PRESS){
                // R114: Forged iron/brass smithing mallet raised & slammed onto tablet press + golden spark burst!
                double lift=WorkerMotion.eased(u/.48),slam=WorkerMotion.eased((u-.50)/.14);
                Vec3 handleEnd=grip.add(dir.scale(.24+.14*slam)).add(0,.52*lift-.44*slam,0);
                Vec3 malletHead=handleEnd.add(dir.scale(.14)).add(0,.16-.22*slam,0);
                voxBeam(trFaces,grip,handleEnd,1.3*PX,TEX_WOOD,rgba(0xB88B58,1),false);
                voxBox(trFaces,malletHead,3.4*PX,2.8*PX,4.2*PX,TEX_IRON,rgba(0xFFFFFF,1),false);
                voxBox(trFaces,malletHead.add(0,-.04,0),3.6*PX,1.0*PX,4.4*PX,TEX_BRASS,rgba(0xFFFFFF,1),false);
                if(u>=.56&&u<=.76){
                    double sp=(u-.56)/.20;
                    for(int k=0;k<6;k++){
                        double ka=k*(Math.PI/3.0)+u*4.0;
                        voxBox(emFaces,at.add(Math.cos(ka)*(.12+sp*.34),.56+Math.sin(sp*Math.PI)*.22,Math.sin(ka)*(.12+sp*.34)),
                            1.1*PX,1.1*PX,1.1*PX,TEX_WHITE,rgba(0xFFD65E,1.0-sp),true);
                    }
                }
            } else if(w.action()==me.copimine.fabric.brew.BrewWork.SCRAPE){
                // R114: Copper crystal scraper blade gliding back-and-forth across powder tray with shimmer motes!
                double sweep=Math.sin(u*Math.PI*5.0);
                Vec3 bladeTip=at.add(side.scale(sweep*.26)).add(dir.scale(-.10)).add(0,.10,0);
                voxBeam(trFaces,grip,bladeTip,1.1*PX,TEX_WOOD,rgba(0xC09362,1),false);
                voxBox(trFaces,bladeTip,3.6*PX,.9*PX,2.2*PX,TEX_COPPER,rgba(0xFFFFFF,1),false);
                if(u>.18&&u<.86){
                    voxBox(emFaces,bladeTip.add(0,.08+Math.abs(sweep)*.08,0),1.2*PX,1.2*PX,1.2*PX,TEX_CRYSTAL,rgba(w.tint(),.88),true);
                }
            } else if(w.action()==me.copimine.fabric.brew.BrewWork.VALVE_OPEN&&u>.35&&u<.82){
                double pu=(u-.35)/.47;
                puff(trFaces,eye,at.add(dir.scale(-.35)).add(0,.15+pu*.55,0),.16+pu*.24,.16+pu*.24,0xDCEBF5,(1.0-pu)*.55);
            }
        }
        // 3. Bursts & 5-TNT overpressure rupture
        for (BrewSteamState.Burst b : BrewSteamState.BURSTS) {
            double t = now - b.bornTick();
            Vec3 anchor = Vec3.atCenterOf(b.pos());
            if (b.kind() == BrewWire.EV_PLUME_FAR && t >= 0 && t < 40 && eye.distanceToSqr(anchor) <= 72 * 72) {
                for (int i = 0; i < 14; i++) {
                    double h = (t + i * 2.8) * 0.16;
                    puff(trFaces, eye, anchor.add(0.20 * h + 0.3 * Math.sin(h), h, 0.23 * Math.cos(h * 0.8)),
                        0.54 + 0.15 * h, 0.78 + 0.17 * h, b.tint(), 0.46 * (1 - t / 40));
                }
            }
            if (b.kind() == BrewWire.EV_ROLL && t >= 0 && t < 16) {
                Vec3 p = anchor.add(0, -0.78 + t * 0.022, 0);
                voxBox(trFaces, p, 3.2 * PX, 1.8 * PX, 1.8 * PX, TEX_HERB, rgba(0xFFEBC8, 1 - t / 16), false);
            }
            if (b.kind() == BrewWire.EV_SCRAPE && t >= 0 && t < 10) {
                for (int j = 0; j < 7; j++) {
                    puff(trFaces, eye, anchor.add(0.034 * t * Math.cos(j), -0.27 + 0.092 * t - 0.007 * t * t, 0.034 * t * Math.sin(j)),
                        0.082, 0.06, b.tint(), 1 - t / 10);
                }
            }
            if (b.kind() != BrewWire.EV_DETONATE && b.kind() != BrewWire.EV_RUPTURE) continue;
            rupture(trFaces, emFaces, eye, anchor, t, b.kind() == BrewWire.EV_DETONATE);
        }

        // Batched GPU submit grouped by pixel-art texture ID (zero per-quad submit overhead!)
        submitBatched(out, eye, trFaces, false);
        submitBatched(out, eye, emFaces, true);
    }

    @SuppressWarnings("unchecked")
    private static void submitBatched(SubmitNodeCollector out, Vec3 eye, List<Face> faces, boolean emissive) {
        if (faces.isEmpty()) return;
        List<Face>[] buckets = new List[TEX_COUNT];
        for (Face f : faces) {
            int id = Math.clamp(f.texId(), 0, TEX_COUNT - 1);
            if (buckets[id] == null) buckets[id] = new ArrayList<>();
            buckets[id].add(f);
        }
        int light = emissive ? 0x00F000F0 : 0x00F000D0;
        for (int id = 0; id < TEX_COUNT; id++) {
            List<Face> list = buckets[id];
            if (list == null || list.isEmpty()) continue;
            var rt = emissive ? RenderTypes.entityTranslucentEmissive(TEXTURES[id]) : RenderTypes.entityTranslucent(TEXTURES[id]);
            out.submitCustomGeometry(new PoseStack(), rt, (pose, buf) -> {
                for (Face x : list) emitFace(pose, buf, eye, x, light);
            });
        }
    }

    private static void emitFace(PoseStack.Pose m, VertexConsumer b, Vec3 eye, Face x, int light) {
        Vec3 n = x.b.subtract(x.a).cross(x.c.subtract(x.a));
        if (n.lengthSqr() > 1e-8) n = n.normalize();
        else n = new Vec3(0, 1, 0);
        int edgeCol = x.soft ? (x.tint & 0xFFFFFF) : x.tint;
        vert(m, b, eye, x.a, n, x.tint,  x.u0, x.v1, light);
        vert(m, b, eye, x.b, n, edgeCol, x.u1, x.v1, light);
        vert(m, b, eye, x.c, n, edgeCol, x.u1, x.v0, light);
        vert(m, b, eye, x.d, n, x.tint,  x.u0, x.v0, light);
    }

    private static void vert(PoseStack.Pose m, VertexConsumer b, Vec3 eye, Vec3 p, Vec3 n, int c, float u, float v, int light) {
        b.addVertex(m, (float) (p.x - eye.x), (float) (p.y - eye.y), (float) (p.z - eye.z))
            .setColor(c).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light).setNormal(m, (float) n.x, (float) n.y, (float) n.z);
    }

    private static int lerpRgb(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return (Math.round(ar + (br - ar) * t) << 16)
            | (Math.round(ag + (bg - ag) * t) << 8)
            | Math.round(ab + (bb - ab) * t);
    }
}
