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
 * Rich diegetic 3D world rendering & shared-budget client particles for the vanilla brewing lab.
 * Zero texture replacements, zero blockstate edits, zero TPS impact.
 */
public final class BrewLabClient implements ClientModInitializer {
    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("copimine", "textures/effect/white.png");
    private static final int BUDGET_LOW = 60;
    private static final int BUDGET_HIGH = 180;
    private final Random rng = new Random();
    private long lastParticleTick = -1L;

    private record Face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int tint, boolean emissive,boolean soft) {}

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.RoomFrame.ID, (p, ctx) -> ctx.client().execute(() -> BrewSteamState.acceptRoom(p)));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.StillFrame.ID, (p, ctx) -> ctx.client().execute(() -> BrewSteamState.acceptStill(p)));
        ClientPlayNetworking.registerGlobalReceiver(BrewWire.EventFrame.ID, (p, ctx) -> ctx.client().execute(() -> {
            BrewSteamState.acceptEvent(p);
            spawnBurstParticles(p);
        }));
        ClientPlayConnectionEvents.JOIN.register((h, s, m) -> BrewSteamState.clear());
        ClientPlayConnectionEvents.DISCONNECT.register((h, m) -> BrewSteamState.clear());
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            var q = ctx.levelState();
            draw(ctx.submitNodeCollector(), q.cameraRenderState.pos, q.gameTime + q.worldPartialTicks);
        });
    }

    private void onClientTick(Minecraft m) {
        if (m == null || m.level == null) return;
        BrewSteamState.ensureWorld(m.level);
        long now = m.level.getGameTime();

        // Smoothly interpolate client animation channels & prune stale entries.
        BrewSteamState.ROOMS.entrySet().removeIf(e -> now - e.getValue().receivedTick > 180);
        for (BrewSteamState.RoomView rv : BrewSteamState.ROOMS.values()) {
            rv.smoothDensity += (rv.frame.density() - rv.smoothDensity) * 0.10f;
        }
        BrewSteamState.STILLS.entrySet().removeIf(e -> now - e.getValue().receivedTick > 160);
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            sv.smoothProgress=sv.smoothProgress>sv.frame.progress()?sv.frame.progress():
                sv.smoothProgress+(sv.frame.progress()-sv.smoothProgress)*.28f;
            sv.smoothPressure += (sv.frame.pressure() - sv.smoothPressure) * 0.16f;
            sv.smoothTemp += (sv.frame.temp() - sv.smoothTemp) * 0.12f;
            for(var r:sv.frame.receivers())sv.fills[r.kind()]+=(r.fill()-sv.fills[r.kind()])*.14f;
            float targetAngle = sv.frame.valveOpen() ? (float) Math.PI : 0f;
            sv.orbit=(sv.orbit+.07+sv.stirPulse*.34)%(2*Math.PI);
            sv.valveAngle += (targetAngle - sv.valveAngle) * 0.22f;
            sv.stirPulse = Math.max(0f, sv.stirPulse - 0.025f);
            sv.pressSlam = Math.max(0f, sv.pressSlam - 1f/9);
            sv.blastPulse = Math.max(0f, sv.blastPulse - 0.04f);
            sv.dropPulse = Math.max(0f, sv.dropPulse - 0.05f);
        }
        BrewSteamState.BURSTS.removeIf(b -> now - b.bornTick() > 40);

        if (now == lastParticleTick) return;
        lastParticleTick = now;

        int budget = m.options.particles().get().toString().equals("ALL") ? BUDGET_HIGH : BUDGET_LOW;
        int spent = 0;

        // Shared particle budget across ALL rooms and ALL stills (20 boilers stay smooth!).
        for (BrewSteamState.RoomView rv : BrewSteamState.ROOMS.values()) {
            var rf = rv.frame;
            if (rf.density() < 0.06f && rf.exhausts().isEmpty()) continue;
            // Exterior exhaust plumes (rooftop chimney / submerged bubbler)
            for (int i = 0; i < rf.exhausts().size() && spent < budget; i++) {
                BlockPos ex = rf.exhausts().get(i);
                byte kind = i < rf.exhaustTypes().size() ? rf.exhaustTypes().get(i) : 0;
                double cx = ex.getX() + 0.5, cy = ex.getY() + 0.5, cz = ex.getZ() + 0.5;
                if (kind == BrewGraph.EXHAUST_OUTDOOR && now % 3 == 0) {
                    m.level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, cx, cy + 0.1, cz,
                        (Math.sin(now * 0.07 + i) * 0.012), 0.065 + rf.density() * 0.03, (Math.cos(now * 0.06 + i) * 0.012));
                    spent++;
                } else if (kind == BrewGraph.EXHAUST_WATER && now % 2 == 0) {
                    m.level.addParticle(ParticleTypes.BUBBLE_POP, cx + (rng.nextDouble() - 0.5) * 0.5,
                        cy + 0.2, cz + (rng.nextDouble() - 0.5) * 0.5, 0, 0.06, 0);
                    m.level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT,0xff798558),cx,cy+.06,cz,.03,.035,0);
                    m.level.addParticle(ParticleTypes.SULFUR_BUBBLES, cx, cy + 0.1, cz, 0, 0.04, 0);
                    spent += 2;
                }
            }
            // Ambient ceiling vapor wisps proportional to room density
            int puffs = Math.min(4, Math.max(0, Math.round(rv.smoothDensity * 3.5f)));
            if (now % 3 == 0 && puffs > 0) {
                for (int k = 0; k < puffs && spent < budget; k++) {
                    double x = rf.minX() + rng.nextDouble() * Math.max(1, rf.maxX() - rf.minX() + 1);
                    double z = rf.minZ() + rng.nextDouble() * Math.max(1, rf.maxZ() - rf.minZ() + 1);
                    double y = rf.ceilingY() - 0.25 - rng.nextDouble() * (0.4 + rv.smoothDensity * 2.2);
                    if (rv.smoothDensity > 0.65f && k == 0) {
                        m.level.addParticle(ParticleTypes.NOXIOUS_GAS_CLOUD, x, y, z, 0.008, -0.006, 0.006);
                    } else {
                        m.level.addParticle(ParticleTypes.WHITE_SMOKE, x, y, z,
                            (rng.nextDouble() - 0.5) * 0.01, -0.005, (rng.nextDouble() - 0.5) * 0.01);
                    }
                    spent++;
                }
            }
        }

        // Still bubbles, valve leaks, oxidation wisps, overheat sparks & aging sparkles!
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            if (spent >= budget) break;
            var f = sv.frame;
            if (!f.active() && sv.smoothTemp < 0.25f && f.agingTier() == 0) continue;

            // Vat bubbling & steam
            if (f.waterLevel() > 0 && now % 3 == 0 && spent < budget) {
                BlockPos v = f.vats().get((int) (now % Math.max(1, f.vats().size())));
                int local=BrewGraph.waterLevel(m.level.getBlockState(v));
                if(local==0)continue;
                double topY = v.getY() + liquidHeight(local);
                double ox = (rng.nextDouble() - 0.5) * 0.55;
                double oz = (rng.nextDouble() - 0.5) * 0.55;
                m.level.addParticle(f.soulMode() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.BUBBLE_POP,
                    v.getX() + 0.5 + ox, topY + 0.03, v.getZ() + 0.5 + oz, 0, 0.04, 0);
                spent++;
                if (sv.smoothTemp > 0.45f && spent < budget) {
                    m.level.addParticle(ParticleTypes.WHITE_SMOKE,
                        v.getX() + 0.5 + ox * 0.7, topY + 0.14, v.getZ() + 0.5 + oz * 0.7, 0, 0.03 + sv.smoothTemp * 0.025, 0);
                    spent++;
                }
            }
            // Oxidized pipes leak gentle green-tinted steam wisps from joints!
            if (f.oxidation() > 0.25f && !f.joints().isEmpty() && now % 6 == 0 && spent < budget) {
                BlockPos j = f.joints().get((int) ((now / 6) % f.joints().size()));
                m.level.addParticle(ParticleTypes.WHITE_SMOKE, j.getX() + 0.5, j.getY() + 0.85, j.getZ() + 0.5,
                    (rng.nextDouble() - 0.5) * 0.02, 0.03, (rng.nextDouble() - 0.5) * 0.02);
                spent++;
            }
            // High-pressure (>75%) whistling black smoke & flying warning sparks!
            if (sv.smoothPressure >= 0.75f && f.valvePos() != null && now % 2 == 0 && spent < budget) {
                BlockPos vp = f.valvePos();
                m.level.addParticle(ParticleTypes.ELECTRIC_SPARK, vp.getX() + 0.5, vp.getY() + 0.75, vp.getZ() + 0.5,
                    (rng.nextDouble() - 0.5) * 0.12, 0.09, (rng.nextDouble() - 0.5) * 0.12);
                if (sv.smoothPressure >= 0.86f) {
                    m.level.addParticle(ParticleTypes.LARGE_SMOKE, vp.getX() + 0.5, vp.getY() + 0.9, vp.getZ() + 0.5, 0, 0.08, 0);
                }
                spent += 2;
            }
            // Barrel aging sparkle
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
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI * 0.25;
                    m.level.addParticle(ParticleTypes.BUBBLE_POP, x + Math.cos(a) * 0.28, y + 0.45, z + Math.sin(a) * 0.28, 0, 0.04, 0);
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

    private static void quad(List<Face> out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int col, boolean em) {
        if(!em){
            var n=b.subtract(a).cross(c.subtract(a)).normalize();
            double light=.55+.26*Math.abs(n.y)+.14*Math.abs(n.x*.85+n.z*.45);
            int hue=lerpRgb(0,col,(float)light);
            col=(col&0xff000000)|lerpRgb(hue,0xffecc8,(float)(.32*Math.pow(Math.max(0,n.x*.65+n.y*.74+n.z*.15),12)));
        }
        out.add(new Face(a, b, c, d, col, em,false));
    }

    private static Vec3 plane(Vec3 c, Vec3 right, Vec3 up, double ang, double rad) {
        return c.add(right.scale(Math.cos(ang) * rad)).add(up.scale(Math.sin(ang) * rad));
    }

    private static void disc(List<Face> out, Vec3 c, Vec3 right, Vec3 up, double r0, double r1, int segs, double spin, int col, boolean em) {
        for (int i = 0; i < segs; i++) {
            double a0 = spin + i * (Math.PI * 2 / segs);
            double a1 = spin + (i + 1) * (Math.PI * 2 / segs);
            quad(out, plane(c, right, up, a0, r0), plane(c, right, up, a1, r0),
                plane(c, right, up, a1, r1), plane(c, right, up, a0, r1), col, em);
        }
    }

    private static void tube(List<Face> out, Vec3 a, Vec3 b, double w0, double w1, int sides, int col, boolean em) {
        Vec3 diff = b.subtract(a);
        double len = diff.length();
        if (len < 0.005) return;
        Vec3 axis = diff.scale(1.0 / len);
        Vec3 ref = Math.abs(axis.y) > 0.92 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = axis.cross(ref).normalize();
        Vec3 up = axis.cross(right).normalize();
        for (int k = 0; k < sides; k++) {
            double t0 = k * (Math.PI * 2 / sides);
            double t1 = (k + 1) * (Math.PI * 2 / sides);
            quad(out, plane(a, right, up, t0, w0), plane(a, right, up, t1, w0),
                plane(b, right, up, t1, w1), plane(b, right, up, t0, w1), col, em);
        }
    }

    // Radial triangle fans with per-vertex alpha. The silhouette disappears continuously at the edge.
    static void puff(List<Face> out, Vec3 eye, Vec3 center,double width,double height,int tint,double alpha){
        Vec3 front=eye.subtract(center).normalize();
        Vec3 right=front.cross(Math.abs(front.y)>.94?new Vec3(1,0,0):new Vec3(0,1,0)).normalize().scale(width);
        Vec3 up=right.normalize().cross(front).scale(height);
        for(int i=0;i<9;i++){
            double a=i*Math.PI*2/9;
            out.add(new Face(center,plane(center,right,up,a,1),plane(center,right,up,a+Math.PI*2/9,1),center,rgba(tint,alpha),false,true));
        }
    }

    static void pool(List<Face> faces,Vec3 c,int tint,double time,double swirl,double radius){
        int steps=16;
        Vec3[] last=null;
        for(int band=0;band<=4;band++){
            double f=band*.25;
            Vec3[] row=new Vec3[steps];
            for(int j=0;j<steps;j++){
                double a=j*Math.PI*2/steps;
                double y=.008*Math.sin(a*3+time*.21)*f+.011*Math.sin(time*.32-a*2+f*7)*f
                    -.076*swirl*(1-f)*(1-f)+(band==4?.024:0);
                row[j]=c.add(Math.cos(a)*radius*f,y,Math.sin(a)*radius*f);
            }
            if(last!=null)for(int j=0;j<steps;j++){
                int k=(j+1)%steps;
                float gleam=(float)Math.pow(Math.max(0,Math.cos(j*Math.PI/4+band*1.35-time*.16)),6);
                int color=lerpRgb(lerpRgb(0x151323,tint,(float)(.54+.43*f)),0xfff6d1,gleam*.38f+(band==4?.22f:0));
                quad(faces,last[j],last[k],row[k],row[j],rgba(color,.90),false);
            }
            last=row;
        }
    }
    static void plumbing(List<Face> solid,List<Face> glow, BrewSteamState.StillView v,Vec3 eye,double now){
        var f=v.frame;
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        var activeEdges = v.flow.edges();
        boolean longCondenser = activeEdges.stream().filter(StillFlow.Edge::carries).count() >= 5;
        for (int ei = 0; ei < activeEdges.size(); ei++) {
            var edge = activeEdges.get(ei);
            var a=Vec3.atCenterOf(edge.a());var b=Vec3.atCenterOf(edge.b());
            Vec3 axis=b.subtract(a),mid=a.lerp(b,.5);
            if(eye.distanceToSqr(mid)>28*28)continue;
            var raw=level.getBlockState(edge.b());
            boolean oxidized=BrewGraph.blockPath(raw).contains("oxidized");
            boolean thinPipe=BrewGraph.isThinPipe(raw);
            int metal=oxidized?0x489983:0xc07b45;
            if(thinPipe){
                tube(solid,a,b,.136,.136,7,rgba(metal,1),false);
                for(double f0:new double[]{.24,.72}){
                    tube(solid,a.lerp(b,f0),a.lerp(b,f0+.085),.187,.187,8,rgba(0x604231,1),false);
                    tube(solid,a.lerp(b,f0+.01),a.lerp(b,f0+.047),.195,.195,8,rgba(0xf5c778,1),false);
                }
                // Radiator cooling fins appear visibly on active condenser lines (>=5 working links)
                if(longCondenser && edge.carries() && (ei % 2 == 0)){
                    for(double rf:new double[]{.38,.50,.62}){
                        tube(solid,a.lerp(b,rf),a.lerp(b,rf+.028),.228,.228,8,rgba(oxidized?0x3a7d6c:0xa8683a,1),false);
                    }
                }
                // Axis-aligned cast-bronze flange sleeve at pipe junction (zero sideways spikes!)
                if(edge.carries() && axis.lengthSqr() > 1e-4){
                    var dir=axis.normalize();
                    tube(solid,b.subtract(dir.scale(.14)),b.add(dir.scale(.14)),.168,.168,8,rgba(0x523928,1),false);
                }
            }else if(edge.carries()){
                // Full-block copper/grate chimney or duct: external riveted strap wrapping outside the block!
                var dir=axis.lengthSqr()>1e-4?axis.normalize():new Vec3(0,1,0);
                var ref=Math.abs(dir.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0);
                var pu=dir.cross(ref).normalize().scale(.522);
                var pv=dir.cross(pu.normalize()).normalize().scale(.522);
                int strapCol=rgba(oxidized?0x2e6456:0x604231,1);
                int trimCol=rgba(f.active()?lerpRgb(0xf5c778,f.mixTint(),.32f):0xf5c778,.92);
                for(double off:new double[]{-.22,.22}){
                    var ctr=b.add(dir.scale(off));
                    var c0=ctr.subtract(pu).subtract(pv);var c1=ctr.add(pu).subtract(pv);
                    var c2=ctr.add(pu).add(pv);var c3=ctr.subtract(pu).add(pv);
                    tube(solid,c0,c1,.036,.036,4,strapCol,false);
                    tube(solid,c1,c2,.036,.036,4,strapCol,false);
                    tube(solid,c2,c3,.036,.036,4,strapCol,false);
                    tube(solid,c3,c0,.036,.036,4,strapCol,false);
                    if(f.active()&&off>0){
                        tube(glow,c0.add(dir.scale(.045)),c1.add(dir.scale(.045)),.016,.016,4,trimCol,true);
                        tube(glow,c1.add(dir.scale(.045)),c2.add(dir.scale(.045)),.016,.016,4,trimCol,true);
                        tube(glow,c2.add(dir.scale(.045)),c3.add(dir.scale(.045)),.016,.016,4,trimCol,true);
                        tube(glow,c3.add(dir.scale(.045)),c0.add(dir.scale(.045)),.016,.016,4,trimCol,true);
                    }
                }
            }
            if(f.active()&&edge.carries()&&thinPipe){
                double u=(now*.13-edge.depth()+120)%3;
                if(u<=1)tube(glow,a.lerp(b,u),a.lerp(b,Math.min(1,u+.17)),.163,.18,7,rgba(lerpRgb(0xffeda1,f.mixTint(),.42f),.95),true);
                double bead=(now*.18+edge.depth()*.43)%1;
                var bp=a.lerp(b,bead);
                disc(glow,bp,new Vec3(1,0,0),new Vec3(0,1,0),0,.06,5,0,rgba(0xfff0c2,.65),true);
            }
            if(oxidized&&v.smoothTemp>.24){
                double age=(now*.042+edge.depth()*.32)%1;
                puff(solid,eye,b.add(.13*Math.sin(age*3),.19+.65*age,0),.15+.18*age,.29,0x89e797,.76*(1-age));
            }
        }
        if(f.valvePos()==null)return;
        var vp=f.valvePos();
        Direction open=Direction.UP;
        Direction preferred=Direction.from3DDataValue(Math.clamp(f.frontFace(),2,5));
        for(Direction dir:new Direction[]{preferred,Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.UP}){
            var adjacent=vp.relative(dir);
            if(level.getBlockState(adjacent).isAir()&&!f.pipes().contains(adjacent)&&!f.shell().contains(adjacent)){open=dir;break;}
        }
        Vec3 n=new Vec3(open.getStepX(),open.getStepY(),open.getStepZ());
        Vec3 u=n.cross(n.y==1?new Vec3(1,0,0):new Vec3(0,1,0)).normalize(),w=n.cross(u);
        var base=Vec3.atCenterOf(vp);var core=base.add(n.scale(.61));
        boolean isTap=vp.equals(f.tapPos());
        if(!isTap){
            tube(solid,base,core,.089,.057,8,rgba(0xb8753b,1),false);
            double wheelR=f.shell().size()>=6?.44:(f.hasPhysicalValve()?.34:.26);
            for(int i=0;i<16;i++){
                double a=i*Math.PI/8+v.valveAngle;
                var point=plane(core,u,w,a,wheelR);
                tube(solid,point,plane(core,u,w,a+Math.PI/8,wheelR),.038,.038,6,rgba(f.valveOpen()?0x2daba0:0xc64e36,1),false);
                if(i%2==0)tube(solid,core,point,.030,.020,5,rgba(0xe4b76a,1),false);
            }
        }
        if (v.blastPulse > 0) for (int i = 0; i < 7; i++) {
            double travel=(now*.102+i/7.)%1;
            var p=plane(core.add(n.scale(.16+travel*1.43)),u,w,i*2.4,.33*travel);
            puff(solid,eye,p,.18+travel*.37,.18+travel*.37,0xf2ffff,v.blastPulse*(1-travel));
        }
    }
    // Inlaid marks turn gold during a server window, then turquoise once taken.
    static void timing(List<Face> glow,Vec3 center,Vec3 x,Vec3 z,BrewSteamState.StillView v,double now){
        var f=v.frame;
        int live=f.fuelRatio()>0&&f.temp()>=.30f?BrewWire.window(f.progress())&~f.accents():0;
        for(int i=0;i<32;i++){
            double a=i*Math.PI/16,b=a+.168;
            int bit=i==8?1:i==16?2:i==24?4:0;
            boolean bright=(live&bit)!=0;
            int tint=bright?0xffd34c:(f.accents()&bit)!=0?0x61ffed:bit!=0?0xffebcd:i<32*v.smoothProgress?0xd29352:0x684d40;
            double radius=bright?.498:bit!=0?.471:.448;
            quad(glow,plane(center,x,z,a,.412),plane(center,x,z,b,.412),plane(center,x,z,b,radius),
                plane(center,x,z,a,radius),rgba(tint,bright?1:.87),true);
            if(bright){
                var p=plane(center,x,z,a+.084,.45);
                tube(glow,p,p.add(0,.112+.055*Math.sin(.31*now),0),.044,.002,6,rgba(tint,.94),true);
                disc(glow,center,x,z,.38,.394,24,0,rgba(tint,.56+.3*Math.sin(.31*now)),true);
            }
        }
    }

    static void sightGlass(List<Face> solid,List<Face> glow,Vec3 top,double fill,int tint){
        var low=top.add(.292,-.838,.561);
        var high=low.add(0,.69,0);
        tube(solid,low,high,.049,.049,9,rgba(0xbdecef,.32),false);
        if(fill>.001){
            var surface=low.lerp(high,fill);
            tube(glow,low,surface,.031,.031,7,rgba(tint,.94),true);
            tube(glow,surface,surface.add(0,.016,0),.042,.042,8,rgba(0xffedb5,1),true);
        }
        for(int i=0;i<=4;i++){
            var p=low.lerp(high,i/4.);
            boolean end=i==0||i==4;
            if(end)tube(solid,p,p.add(0,0,-.097),.068,.068,7,rgba(0x834326,1),false);
            tube(solid,p,p.add(0,end?.036:.012,0),end?.074:.052,end?.074:.052,9,rgba(0xf1c775,1),false);
        }
    }

    static void condenser(List<Face> solid,List<Face> glow,Vec3 from,Vec3 to,int tint,double now,boolean active){
        var axis=to.subtract(from).normalize();
        var side=axis.cross(new Vec3(0,1,0));
        var last=from;
        for(int i=1;i<=36;i++){
            double u=i/36.,a=u*Math.PI*6,r=.126*Math.min(1,Math.min(u,1-u)*9);
            var p=from.lerp(to,u).add(side.scale(r*Math.cos(a))).add(0,r*Math.sin(a),0);
            tube(solid,last,p,.029,.029,5,rgba(i%12==0?0xffcd86:0xd58045,1),false);
            if(active && (now*.035+1-u)%1<.078)tube(glow,last,p,.034,.034,5,rgba(tint,.96),true);
            last=p;
        }
    }
    private static Direction approxDir(Vec3 v) {
        double ax = Math.abs(v.x), ay = Math.abs(v.y), az = Math.abs(v.z);
        if (ax >= ay && ax >= az) return v.x >= 0 ? Direction.EAST : Direction.WEST;
        if (ay >= ax && ay >= az) return v.y >= 0 ? Direction.UP : Direction.DOWN;
        return v.z >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    static void stitchStation(List<Face> solid, List<Face> glow, BrewSteamState.StillView v, Vec3 eye, double now) {
        var f = v.frame;
        boolean near = eye.distanceToSqr(Vec3.atCenterOf(f.anchor())) < 26 * 26;
        if (!near) return;
        int washRgb = switch (f.styleKind()) {
            case BrewGraph.STYLE_OXIDIZED -> 0x459A86;
            case BrewGraph.STYLE_FORGE -> 0x2C3038;
            case BrewGraph.STYLE_CASK -> 0x7A4F2C;
            default -> 0xC6733A;
        };
        int seamRgb = f.styleKind() == BrewGraph.STYLE_FORGE ? 0x565963 : (f.styleKind() == BrewGraph.STYLE_OXIDIZED ? 0x2A5B4F : 0x5C3922);
        int rivetRgb = f.styleKind() == BrewGraph.STYLE_FORGE ? 0xC99252 : 0xF1C577;
        double washAlpha = 0.14 + Math.min(0.08, v.smoothTemp * 0.06);

        // Open cast-iron perimeter hearth skirt (leaves fire glow visible!) + high arched multi-vat steam collector
        var mc=Minecraft.getInstance();
        var world=mc==null?null:mc.level;
        if(!f.vats().isEmpty()){
            int minX=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,minZ=Integer.MAX_VALUE,maxZ=Integer.MIN_VALUE,minY=Integer.MAX_VALUE;
            double sumX=0,sumZ=0;
            for(var vat:f.vats()){
                minX=Math.min(minX,vat.getX());maxX=Math.max(maxX,vat.getX());
                minZ=Math.min(minZ,vat.getZ());maxZ=Math.max(maxZ,vat.getZ());
                minY=Math.min(minY,vat.getY());
                sumX+=vat.getX()+.5;sumZ+=vat.getZ()+.5;
            }
            if(f.vats().size()>1||!f.shell().isEmpty()){
                double py=minY+.032;
                var p0=new Vec3(minX-.03,py,minZ-.03);var p1=new Vec3(maxX+1.03,py,minZ-.03);
                var p2=new Vec3(maxX+1.03,py,maxZ+1.03);var p3=new Vec3(minX-.03,py,maxZ+1.03);
                tube(solid,p0,p1,.042,.042,4,rgba(seamRgb,1),false);
                tube(solid,p1,p2,.042,.042,4,rgba(seamRgb,1),false);
                tube(solid,p2,p3,.042,.042,4,rgba(seamRgb,1),false);
                tube(solid,p3,p0,.042,.042,4,rgba(seamRgb,1),false);
                for(var cp:new Vec3[]{p0,p1,p2,p3}){
                    tube(solid,cp.add(0,-.032,0),cp.add(0,.055,0),.062,.054,6,rgba(0x30333b,1),false);
                    disc(glow,cp.add(0,.058,0),new Vec3(1,0,0),new Vec3(0,0,1),0,.042,5,0,rgba(rivetRgb,.92),true);
                }
            }
            if(f.vats().size()>1 && !f.hasMixer()){
                double cx=sumX/f.vats().size(),cz=sumZ/f.vats().size();
                var headerHub=new Vec3(cx,minY+1.72,cz);
                boolean anyRiser=false;
                for(var vat:f.vats()){
                    if(world!=null && !world.getBlockState(vat.above()).isAir())continue;
                    double ox=vat.getX()+.5-cx,oz=vat.getZ()+.5-cz;
                    double olen=Math.hypot(ox,oz);
                    double rx=olen>.05?ox/olen*.36:.36,rz=olen>.05?oz/olen*.36:0;
                    var rim=new Vec3(vat.getX()+.5+rx,vat.getY()+.98,vat.getZ()+.5+rz);
                    var elbow=new Vec3(vat.getX()+.5+rx,minY+1.72,vat.getZ()+.5+rz);
                    tube(solid,rim,elbow,.044,.044,6,rgba(0x9a5f39,1),false);
                    tube(solid,rim,rim.add(0,.055,0),.072,.072,6,rgba(rivetRgb,1),false);
                    if(elbow.distanceToSqr(headerHub)>.02){
                        tube(solid,elbow,headerHub,.054,.054,6,rgba(f.styleKind()==BrewGraph.STYLE_OXIDIZED?0x489983:0xb8753e,1),false);
                    }
                    anyRiser=true;
                }
                if(anyRiser){
                    int hCol=v.smoothPressure>.8?0xff5322:(f.active()?lerpRgb(0xffd27c,f.mixTint(),.35f):rivetRgb);
                    tube(solid,headerHub.add(0,-.08,0),headerHub.add(0,.09,0),.125,.125,8,rgba(seamRgb,1),false);
                    tube(glow,headerHub.add(0,.09,0),headerHub.add(0,.135,0),.086,.064,8,rgba(hCol,f.active()?.92:.55),true);
                }
            }
        }

        // One welded manifold. Draw each seam once, even on L-shaped kettles.
        if(f.vats().size()>1)for(int i=0;i<f.vats().size();i++){
            var vat=f.vats().get(i);
            var hub=Vec3.atCenterOf(vat).add(0,.554,0);
            for(var neighbor:List.of(vat.east(),vat.south())){
                if(!f.vats().contains(neighbor))continue;
                var dir=Vec3.atCenterOf(neighbor).subtract(Vec3.atCenterOf(vat));
                var side=new Vec3(-dir.z,0,dir.x);
                Vec3 middle=hub.add(dir.scale(.5));
                tube(solid,middle.subtract(side.scale(.41)),middle.add(side.scale(.41)),.061,.061,6,rgba(seamRgb,1),false);
                for(double k:new double[]{-.36,0,.36}){
                    var seat=middle.add(side.scale(k));
                    tube(solid,seat.subtract(side.scale(.042)),seat.add(side.scale(.042)),.079,.079,8,rgba(washRgb,1),false);
                    tube(solid,seat.add(0,.065,0),seat.add(0,.094,0),.038,.029,6,rgba(rivetRgb,1),false);
                }
                var head=middle.add(0,.1,0);
                if(f.active())tube(glow,head,head.add(0,.02,0),.032,.021,6,rgba(v.smoothPressure>.8?0xff5322:0xabffcb,.86),true);
            }
        }

        // Build unified sets so inner block-to-block seams disappear -> welded sculptural machine!
        if (!f.shell().isEmpty()) {
            var shellSet = new HashSet<>(f.shell());
            int drawn = 0;
            for (BlockPos p : f.shell()) {
                if (drawn++ >= 36) break;
                Vec3 c = Vec3.atCenterOf(p);
                for (Direction d : Direction.values()) {
                    BlockPos nb = p.relative(d);
                    if (shellSet.contains(nb)) continue;
                    Vec3 n = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
                    Vec3 ref = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
                    Vec3 u = n.cross(ref).normalize();
                    Vec3 w = n.cross(u).normalize();
                    Vec3 face = c.add(n.scale(0.506));
                    // Subtle unifying patina glaze (slight recolor so disparate vanilla blocks read as ONE station!)
                    quad(solid, face.subtract(u.scale(0.5)).subtract(w.scale(0.5)),
                        face.add(u.scale(0.5)).subtract(w.scale(0.5)),
                        face.add(u.scale(0.5)).add(w.scale(0.5)),
                        face.subtract(u.scale(0.5)).add(w.scale(0.5)), rgba(washRgb, washAlpha), false);
                    // Welded border trim ONLY on outer silhouette edges (never between joined shell blocks!)
                    Direction uDir = approxDir(u);
                    Direction wDir = approxDir(w);
                    if (!shellSet.contains(p.relative(uDir))) {
                        tube(solid, face.add(u.scale(0.49)).subtract(w.scale(0.49)), face.add(u.scale(0.49)).add(w.scale(0.49)), 0.022, 0.022, 4, rgba(seamRgb, 0.92), false);
                    }
                    if (!shellSet.contains(p.relative(uDir.getOpposite()))) {
                        tube(solid, face.subtract(u.scale(0.49)).subtract(w.scale(0.49)), face.subtract(u.scale(0.49)).add(w.scale(0.49)), 0.022, 0.022, 4, rgba(seamRgb, 0.92), false);
                    }
                    if (!shellSet.contains(p.relative(wDir))) {
                        tube(solid, face.subtract(u.scale(0.49)).add(w.scale(0.49)), face.add(u.scale(0.49)).add(w.scale(0.49)), 0.022, 0.022, 4, rgba(seamRgb, 0.92), false);
                    }
                    if (!shellSet.contains(p.relative(wDir.getOpposite()))) {
                        tube(solid, face.subtract(u.scale(0.49)).subtract(w.scale(0.49)), face.add(u.scale(0.49)).subtract(w.scale(0.49)), 0.022, 0.022, 4, rgba(seamRgb, 0.92), false);
                    }
                    // Tiny brass rivets on true outer corners only
                    for (int su : new int[]{-1, 1}) for (int sw : new int[]{-1, 1}) {
                        Direction du = su > 0 ? uDir : uDir.getOpposite();
                        Direction dw = sw > 0 ? wDir : wDir.getOpposite();
                        if (!shellSet.contains(p.relative(du)) && !shellSet.contains(p.relative(dw))) {
                            Vec3 rv = face.add(u.scale(0.42 * su)).add(w.scale(0.42 * sw));
                            disc(glow, rv.add(n.scale(0.012)), u, w, 0, 0.030, 5, 0, rgba(rivetRgb, 0.9), true);
                        }
                    }
                }
            }
        }

        // Subtle warm oak hoop trim on wooden barrel casks (-Barrel- ref!)
        if (f.cask().size() >= 2) {
            var caskSet = new HashSet<>(f.cask());
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            for (BlockPos p : f.cask()) { minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY()); }
            for (BlockPos p : f.cask()) {
                Vec3 c = Vec3.atCenterOf(p);
                for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                    if (caskSet.contains(p.relative(d))) continue;
                    Vec3 n = new Vec3(d.getStepX(), 0, d.getStepZ());
                    Vec3 u = n.cross(new Vec3(0, 1, 0)).normalize();
                    Vec3 face = c.add(n.scale(0.51));
                    quad(solid, face.subtract(u.scale(0.5)).add(0, -0.5, 0), face.add(u.scale(0.5)).add(0, -0.5, 0),
                        face.add(u.scale(0.5)).add(0, 0.5, 0), face.subtract(u.scale(0.5)).add(0, 0.5, 0), rgba(0x5E3A1E, 0.14), false);
                    if (p.getY() == minY || p.getY() == maxY) {
                        tube(solid, face.subtract(u.scale(0.5)).add(0, -0.18, 0), face.add(u.scale(0.5)).add(0, -0.18, 0), 0.045, 0.045, 4, rgba(0x3B3E44, 0.95), false);
                    }
                }
            }
        }

        // Stasis Pod / Create Alconautics glowing sight-glass liquid columns!
        if (!f.glass().isEmpty()) {
            double levelFrac = f.active() ? Math.clamp(0.18 + v.smoothProgress * 0.78, 0.15, 0.96)
                : Math.clamp(f.outputFill(), 0.22, 0.92);
            int gTint = f.soulMode() ? 0x45E5FF : f.mixTint();
            var sorted = new ArrayList<>(f.glass());
            sorted.sort(Comparator.comparingInt(BlockPos::getY));
            int nCols = sorted.size();
            for (int i = 0; i < nCols; i++) {
                BlockPos gp = sorted.get(i);
                Vec3 bot = Vec3.atCenterOf(gp).add(0, -0.46, 0);
                Vec3 top = bot.add(0, 0.92, 0);
                double band = Math.clamp(levelFrac * nCols - i, 0, 1);
                if (band > 0.02) {
                    Vec3 surf = bot.lerp(top, band);
                    tube(glow, bot, surf, 0.29, 0.29, 8, rgba(gTint, 0.62), true);
                    tube(glow, surf, surf.add(0, 0.04, 0), 0.30, 0.30, 8, rgba(0xFFF3CA, 0.85), true);
                    // Rising bubble inside glass column
                    double ph = (now * 0.08 + i * 0.37) % 1;
                    Vec3 bp = bot.lerp(surf, ph).add(Math.sin(now * 0.2 + i) * 0.09, 0, Math.cos(now * 0.17 + i) * 0.09);
                    tube(glow, bp, bp.add(0, 0.07, 0), 0.045, 0.02, 5, rgba(0xFFFFFF, 0.78), true);
                }
                // Corner bronze struts framing the sight glass
                for (double ox : new double[]{-0.46, 0.46}) for (double oz : new double[]{-0.46, 0.46}) {
                    tube(solid, bot.add(ox, 0, oz), top.add(ox, 0, oz), 0.032, 0.032, 4, rgba(0x6D4A2E, 0.95), false);
                }
            }
        }

        // Animated mechanical whisk / mixer shaft lowering into cauldron (Create: Alconautics!)
        if (f.hasMixer() && f.waterLevel() > 0) {
            BlockPos a = f.anchor();
            double drop = 0.12 * Math.sin(now * 0.14) + v.stirPulse * 0.26;
            Vec3 top = new Vec3(a.getX() + 0.5, a.getY() + 2.0, a.getZ() + 0.5);
            Vec3 head = new Vec3(a.getX() + 0.5, a.getY() + liquidHeight(f.waterLevel()) + 0.10 - drop, a.getZ() + 0.5);
            double spin = now * (0.18 + v.stirPulse * 0.55);
            tube(solid, head, top, 0.048, 0.048, 6, rgba(0x8C5E34, 1), false);
            tube(solid, head.add(0, 0.28, 0), head.add(0, 0.42, 0), 0.19, 0.19, 8, rgba(0x525760, 1), false);
            for (int k = 0; k < 4; k++) {
                double ang = spin + k * Math.PI * 0.5;
                Vec3 blade = head.add(Math.cos(ang) * 0.24, 0.03, Math.sin(ang) * 0.24);
                tube(solid, head, blade, 0.025, 0.018, 4, rgba(0xC99052, 1), false);
                tube(solid, blade, blade.add(0, -0.18, 0), 0.022, 0.014, 4, rgba(0x9BA2AD, 1), false);
            }
        }

        // Animated pouring stream from tripwire_hook tap (-Barrel- ref!)
        if (f.tapPos() != null) {
            Vec3 spout = Vec3.atCenterOf(f.tapPos()).add(0, -0.05, 0);
            tube(solid, spout.add(0, 0.08, 0), spout.add(0, -0.08, 0), 0.075, 0.055, 7, rgba(0xD49A52, 1), false);
            if (f.active() || f.outputFill() > 0.05f || f.valveOpen()) {
                Vec3 dst = spout.add(0, -1.05, 0);
                double pulse = 0.042 + 0.014 * Math.sin(now * 0.45);
                tube(glow, spout.add(0, -0.06, 0), dst, pulse, pulse * 0.85, 6, rgba(f.mixTint(), 0.88), true);
                double ring = (now * 0.09) % 1;
                disc(glow, dst.add(0, 0.04, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                    0.06 + ring * 0.16, 0.09 + ring * 0.18, 10, 0, rgba(f.mixTint(), 0.8 * (1 - ring)), true);
            }
        }
    }

    static void module(List<Face> solid,List<Face> glow, BrewSteamState.StillView v,Vec3 eye,double now){
        for(var r:v.frame.receivers())receiver(solid,glow,v,eye,now,r);
    }
    static void receiver(List<Face> solid,List<Face> glow,BrewSteamState.StillView v,Vec3 eye,double now,BrewWire.Receiver r){
        var f=v.frame;
        var pos=r.pos();
        var top=Vec3.atCenterOf(pos).add(0,.52,0);
        var x=new Vec3(1,0,0);var z=new Vec3(0,0,1);
        int color=r.tint();
        double fill=v.fills[r.kind()];
        if(fill>=.92||(r.kind()==BrewGraph.OUT_BARREL&&f.agingTier()>0)||(r.kind()==BrewGraph.OUT_PRESS&&f.pressHits()>=3)){
            double pulse=.55+.35*Math.sin(now*.18);
            disc(glow,top.add(0,-.96,0),x,z,.64,.71,20,0,rgba(r.kind()==BrewGraph.OUT_BARREL&&f.agingTier()>0?0xffcf6a:0x63f2be,pulse),true);
        }
        switch(r.kind()){
            case BrewGraph.OUT_BARREL -> {
                var rim=top.add(0,.14,0);
                tube(solid,top,rim,.29,.26,14,rgba(0xb28350,1),false);
                disc(solid,rim,x,z,.217,.27,14,0,rgba(0xffda8c,1),false);
                var center=top.add(0,.016+.106*fill,0);
                if(fill>.01)pool(solid,center,color,now,0,.224);
                boolean near=eye.distanceToSqr(top)<144;
                if(near)sightGlass(solid,glow,top,fill,color);
                if(v.flow.spout()!=null){
                    var pipe=Vec3.atCenterOf(v.flow.spout());
                    var bend=new Vec3(pipe.x,Math.max(pipe.y,top.y+.47),pipe.z);
                    var nozzle=new Vec3(top.x,bend.y,top.z);
                    tube(solid,pipe,bend,.074,.071,7,rgba(0xae6540,1),false);
                    tube(solid,bend,nozzle,.071,.061,7,rgba(0xcc8048,1),false);
                    tube(solid,nozzle,nozzle.add(0,-.093,0),.09,.075,8,rgba(0xf1c673,1),false);
                    boolean dripping=f.active()&&f.temp()>=.30f&&f.fuelRatio()>0&&f.waterLevel()>0&&fill<.99;
                    if(near&&bend.distanceTo(nozzle)>.64)condenser(solid,glow,bend,nozzle,f.mixTint(),now,dripping);
                    if(dripping)for(int i=0;i<3;i++){
                        double t=(now*.075+i/3.)%1;
                        var p=nozzle.add(0,-.09,0).lerp(center,t*t);
                        tube(glow,p,p.add(0,.048+t*.054,0),.032,.008,6,rgba(f.mixTint(),.93),true);
                    }
                }
                for(int i=0;i<f.agingTier();i++){
                    double a=now*.052+i*2.09;
                    Vec3 axis=top.add(0,-.78+.285*i+.016*Math.sin(a),0);
                    disc(glow,axis,x,z,.686,.718,24,a,rgba(i==2?0xfff0a2:0xe9aa52,.67),true);
                    puff(solid,eye,plane(axis,x,z,a,.72),.16,.22,0xffdb70,.77);
                }
            }
            case BrewGraph.OUT_POWDER -> {
                if(fill<.02)return;
                var base=top.add(0,-.82,0);
                for(int i=0;i<18;i++){
                    double a=i*2.4,h=Math.clamp(fill*2-i/16.,0,1)*(.085+.12*(i%4)/3);
                    if(h<.006)continue;
                    var p=plane(base,x,z,a,.072*Math.sqrt(i));
                    var middle=p.add(.02*Math.cos(a),h*.72,.02*Math.sin(a));
                    tube(solid,p,middle,.074,.047,5,rgba(lerpRgb(color,0xf5f6ff,.34f),1),false);
                    tube(glow,middle,middle.add(.014,h*.4,0),.047,.001,5,rgba(0xd8fbff,.85),true);
                }
            }
            case BrewGraph.OUT_RACK -> {
                for(int i=0;i<f.rackCount();i++){
                    var tie=top.add(.19*(i-(f.rackCount()-1)*.5),-.89,0);
                    var base=tie.add(.058*Math.sin(now*.125+i),-.23,.036*Math.cos(now*.12+i));
                    tube(solid,tie,base,.019,.016,5,rgba(0xb89046,1),false);
                    for(int j=0;j<6;j++){
                        double a=j*1.047;
                        var tip=base.add(.095*Math.cos(a),-.19-.04*(j%3),.085*Math.sin(a));
                        var mid=tip.lerp(base,.56);
                        int leaf=lerpRgb(0x71a439,lerpRgb(color,0x21172c,.39f),(float)fill);
                        tube(solid,base,mid,.012,.046,4,rgba(leaf,1),false);
                        tube(solid,mid,tip,.046,.003,4,rgba(leaf,1),false);
                    }
                }
            }
            case BrewGraph.OUT_PRESS -> {
                int iron=rgba(0x727581,1),bronze=rgba(0xb77b46,1);
                for(int side:new int[]{-1,1}){
                    var foot=top.add(side*.34,0,0);
                    tube(solid,foot,foot.add(0,.96,0),.052,.052,6,iron,false);
                    tube(solid,foot,foot.add(0,.12,0),.095,.09,6,bronze,false);
                }
                tube(solid,top.add(-.42,.96,0),top.add(.42,.96,0),.11,.11,4,iron,false);
                double t=Math.clamp((1-v.pressSlam)+(now-Math.floor(now))/9,0,1);
                double fall=t<.30?Math.pow(t/.30,2):1-smooth((t-.34)/.66);
                var head=top.add(0,.55-.49*fall,0);
                tube(solid,head,top.add(0,1.1,0),.074,.074,8,bronze,false);
                tube(solid,head,head.add(0,.23,0),.251,.232,10,iron,false);
                tube(solid,head,head.add(0,.04,0),.263,.263,10,bronze,false);
                for(int i=-1;i<=1;i++){
                    var pin=top.add(.17*i,.96,-.081);
                    int light=f.pressHits()>i+1?0x69edc1:fill>.02?0xffbb52:0x76513d;
                    tube(glow,pin,pin.add(0,0,.162),.039,.039,6,rgba(light,.9),true);
                    for(int side:new int[]{-1,1})disc(glow,pin.add(0,0,.081+.083*side),x,new Vec3(0,1,0),0,.038,7,0,rgba(light,1),true);
                }
                if(fill>.02||t<.45){
                    double size=.10+fall*.068+f.pressHits()*.018;
                    tube(solid,top,top.add(0,.106-.056*fall,0),size,size*.95,10,rgba(color,1),false);
                }
                if(t>.28&&t<.56)for(int j=0;j<9;j++){
                    var p=plane(top.add(0,.06,0),x,z,j*.698,.22+(t-.28)*1.3);
                    tube(glow,p,p.add(.09*Math.cos(j*.698),.085,.09*Math.sin(j*.698)),.017,0,4,rgba(0xffce61,1),true);
                }
            }
        }
    }
    static double smooth(double t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}

    static void rupture(List<Face> mist,List<Face> light,Vec3 eye,Vec3 base,double t,boolean heavy){
        if(t<0||t>=40||base.distanceToSqr(eye)>48*48)return;
        double scale=heavy?1.32:.76;
        double flash=Math.max(0,1-t/7);
        if(flash>0)puff(mist,eye,base.add(0,.64,0),2.6*scale,2.1*scale,0xffd69a,flash*.81);
        int pieces=heavy?15:9;
        for(int i=0;i<pieces;i++){
            double a=2.399963*i,age=t-(i%3)*.65;
            if(age<0)continue;
            double d=.24+age*(.16+.032*(i%5))*scale;
            double h=.38+(.28+.047*(i%6))*age-.022*age*age;
            if(h>=0){
                Vec3 p=base.add(d*Math.cos(a),h,d*Math.sin(a));
                var axis=new Vec3(Math.cos(t*.43+i),Math.sin(t*.72+a),Math.sin(t*.43+i));
                tube(mist,p,p.add(axis.scale(.27*scale)),.097*scale,.052*scale,4,rgba(i%3==0?0xc07149:0x50463e,.96),false);
                tube(light,p,p.add(-.45*Math.cos(a),.044*age-.38,-.45*Math.sin(a)),.067,.004,4,rgba(0xffaf52,Math.max(0,1-age/20)),true);
            }
            double q=age/40;
            var smoke=base.add(scale*(.42+.11*age)*Math.cos(a),.29+.141*age+.37*(i%4),scale*(.42+.11*age)*Math.sin(a));
            puff(mist,eye,smoke,scale*(.8+q*1.63),scale*(.8+q*2.35),
                lerpRgb(heavy?0xff932d:0xf7e6bd,heavy?0x3c3536:0xb1b5b6,(float)Math.min(1,q*4)),
                .58*Math.sin(Math.PI*Math.sqrt(q))*(1-smooth((t-31)/9)));
        }
    }

    private void draw(SubmitNodeCollector out, Vec3 eye, double now) {
        if (BrewSteamState.STILLS.isEmpty() && BrewSteamState.ROOMS.isEmpty() && BrewSteamState.BURSTS.isEmpty()) return;
        var emFaces = new ArrayList<Face>(900);
        var trFaces = new ArrayList<Face>(600);
        Vec3 xAxis = new Vec3(1, 0, 0), zAxis = new Vec3(0, 0, 1), yAxis = new Vec3(0, 1, 0);

        // 1. Render every active still (animated liquid, swirl, ladle, pipes, valve wheel, gauge, output modules!)
        for (BrewSteamState.StillView sv : BrewSteamState.STILLS.values()) {
            var f = sv.frame;
            if (eye.distanceToSqr(f.anchor().getX() + 0.5, f.anchor().getY() + 0.5, f.anchor().getZ() + 0.5) > 42 * 42) continue;

            double shake = sv.smoothPressure > 0.65f
                ? (sv.smoothPressure - 0.65f) * 0.045 * Math.sin(now * 2.1 + f.anchor().hashCode())
                : 0.0;
            int brewRgb = f.mixTint();
            int foamRgb = 0xEBF4EF;
            int warnRgb = sv.smoothPressure > 0.85f ? 0xFF3A1A : 0xFFA524;

            // (a) Cauldron animated liquid surface + swirling vortex + foam bubbles + stirring ladle + drop orb!
            double swirlSpeed=.09;
            var world=Minecraft.getInstance().level;
            if(world==null)return;
            var wet=f.anchor();
            int deepest=-1;
            int loadedVats=0;
            for (BlockPos v : f.vats()) {
                int local=BrewGraph.waterLevel(world.getBlockState(v));
                if(local>deepest){wet=v;deepest=local;}
                Vec3 center = new Vec3(v.getX() + 0.5 + shake * 0.5, v.getY() + liquidHeight(local) + 0.015, v.getZ() + 0.5);
                if (local > 0) {
                    if(f.active()&&eye.distanceToSqr(center)<144)
                        timing(emFaces,Vec3.atCenterOf(v).add(0,.525,0),xAxis,zAxis,sv,now);
                    // Base tinted liquid disc (flat inside vanilla cauldron rim 0.375)
                    double boilWobble = Math.sin(now * (0.28 + sv.smoothTemp * 0.3) + v.getX() * 2 + v.getZ()) * (0.008 + sv.smoothTemp * 0.016);
                    pool(trFaces,center.add(0,boilWobble,0),brewRgb,now,sv.stirPulse,.374);
                    for(int i=0;i<9;i++){
                        double a=i*.698+sv.orbit;
                        var bead=plane(center,xAxis,zAxis,a,.30+.032*Math.sin(i+now*.13));
                        tube(trFaces,bead,bead.add(0,.026+.012*Math.sin(a),0),.029,.011,5,rgba(0xffefd6,.83),false);
                    }
                    double foamAlpha = 0.22 + sv.smoothTemp * 0.28 + sv.stirPulse * 0.35;
                    disc(trFaces, center.add(0, boilWobble + 0.012, 0), xAxis, zAxis, 0.28, 0.375, 10, now * swirlSpeed * 0.8, rgba(foamRgb, Math.min(0.85, foamAlpha)), false);
                    // Animated 3D bubbles popping up & down on liquid
                    int bubCount = 2 + Math.round(sv.smoothTemp * 3);
                    for (int b = 0; b < bubCount; b++) {
                        double phase = (now * (.067 + b * .009) + b*2.1 + Math.abs(v.getX())) % 1;
                        double ba = b * (Math.PI * 2 / bubCount) + now * 0.05;
                        double br = 0.10 + (b % 2) * 0.14;
                        double by = Math.sin(phase * Math.PI) * (0.05 + sv.smoothTemp * 0.07);
                        double rad = (.018+.009*(b%3))*(1+.54*Math.sin(phase*Math.PI));
                        Vec3 bp = center.add(Math.cos(ba) * br, by, Math.sin(ba) * br);
                        tube(emFaces, bp.add(0, -rad * 0.4, 0), bp.add(0, rad * 0.7, 0), rad, rad * 0.55, 5, rgba(0xFFFFFF, 0.58 * Math.sin(phase * Math.PI)), true);
                    }
                    // Orbiting ingredient morsels floating in the swirl (diegetic count 1..6!)
                    int ingCount = loadedVats++<f.portions()?Math.min(6, f.ingredients()):0;
                    for (int k = 0; k < ingCount; k++) {
                        double ia = sv.orbit+(now-Math.floor(now))*(.07+sv.stirPulse*.34) + k * (Math.PI * 2 / Math.max(1, ingCount)) + v.getZ();
                        double ir = 0.17 + (k % 2) * 0.08;
                        double bob = Math.sin(now * 0.22 + k * 1.6) * 0.022;
                        Vec3 ip = center.add(Math.cos(ia) * ir, 0.025 + bob, Math.sin(ia) * ir);
                        int dotCol = lerpRgb(brewRgb, 0xFFE9B5, (k % 3) * 0.28f);
                        tube(trFaces, ip.add(0, -0.022, 0), ip.add(.025*Math.cos(ia*2), .034, .025*Math.sin(ia*2)), 0.032, 0.026, 4, rgba(dotCol, 0.92), false);
                    }
                }
                // Warm under-glow heat aura beneath heated vat (amber or icy cyan for soul fire!)
                if (sv.smoothTemp > 0.22f) {
                    int heatRgb = f.soulMode() ? 0x3AD7FF : (sv.smoothPressure > 0.85f ? 0xFF3E1C : 0xFF942E);
                    double glowA = Math.min(0.45, (sv.smoothTemp - 0.18f) * 0.42) * (0.78 + 0.22 * Math.sin(now * 0.24 + v.getX()));
                    disc(emFaces, new Vec3(v.getX() + 0.5, v.getY() + 0.02, v.getZ() + 0.5), xAxis, zAxis, 0.18, 0.56, 10, now * 0.02, rgba(heatRgb, glowA), true);
                }
                // High-pressure danger halo around cauldron rim
                if (sv.smoothPressure >= 0.72f) {
                    double hp = (sv.smoothPressure - 0.72f) / 0.28f;
                    double pulse = 0.55 + 0.45 * Math.sin(now * 0.48);
                    disc(emFaces, new Vec3(v.getX() + 0.5, v.getY() + 1.02, v.getZ() + 0.5), xAxis, zAxis,
                        0.40, 0.54, 12, now * 0.06, rgba(warnRgb, hp * 0.52 * pulse), true);
                }
            }

            double liqH=liquidHeight(Math.max(0,deepest));
            // (b) Stirring wooden ladle sweeping inside anchor vat for ~2.2s after stir!
            if (deepest>0 && sv.stirPulse > 0.02f) {
                BlockPos a = wet;
                double ang = (1.0 - sv.stirPulse + .025*(now-Math.floor(now))) * Math.PI * 6.0;
                double reach = 0.22 * Math.min(1f, sv.stirPulse * 2.5f);
                Vec3 tip = new Vec3(a.getX() + 0.5 + Math.cos(ang) * reach, a.getY() + liqH - 0.05, a.getZ() + 0.5 + Math.sin(ang) * reach);
                Vec3 handleTop = new Vec3(a.getX() + 0.5 - Math.cos(ang) * 0.28, a.getY() + liqH + 0.85, a.getZ() + 0.5 - Math.sin(ang) * 0.28);
                var rim=tip.add(0,.08,0);
                disc(trFaces,rim,xAxis,zAxis,.057,.091,10,ang,rgba(0xffcb70,Math.min(1,sv.stirPulse*3)),false);
                tube(trFaces,tip,rim,.032,.091,9,rgba(0xb77b46,Math.min(1,sv.stirPulse*3)),false);
                tube(trFaces, tip, handleTop, 0.026, 0.020, 5, rgba(0x8C5D32, Math.min(1.0, sv.stirPulse * 2.0)), false);
                tube(trFaces, tip.add(0, -0.02, 0), tip.add(0, 0.05, 0), 0.075, 0.045, 6, rgba(0x6E4521, Math.min(1.0, sv.stirPulse * 2.0)), false);
            }

            // (c) Ingredient drop tumbling arc into cauldron!
            if (sv.dropPulse > 0.02f) {
                BlockPos a = wet;
                double t=Math.min(1,1-sv.dropPulse+(now-Math.floor(now))*.05);
                var center=new Vec3(a.getX()+.5,a.getY()+liqH+.028,a.getZ()+.5);
                if(t<.58){
                    double u=t/.58;
                    var p=center.add(.34*(1-u),.90*(1-u*u),.17*(1-u));
                    tube(trFaces,p,p.add(.061*Math.cos(9*u),.09,.06*Math.sin(9*u)),.061,.033,5,rgba(sv.dropTint,1),false);
                }else{
                    double u=(t-.58)/.42;
                    disc(emFaces,center,xAxis,zAxis,u*.31,u*.31+.033,16,0,rgba(0xe4faf5,1-u),true);
                    for(int j=0;j<7;j++){
                        var p=plane(center,xAxis,zAxis,j*.897,u*.32).add(0,1.08*u*(1-u),0);
                        tube(trFaces,p,p.add(0,.047,0),.022,.009,5,rgba(brewRgb,1-u),false);
                    }
                }
            }
            plumbing(trFaces,emFaces,sv,eye,now);
            stitchStation(trFaces,emFaces,sv,eye,now);

            // (e) Diegetic Brass Pressure Gauge (mounts flush & HUGE on sculptural boiler front face!)
            boolean bigBoiler = f.shell().size() >= 6;
            Vec3 gaugePos;
            Vec3 forward;
            if (bigBoiler) {
                Direction ff = Direction.from3DDataValue(f.frontFace());
                BlockPos bestP = f.shell().getFirst();
                int bestDot = Integer.MIN_VALUE;
                int midY = f.anchor().getY() + 1;
                for (BlockPos sp : f.shell()) {
                    int dot = sp.getX() * ff.getStepX() + sp.getZ() * ff.getStepZ() - Math.abs(sp.getY() - midY);
                    if (dot > bestDot) { bestDot = dot; bestP = sp; }
                }
                forward = new Vec3(ff.getStepX(), 0, ff.getStepZ());
                gaugePos = Vec3.atCenterOf(bestP).add(forward.scale(0.56 + shake * 0.8));
            } else {
                BlockPos vp = f.valvePos() != null ? f.valvePos() : f.anchor();
                gaugePos = new Vec3(vp.getX() + 0.5 + shake * 1.3, vp.getY() + 1.18, vp.getZ() + 0.5);
                Vec3 toCam = eye.subtract(gaugePos);
                forward = new Vec3(toCam.x, 0, toCam.z);
            }
            if (forward.lengthSqr() > 0.01) {
                forward = forward.normalize();
                double gs = bigBoiler ? 1.75 : 1.0;
                Vec3 gRight = new Vec3(-forward.z, 0, forward.x);
                // Dark brass bezel + ivory dial face
                tube(trFaces,gaugePos.subtract(forward.scale(.09*gs)),gaugePos,.224*gs,.216*gs,16,rgba(0xbd8b44,.99),false);
                disc(trFaces,gaugePos.add(forward.scale(.013)),gRight,yAxis,.162*gs,.213*gs,18,0,rgba(0xf9cd7e,1),false);
                disc(trFaces, gaugePos, gRight, yAxis, 0.0, 0.21*gs, 12, 0, rgba(0x5B3F22, 0.96), false);
                disc(emFaces, gaugePos.add(forward.scale(0.012)), gRight, yAxis, 0.0, 0.165*gs, 12, 0, rgba(0xF3EEDC, 0.96), true);
                if (!bigBoiler) tube(trFaces,gaugePos.add(0,-.45,0),gaugePos.add(0,-.188,0),.046,.056,8,rgba(0x865025,1),false);
                var tickFace=gaugePos.add(forward.scale(.021));
                for(int i=0;i<=20;i++){
                    double a=Math.PI*(1.15-i*.065);
                    boolean major=i%5==0||i==16||i==19;
                    tube(trFaces,plane(tickFace,gRight,yAxis,a,(major?.094:.126)*gs),plane(tickFace,gRight,yAxis,a,.157*gs),
                        (major?.006:.003)*gs,.003*gs,4,rgba(i>=19?0xb00d13:0x513627,1),false);
                }
                // Painted green / amber / red pressure arcs
                for (int s = 0; s < 20; s++) {
                    double a0 = Math.PI * (1.15 - s * (1.30 / 20.0));
                    double a1 = Math.PI * (1.15 - (s + 1) * (1.30 / 20.0));
                    int arcCol=s<16?lerpRgb(0x20ae81,0xffc64a,s/16f):lerpRgb(0xffad31,0xc00616,(s-16)/3f);
                    quad(emFaces,
                        plane(gaugePos.add(forward.scale(0.018)), gRight, yAxis, a0, 0.11*gs),
                        plane(gaugePos.add(forward.scale(0.018)), gRight, yAxis, a1, 0.11*gs),
                        plane(gaugePos.add(forward.scale(0.018)), gRight, yAxis, a1, 0.145*gs),
                        plane(gaugePos.add(forward.scale(0.018)), gRight, yAxis, a0, 0.145*gs),
                        rgba(arcCol, 0.95), true);
                }
                // Quivering needle!
                double jitter = sv.smoothPressure > 0.55f ? Math.sin(now * 2.8) * (sv.smoothPressure - 0.55f) * 0.35 : 0.0;
                double needleAngle = Math.PI * (1.15 - Math.clamp(sv.smoothPressure, 0f, 1.08f) * 1.30) + jitter;
                Vec3 nTip = plane(gaugePos.add(forward.scale(0.025)), gRight, yAxis, needleAngle, 0.145*gs);
                Vec3 nBase = gaugePos.add(forward.scale(0.025));
                Vec3 perp = gRight.scale(-Math.sin(needleAngle) * 0.014*gs).add(yAxis.scale(Math.cos(needleAngle) * 0.014*gs));
                quad(emFaces, nBase.subtract(perp), nBase.add(perp), nTip.add(perp.scale(0.25)), nTip.subtract(perp.scale(0.25)), rgba(0xC92020, 1.0), true);
                disc(trFaces, nBase.add(forward.scale(0.006)), gRight, yAxis, 0.0, 0.026*gs, 6, 0, rgba(0x2D2016, 1.0), false);
            }

            module(trFaces,emFaces,sv,eye,now);
        }
        for(var rv:BrewSteamState.ROOMS.values()){
            var rf=rv.frame;
            double dens=rv.smoothDensity;
            if(dens>.025){
                int count=Math.min(42,(int)(9+dens*32));
                for(int j=0;j<count;j++){
                    double a=now*.014+j*2.39996;
                    double x=rf.minX()+.5+(rf.maxX()-rf.minX())*(.5+.45*Math.sin(a*.79+j));
                    double z=rf.minZ()+.5+(rf.maxZ()-rf.minZ())*(.5+.45*Math.cos(a+j*.32));
                    double y=rf.ceilingY()-.28-(rf.ceilingY()-rf.minY())*dens*(.32+.27*Math.sin(a*1.6));
                    var at=new Vec3(x,y,z);
                    if(eye.distanceToSqr(at)<30*30){
                        double curl=now*.044+j;
                        double amp=(.78+.22*Math.sin(curl))*.21*dens;
                        puff(trFaces,eye,at,1.7+.51*(j%3),.82+.26*(j%4),lerpRgb(rf.mixTint(),0xc2c5bc,.68f),amp);
                        if(eye.distanceToSqr(at)<16*16){
                            var rim=at.add(.62*Math.sin(curl),.29+.17*Math.sin(a),.5*Math.cos(curl));
                            puff(trFaces,eye,rim,1.14,.58+.23*Math.cos(curl),0xfff6dc,amp*.88);
                        }
                    }
                }
            }
            // Condensation / soot stains flush against solid walls & ceilings!
            for (int i = 0; i < rf.residues().size(); i++) {
                BlockPos rp = rf.residues().get(i);
                Direction face = Direction.from3DDataValue(i < rf.residueFaces().size() ? rf.residueFaces().get(i) : 0);
                Vec3 center = new Vec3(rp.getX() + 0.5, rp.getY() + 0.5, rp.getZ() + 0.5)
                    .add(face.getStepX() * 0.512, face.getStepY() * 0.512, face.getStepZ() * 0.512);
                Vec3 n = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
                Vec3 ref = Math.abs(n.y) > 0.9 ? xAxis : yAxis;
                Vec3 u = n.cross(ref).normalize().scale(0.32 + (i % 3) * 0.06);
                Vec3 v = n.cross(u).normalize().scale(0.32 + ((i + 1) % 3) * 0.05);
                int sootRgb = lerpRgb(0x6E5B3A, rf.mixTint(), 0.22f);
                quad(trFaces, center.subtract(u).subtract(v), center.add(u).subtract(v),
                    center.add(u).add(v), center.subtract(u).add(v), rgba(sootRgb, 0.42), false);
            }
        }

        // 3. Shockwave expansion rings on boiler rupture / 5-TNT moonshine detonation!
        for (BrewSteamState.Burst b : BrewSteamState.BURSTS) {
            double t=now-b.bornTick();var anchor=Vec3.atCenterOf(b.pos());
            if(b.kind()==BrewWire.EV_PLUME_FAR&&t>=0&&t<40&&eye.distanceToSqr(anchor)<=72*72){
                for(int i=0;i<14;i++){
                    double h=(t+i*2.8)*.16;
                    puff(trFaces,eye,anchor.add(.20*h+.3*Math.sin(h),h,.23*Math.cos(h*.8)),.54+.15*h,.78+.17*h,b.tint(),.46*(1-t/40));
                }
            }
            if(b.kind()==BrewWire.EV_ROLL&&t>=0&&t<16){
                var p=anchor.add(0,-.8+t*.022,0);
                tube(trFaces,p,p.add(.31,.06,.02),.085-t*.003,.067-t*.002,9,rgba(0xfff1d0,1-t/16),false);
            }
            if(b.kind()==BrewWire.EV_SCRAPE&&t>=0&&t<10)for(int j=0;j<7;j++){
                puff(trFaces,eye,anchor.add(.034*t*Math.cos(j),-.27+.092*t-.007*t*t,.034*t*Math.sin(j)),.082,.06,b.tint(),1-t/10);
            }
            if (b.kind() != BrewWire.EV_DETONATE && b.kind() != BrewWire.EV_RUPTURE) continue;
            rupture(trFaces,emFaces,eye,anchor,t,b.kind()==BrewWire.EV_DETONATE);
            double age = (now - b.bornTick()) / (b.kind() == BrewWire.EV_DETONATE ? 26.0 : 16.0);
            if (age < 0 || age > 1.0) continue;
            double maxR = b.kind() == BrewWire.EV_DETONATE ? 10.5 : 5.2;
            double r = 0.6 + (1.-(1.-age)*(1.-age)) * maxR;
            double a = (1.0 - age) * 0.85;
            Vec3 c = new Vec3(b.pos().getX() + 0.5, b.pos().getY() + 0.55, b.pos().getZ() + 0.5);
            disc(emFaces, c, xAxis, zAxis, Math.max(0, r - 0.55), r, 18, age * 0.8, rgba(b.kind() == BrewWire.EV_DETONATE ? 0xFF7B29 : 0xFFE3A8, a), true);
        }

        if (!trFaces.isEmpty()) {
            out.submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucent(WHITE), (pose, buf) -> {
                for (Face x : trFaces) emitFace(pose, buf, eye, x, 0x00F000D0);
            });
        }
        if (!emFaces.isEmpty()) {
            out.submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucentEmissive(WHITE), (pose, buf) -> {
                for (Face x : emFaces) emitFace(pose, buf, eye, x, 0x00F000F0);
            });
        }
    }

    private static void emitFace(PoseStack.Pose m, VertexConsumer b, Vec3 eye, Face x, int light) {
        Vec3 n = x.b.subtract(x.a).cross(x.c.subtract(x.a)).normalize();
        if (n.lengthSqr() < 0.01) n = new Vec3(0, 1, 0);
        vert(m, b, eye, x.a, n, x.tint, 0, 1, light);
        vert(m, b, eye, x.b, n, x.soft?x.tint&0xffffff:x.tint, 1, 1, light);
        vert(m, b, eye, x.c, n, x.soft?x.tint&0xffffff:x.tint, 1, 0, light);
        vert(m, b, eye, x.d, n, x.tint, 0, 0, light);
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
