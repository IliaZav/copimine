package me.copimine.client.brew;

import java.lang.ref.WeakReference;
import java.util.*;
import me.copimine.fabric.brew.BrewWire;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

/** Client state cache + post-effect shader uniforms for the vanilla multiblock brewing lab. */
public final class BrewSteamState {
    public static final Identifier STEAM_PASS = Identifier.fromNamespaceAndPath("copimine", "lab_steam");

    // Uniforms read by LabSteamUniform every frame (no allocation on hot path!).
    static double lastRender=-1;
    public static float shaderDensity = 0f, industrialAir = 0f;
    public static float shaderTime = 0f;
    public static float shaderTintR = 0.88f;
    public static float shaderTintG = 0.90f;
    public static float shaderTintB = 0.86f;

    public static final class RoomView {
        public BrewWire.RoomFrame frame;
        public long receivedTick;
        public float smoothDensity;
        public RoomView(BrewWire.RoomFrame frame, long tick) {
            this.frame = frame;
            this.receivedTick = tick;
            this.smoothDensity = frame.density();
        }
    }

    public static final class StillView {
        public BrewWire.StillFrame frame;List<BrewWire.Receiver> extra=List.of(),basePorts=List.of();final Map<BlockPos,Float> outputLevels=new HashMap<>();
        public long receivedTick;
        List<me.copimine.fabric.brew.ModuleCasings.Skin> sleeves=List.of();
        me.copimine.fabric.brew.StillCircuit.Port hatch,wheel;
        Map<BlockPos,Integer> socketMasks=Map.of();
        List<BlockPos> flues=List.of();
        List<me.copimine.fabric.brew.BrewFlues.Run> smokeRuns=List.of();
        me.copimine.fabric.brew.PlantConnections layout;
        List<me.copimine.fabric.brew.FactoryFittings.Gate> gates=List.of();
        final Map<BlockPos,Long> arrivals=new HashMap<>();
        long lastGeometry;
        void arrivals(BrewWire.StillFrame next,long tick){
            for(var r:next.receivers())for(var old:frame.receivers())
                if(old.pos().equals(r.pos())&&r.fill()>old.fill()+.001f)arrivals.put(r.pos(),tick);
            arrivals.entrySet().removeIf(x->tick-x.getValue()>40);
        }
        void geometry(ClientLevel level,BrewWire.StillFrame f,long tick){
            var stage=new HashMap<Integer,BlockPos>();int i=0;for(var r:f.receivers())stage.put(i++,r.pos());
            sleeves=me.copimine.fabric.brew.ModuleCasings.views(level,stage);
            var panel=FactorySkin.panels.get(f.anchor());gates=panel==null?List.of():panel.gates();
            layout=me.copimine.fabric.brew.PlantConnections.map(level,f,sleeves,gates);
            var shell=layout.shell();
            smokeRuns=me.copimine.fabric.brew.BrewFlues.routes(level,f.vats(),shell);
            flues=smokeRuns.stream().map(me.copimine.fabric.brew.BrewFlues.Run::cap).toList();
            FactorySkin.chimneys(level,f.anchor(),smokeRuns);
            hatch=me.copimine.fabric.brew.StillCircuit.service(level,f.vats(),shell,f.pipes(),f.valvePos());
            wheel=me.copimine.fabric.brew.StillCircuit.remoteWheel(level,f.valvePos(),shell,hatch);
            socketMasks=layout.masks();flow=me.copimine.fabric.brew.StillFlow.trace(f,sleeves);lastGeometry=tick;
        }
        public double orbit,speed;
        public long installedAt;
        public float prevAngle,angular;
        public me.copimine.fabric.brew.StillFlow flow;
        public float smoothPressure,smoothProgress;
        public float smoothTemp;
        public final float[] fills=new float[5];
        public float valveAngle;
        public float stirPulse;       // decays 1 -> 0 over ~45t
        public final Map<BlockPos,Float> pressByCore=new HashMap<>();
        public float pressSlam;       // decays 1 -> 0 over ~16t
        public float blastPulse;      // decays 1 -> 0 over ~28t
        public float dropPulse;       // decays 1 -> 0 over ~24t
        public float commissionPulse; // decays 1 -> 0 over ~36t
        public float drainPulse;      // decays 1 -> 0 over ~22t
        public float autoStirPulse;   // decays 1 -> 0 over ~36t
        public int dropTint = 0xFFFFFF;
        public int lastStirNonce;
        public StillView(BrewWire.StillFrame frame, long tick) {
            this.frame = frame; this.basePorts=frame.receivers();
            this.receivedTick = tick;
            geometry(Minecraft.getInstance().level,frame,tick);
            this.smoothPressure = frame.pressure();
            this.smoothProgress=frame.progress();
            this.smoothTemp = frame.temp();
            for(var r:frame.receivers())fills[r.kind()]=r.fill();
            installedAt=tick;
            this.prevAngle=this.valveAngle = frame.valveOpen() ? (float) Math.PI : 0f;
            this.lastStirNonce = frame.stirNonce();
        }
    }

    public record Burst(byte kind, BlockPos pos, int tint, float power, long bornTick) {}

    private static WeakReference<ClientLevel> currentWorld = new WeakReference<>(null);
    public static final Map<Long, RoomView> ROOMS = new LinkedHashMap<>();
    public static final Map<BlockPos, StillView> STILLS = new LinkedHashMap<>();
    public static final List<Burst> BURSTS = new ArrayList<>();

    private BrewSteamState() {}

    public static void ensureWorld(ClientLevel level) {
        if (currentWorld.get() != level) {
            clear();
            currentWorld = new WeakReference<>(level);
        }
    }

    public static void clear() {
        FactorySkin.clear();
        ROOMS.clear();
        STILLS.clear();
        BURSTS.clear();
        shaderDensity = 0f;industrialAir=0f;lastRender=-1;
    }

    public static void acceptRoom(BrewWire.RoomFrame f) {
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null) return;
        ensureWorld(m.level);
        long now = m.level.getGameTime();
        RoomView v = ROOMS.get(f.roomId());
        if (v == null) {
            ROOMS.put(f.roomId(), new RoomView(f, now));
        } else {
            v.frame = f;
            v.receivedTick = now;
        }
    }

    static BrewWire.StillFrame merged(BrewWire.StillFrame f,List<BrewWire.Receiver> base,List<BrewWire.Receiver> extra){var q=new java.util.LinkedHashMap<BlockPos,BrewWire.Receiver>();for(var a:base)q.put(a.pos(),a);for(var a:extra)q.putIfAbsent(a.pos(),a);return f.receivers(List.copyOf(q.values()));}
    static void acceptBranches(BrewWire.BranchFrame br){var world=Minecraft.getInstance().level;if(world==null)return;ensureWorld(world);var v=STILLS.get(br.anchor());if(v==null)return;boolean change=!v.extra.stream().map(BrewWire.Receiver::pos).toList().equals(br.receivers().stream().map(BrewWire.Receiver::pos).toList());v.extra=br.receivers();var next=merged(v.frame,v.basePorts,v.extra);v.arrivals(next,world.getGameTime());v.frame=next;if(change){v.geometry(world,v.frame,world.getGameTime());var known=v.frame.receivers().stream().map(BrewWire.Receiver::pos).toList();v.outputLevels.keySet().removeIf(p->!known.contains(p));}}
    public static void acceptStill(BrewWire.StillFrame f) {
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null) return;
        ensureWorld(m.level);
        FactorySkin.update(m.level,f);
        if (f.remove()) {
            STILLS.remove(f.anchor());
            return;
        }
        long now = m.level.getGameTime();
        StillView v = STILLS.get(f.anchor());
        if (v == null) {
            STILLS.put(f.anchor(), new StillView(f, now));
        } else {
            v.basePorts=f.receivers();f=merged(f,v.basePorts,v.extra);if(!f.shell().equals(v.frame.shell())||!f.vats().equals(v.frame.vats())||
                !java.util.Objects.equals(f.valvePos(),v.frame.valvePos())||f.frontFace()!=v.frame.frontFace())v.installedAt=now;
            if(now-v.lastGeometry>=40 || !f.shell().equals(v.frame.shell())||!f.pipes().equals(v.frame.pipes())||!f.vats().equals(v.frame.vats())||!java.util.Objects.equals(f.valvePos(),v.frame.valvePos())||!f.receivers().stream().map(BrewWire.Receiver::pos).toList().equals(v.frame.receivers().stream().map(BrewWire.Receiver::pos).toList()))v.geometry(m.level,f,now);
            if (f.stirNonce() != v.lastStirNonce) {
                v.lastStirNonce = f.stirNonce();
                v.stirPulse = 1.0f;
            }
            if (f.valveOpen() != v.frame.valveOpen()) {
                v.blastPulse = f.valveOpen() && (v.frame.pressure()>.035||v.frame.temp()>.3) ? 1.0f : 0f;
            }
            if (f.pressHits() != v.frame.pressHits()) {
                v.pressSlam = 1.0f;
                for(var core:v.basePorts)if(core.kind()==me.copimine.fabric.brew.BrewGraph.OUT_PRESS)
                    v.pressByCore.put(core.pos(),1f);
            }
            v.arrivals(f,now);
            v.frame = f;
            v.receivedTick = now;
        }
    }

    public static void acceptEvent(BrewWire.EventFrame f) {
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null) return;
        ensureWorld(m.level);
        long now = m.level.getGameTime();
        // Preserve the short rupture cue even when many installations vent at once.
        if(BURSTS.size()>=48&&(f.kind()==BrewWire.EV_DETONATE||f.kind()==BrewWire.EV_RUPTURE))BURSTS.removeFirst();
        if (BURSTS.size() < 48) {
            BURSTS.add(new Burst(f.kind(), f.pos(), f.tint(), f.power(), now));
        }
        // Trigger animated response on matching still view!
        for (StillView sv : STILLS.values()) {
            if (sv.frame.vats().contains(f.pos()) || sv.frame.anchor().equals(f.pos())
                || f.pos().equals(sv.frame.valvePos()) || sv.frame.receivers().stream().anyMatch(r->r.pos().equals(f.pos()))) {
                switch (f.kind()) {
                    case BrewWire.EV_STIR -> sv.stirPulse = 1.0f;
                    case BrewWire.EV_AUTO_STIR -> { sv.stirPulse = 1.0f; sv.autoStirPulse = 1.0f; }
                    case BrewWire.EV_VALVE_BLAST -> sv.blastPulse = 1.0f;
                    case BrewWire.EV_PRESS -> {if(f.power()>.5f){sv.pressSlam=1;sv.pressByCore.put(f.pos(),1f);}}
                    case BrewWire.EV_DROP_IN -> { sv.dropPulse = 1.0f; sv.dropTint = f.tint(); }
                    case BrewWire.EV_COMMISSION -> sv.commissionPulse = 1.0f;
                    case BrewWire.EV_DRAIN -> sv.drainPulse = 1.0f;
                    case BrewWire.EV_RUINED -> sv.blastPulse = Math.max(sv.blastPulse, 0.55f);
                }
            }
        }
    }

    /** Called once per frame from LabSteamWorldPass (GameRenderer#extract TAIL). */
    public static void updateShader(GameRenderer renderer, float partialTick, boolean draw) {
        var list = renderer.gameRenderState().requestedPostEffects;
        list.remove(STEAM_PASS);
        if (!draw) return;
        Minecraft m = Minecraft.getInstance();
        if (m == null || m.level == null || m.player == null || m.player.isSpectator() || !m.player.isAlive()) return;
        ensureWorld(m.level);

        double px = m.player.getX(), py = m.player.getEyeY(), pz = m.player.getZ();
        long now = m.level.getGameTime();
        float best = 0f;
        int bestTint = 0xDDE5DC;
        for (RoomView rv : ROOMS.values()) {
            if (now - rv.receivedTick > 140) continue;
            var f = rv.frame;
            if (px >= f.minX() - 1.2 && px <= f.maxX() + 2.2
                && py >= f.minY() - 0.8 && py <= f.maxY() + 1.8
                && pz >= f.minZ() - 1.2 && pz <= f.maxZ() + 2.2) {
                float height=(float)Math.clamp((py-f.minY())/Math.max(1.,f.ceilingY()-f.minY()),0.,1.);
                float d=rv.smoothDensity*(.74f+.26f*Math.min(1,height+rv.smoothDensity*.45f));
                if (d > best) {
                    best = d;
                    bestTint = f.mixTint();
                }
            }
        }
        // 4-block spatial signal replaces the coarse room-wide filter where supported.
        // Gray-brown distant haze, smooth in/out, keep UI and orientation clear.
        var air=BrewAirView.current();industrialAir=air==null?0f:1f;if(air!=null){best=Math.min(.70f,air.local()*.0075f);bestTint=0x938B7E;
            // A mild, short chromatic mirage only during native nausea in dense fumes; no flash, HUD warp or control change.
            if(air.local()>=58&&m.player.hasEffect(net.minecraft.world.effect.MobEffects.NAUSEA))bestTint=0x8B7995;
        }
        float scale = (float) m.options.screenEffectScale().get().doubleValue();
        double time=now+partialTick;
        double dt=lastRender<0?1:Math.clamp(time-lastRender,0,3);
        lastRender=time;
        shaderDensity+=(Math.clamp(best*scale,0f,1f)-shaderDensity)*(float)(1-Math.exp(-dt*.14));
        if(scale==0)shaderDensity=0;
        shaderTime = (float) ((now % 48000L + partialTick) * 0.05);
        int sr = ((bestTint >> 16) & 255), sg = ((bestTint >> 8) & 255), sb = (bestTint & 255);
        float shift=(float)(1.-Math.exp(-dt*.1));
        shaderTintR+=((sr*.35f+225f*.65f)/255f-shaderTintR)*shift;
        shaderTintG+=((sg*.35f+228f*.65f)/255f-shaderTintG)*shift;
        shaderTintB+=((sb*.35f+220f*.65f)/255f-shaderTintB)*shift;
        if (shaderDensity > 0.02f) {
            list.add(STEAM_PASS);
        }
    }
}
