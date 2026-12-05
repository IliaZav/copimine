"""Run the production ticker: 16-tick vents cannot work on a 20-tick timer."""
from pathlib import Path
import subprocess
from tests.test_boss_phase_damage_transaction_adapter import _method

ROOT = Path(__file__).resolve().parents[1]


def test_inferno_vents_get_full_warning_and_a_real_accepted_eruption(tmp_path):
    source = (ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java").read_text(encoding="utf-8")
    if "private void startArenaInfernoTicker(" in source:
        ticker = _method(source, "private void startArenaInfernoTicker(")
        ticker += "\n" + _method(source, "private void tickArenaInferno(")
    else:
        # Execute the existing scheduling block, without reproducing its timing logic.
        opening = source.index("final int[] elapsedTicks = {0};", source.index('"BOSS_SPELL_ARENA_INFERNO event="'))
        closing = source.index("    private void renderArenaInferno(", opening)
        ticker = "private void startArenaInfernoTicker(int durationTicks) {\n" + source[opening:closing]
    steam = _method(source, "private void spawnArenaInfernoSteamVents(")
    probe = tmp_path / "InfernoRuntimeCadenceProbe.java"
    probe.write_text(r'''
import java.util.*;
import me.copimine.endevent.domain.ArenaInfernoPolicy;
import me.copimine.endevent.domain.InfernoArenaLifecyclePolicy;
public class InfernoRuntimeCadenceProbe {
    enum EventPhase { BOSS_ACTIVE, VICTORY_PROCESSING }
    enum BossPhase { OVERLOAD, LAST_SEAL }
    enum Particle { CAMPFIRE_COSY_SMOKE, SMOKE, CLOUD, DRIPPING_LAVA }
    enum Sound { BLOCK_LAVA_AMBIENT, BLOCK_FIRE_EXTINGUISH }
    enum SoundCategory { HOSTILE }
    static class World {
        int lavaWarnings;
        void spawnParticle(Object... args) { if(args[0]==Particle.DRIPPING_LAVA)lavaWarnings++; }
        void playSound(Object... args) { }
        boolean isChunkLoaded(int x,int z){return true;}
    }
    enum Material { MAGMA_BLOCK, CRACKED_NETHER_BRICKS, CRACKED_POLISHED_BLACKSTONE_BRICKS;
        BlockData createBlockData(){return new BlockData();} }
    static class BlockData {
        @Override public boolean equals(Object other) { return other instanceof BlockData; }
        @Override public int hashCode() { return 0; }
    }    static Material infernoSurface(int x,int z){
        int tile = Math.floorMod(17 * x + 31 * z, 16);
        return tile < 9 ? Material.MAGMA_BLOCK : tile < 12
                ? Material.CRACKED_NETHER_BRICKS : Material.CRACKED_POLISHED_BLACKSTONE_BRICKS;
    }
    static class Location {
        Location add(double x,double y,double z) { this.x+=x; this.y+=y; this.z+=z; return this; }
        double x,y,z;
        double distanceSquared(Location other) { double dx=x-other.x, dy=y-other.y, dz=z-other.z; return dx*dx+dy*dy+dz*dz; }
    }
    static class Block {
        boolean burning;
        Location getLocation(){return new Location();}
        World getWorld(){return WORLD;}
        int getX(){return 0;}
        int getZ(){return 0;}
        BlockData getBlockData(){return new BlockData();}
    }
    static class Vector { Vector setY(double y){return this;} }
    static class LivingEntity { final UUID id=UUID.randomUUID(); UUID getUniqueId(){return id;} boolean isValid(){return true;}boolean isDead(){return false;} World getWorld(){return WORLD;} }
    static class Player extends LivingEntity {
        double health=20; int hits,impulses; boolean cancelled;
        Location getLocation(){return new Location();} double getHealth(){return health;}
        void damage(double amount,LivingEntity boss){hits++;if(!cancelled)health-=amount;}
        Vector getVelocity(){return new Vector();} void setVelocity(Vector v){impulses++;}
    }
    static class ArenaInfernoGeyserEffects {
        static int bursts;
        static int erupt(Player viewer, Location point) { bursts++; return 5; }
    }
    int accountedParticles;
    boolean isEventParticleViewer(Player viewer, Location point) { return true; }
    void recordParticleEmission(int count) { accountedParticles += count; }
    static final World WORLD=new World();
    static class BukkitTask { void cancel(){} }
    static class Scheduler {
        Runnable callback;long period;
        BukkitTask runTaskTimer(Object plugin,Runnable task,long delay,long period){
            this.callback=task;this.period=period;return new BukkitTask();
        }
    }
    static class Bukkit { static final Scheduler scheduler=new Scheduler();static Scheduler getScheduler(){return scheduler;} }
    final LivingEntity boss=new LivingEntity();final Player target=new Player();
    final List<Block> arenaInfernoBlocks=new ArrayList<>(List.of(new Block()));
    final long eventTickCounter=137;
    final long ARENA_INFERNO_VENT_PERIOD_TICKS=60;
    static class Registry {boolean owns(long g){return g==7;}}
    BukkitTask arenaInfernoTask;final Registry taskRegistry=null;
    String eventId="event";long generation=7,arenaInfernoSequence;
    EventPhase phase=EventPhase.BOSS_ACTIVE;BossPhase bossPhase=BossPhase.OVERLOAD;
    List<Location> arenaInfernoVentRoots=List.of();
    int floorCalls,rosterSize=1;boolean cleared,admitted=true;
    boolean protectedTarget;
    boolean isProtectedInfernoPlayer(Player player){return protectedTarget;}
    void presentInfernoVentColumn(Location point,int index,List<Player> viewers){}
    LivingEntity liveBoss(){return boss;}
    void clearArenaInferno(){arenaInfernoSequence++;cleared=true;}
    boolean isBossCombatRuntimeActive(LivingEntity boss){return true;}
    void renderArenaInferno(LivingEntity boss,int castTick,InfernoArenaLifecyclePolicy.Stage stage){floorCalls++;}
    void registerEncounterTask(BukkitTask task){ }
    List<Player> eventAudience(){return List.of(target);}
    List<Player> activeLivingPlayers(){return Collections.nCopies(rosterSize,target);}
    boolean isActiveBossParticipant(Player p){return admitted;}
    boolean isTestBoss(LivingEntity e){return false;}
    boolean applyBossAbilityDamage(LivingEntity b,Player p,double amount){double before=p.health;p.damage(amount,b);return p.health<before;}
    // Phase 4 (contract 14.x) adapter stubs: the ticker now asks the lifecycle
    // policy for its cast stage and advances the outward heat wave.
    InfernoArenaLifecyclePolicy.Stage arenaInfernoStage=new InfernoArenaLifecyclePolicy.Stage(400,20,60,200);
    java.util.Map<me.copimine.endevent.domain.HazardPlanner.Point,String> arenaInfernoOriginalBlocks=new java.util.LinkedHashMap<>();
    java.util.Map<me.copimine.endevent.domain.HazardPlanner.Point,Block> arenaInfernoSafeBlocks=new java.util.LinkedHashMap<>();
    java.util.Map<me.copimine.endevent.domain.HazardPlanner.Point,Block> arenaInfernoPermanentSafeBlocks=new java.util.LinkedHashMap<>();
    java.util.Set<me.copimine.endevent.domain.HazardPlanner.Point> arenaInfernoHeatCells=new java.util.LinkedHashSet<>();
    static final int INFERNO_HEAT_STEP_TICKS=5;
    static final int INFERNO_PREPARE_TICKS=20;
    static final int INFERNO_SAFE_CELL_SPACING=3;
    static final long INFERNO_CYCLE_SEED=7919L;
    InfernoArenaLifecyclePolicy.Stage infernoStage(int durationTicks){
        return new InfernoArenaLifecyclePolicy.Stage(durationTicks,INFERNO_PREPARE_TICKS,
                InfernoArenaLifecyclePolicy.DEFAULT_HEATING_TICKS,
                Math.max(1,durationTicks-INFERNO_PREPARE_TICKS
                        -InfernoArenaLifecyclePolicy.DEFAULT_HEATING_TICKS
                        -InfernoArenaLifecyclePolicy.COOLING_TICKS));
    }
    private boolean applyInfernoBurningBlock(Block block) { return block != null; }
    Block infernoBlockFor(InfernoArenaLifecyclePolicy.Cell cell){return new Block();}
    java.util.List<InfernoArenaLifecyclePolicy.Cell> blocksByCellSnapshot(){return new java.util.ArrayList<>(arenaInfernoHeatCells.stream().map(p->new InfernoArenaLifecyclePolicy.Cell(p.x(),p.z())).toList());}
    int coreX=0,coreZ=0;
    double arenaRadius(){return 8.0;}
    double boundedCombatRadius(double r){return r;}
    java.util.List<InfernoArenaLifecyclePolicy.Cell> heatedInfernoCells(java.util.Set<InfernoArenaLifecyclePolicy.Cell> cells,double progress){return new java.util.ArrayList<>(cells);}
    // N23-P1-09 adds a bounded infernal pack that shares this one cast. Its own
    // window/roster policy is covered by InfernoMobWindowPolicyTest and
    // InfernoSceneryPolicyTest; this probe pins ONLY the vent cadence, so the
    // pack tick is a no-op here and cannot alter the eruption receipts below.
    void tickInfernoPack(LivingEntity boss,int castTick){ }
    void advanceOverloadScenery(LivingEntity boss,double heat){ }
    void publishInfernoFront(Location at,int castTick){ }
    Location coreCombatAnchorLocation(){return new Location();}
    // Owner request (V6 Phase 4): the cold patches relocate on the decay
    // policy's hp-scaled cadence. This probe pins ONLY the vent cadence, so the
    // relocation seam is declared with the real field shape but stays a no-op
    // here; InfernoDecayPolicyTest owns the relocation behaviour.
    long arenaInfernoRelocateIntervalTicks=me.copimine.endevent.domain.InfernoDecayPolicy.FULL_HEALTH_RELOCATE_TICKS;
    int arenaInfernoLastRelocateTick=-1_000_000;
    double bossHealthFraction(LivingEntity boss){return 0.5D;}
    void relocateInfernoSafeCells(double hpFraction,long castTick){
        arenaInfernoLastRelocateTick=(int)castTick;
    }
''' + ticker + "\n" + steam + r'''
    static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
    public static void main(String[] args){
        var p=new InfernoRuntimeCadenceProbe();
        p.startArenaInfernoTicker(120);
        check(Bukkit.scheduler.period==1,"vent ERUPT at tick16 is unreachable from the 20-tick scheduler");
        for(int tick=0;tick<16;tick++)Bukkit.scheduler.callback.run();
        check(p.arenaInfernoVentRoots.size()==1,"the warned vent root was not published");
        check(p.target.hits==0,"a cast inherited a global-clock eruption without its full warning");
        check(ArenaInfernoGeyserEffects.bursts==0,"a geyser erupted during the warning");
        Bukkit.scheduler.callback.run();
        check(p.target.hits==1 && p.target.impulses==1,"the first warned eruption never hit");
        check(ArenaInfernoGeyserEffects.bursts==1 && p.accountedParticles==5,
                "the eruption did not publish and account exactly one geyser burst");
        for(int tick=17;tick<60;tick++)Bukkit.scheduler.callback.run();
        check(p.target.hits==1 && p.floorCalls==3,"floor cadence or single-eruption receipt changed");
        check(ArenaInfernoGeyserEffects.bursts==1,"the visual burst repeated during recovery");
        p.target.cancelled=true;
        for(int tick=60;tick<=76;tick++)Bukkit.scheduler.callback.run();
        check(p.target.hits==2 && p.target.impulses==1,"cancelled steam damage still launched the player");
        // Master V7 §22.3: the inferno is the OVERLOAD environment from 45% to
        // 30% HP, not a fixed 400-tick cast. It must stay live well past the
        // authored heat cycle and end only when the phase ends.
        for(int tick=77;tick<120;tick++)Bukkit.scheduler.callback.run();
        check(!p.cleared,"the phase-long inferno restored before the phase ended");
        Bukkit.scheduler.callback.run();
        check(p.floorCalls==7,"the tick-120 floor frame was dropped");
        check(!p.cleared,"the phase-long inferno restored at its 120-tick cycle");
        Bukkit.scheduler.callback.run();
        check(p.floorCalls==7,"the floor cadence drifted past the cycle");
        p.bossPhase=BossPhase.LAST_SEAL;
        Bukkit.scheduler.callback.run();
        check(p.cleared,"leaving OVERLOAD must retire the phase-long inferno");
        var viewer=new InfernoRuntimeCadenceProbe();viewer.admitted=false;
        viewer.startArenaInfernoTicker(120);
        for(int tick=0;tick<=16;tick++)Bukkit.scheduler.callback.run();
        check(viewer.target.hits==0 && viewer.target.impulses==0,"a nearby nonparticipant was hit by an event vent");
        var sheltered=new InfernoRuntimeCadenceProbe();sheltered.protectedTarget=true;
        sheltered.startArenaInfernoTicker(120);
        for(int tick=0;tick<=16;tick++)Bukkit.scheduler.callback.run();
        check(sheltered.target.hits==0 && sheltered.target.impulses==0,"a vent reached into a safe cell");
        var replacement=new InfernoRuntimeCadenceProbe();replacement.startArenaInfernoTicker(120);
        Runnable stale=Bukkit.scheduler.callback;
        replacement.clearArenaInferno();replacement.cleared=false;replacement.startArenaInfernoTicker(120);
        stale.run();
        check(replacement.floorCalls==0&&!replacement.cleared,"old Inferno callback damaged or cleared a replacement cast");
        Bukkit.scheduler.callback.run();check(replacement.floorCalls==1,"replacement Inferno lost its ticker");
        replacement.bossPhase=BossPhase.LAST_SEAL;Bukkit.scheduler.callback.run();
        check(replacement.cleared&&replacement.floorCalls==1,"phase change retained old magma damage");
        var roster=new InfernoRuntimeCadenceProbe();
        roster.arenaInfernoBlocks.add(new Block());roster.arenaInfernoBlocks.add(new Block());
        WORLD.lavaWarnings=0;
        roster.startArenaInfernoTicker(120);Bukkit.scheduler.callback.run();
        check(WORLD.lavaWarnings==1,"one lava warning is sent at the start of the cycle");
        roster.rosterSize=9;
        Location warned = roster.arenaInfernoVentRoots.getFirst();
        roster.arenaInfernoBlocks.addFirst(new Block());
        for(int tick=1;tick<=16;tick++)Bukkit.scheduler.callback.run();
        check(roster.arenaInfernoVentRoots.getFirst()==warned,"heating moved an already warned vent");
        check(roster.target.hits==1,"roster growth introduced unwarned eruption points");
        // The vent cadence and the simultaneous-vent budget now come from
        // InfernoArenaLifecyclePolicy (contract 14.3), and the budget is
        // re-read once per VENT_PERIOD_TICKS in a single callback: the warning
        // cycle at tick 60 still runs on the roster seen at tick 0.
        for(int tick=17;tick<=76;tick++)Bukkit.scheduler.callback.run();
        check(roster.target.hits==3,"next warning cycle did not adopt the updated roster");
        check(WORLD.lavaWarnings==3,"lava warnings did not match the next cycle's vent count");
        var full=new InfernoRuntimeCadenceProbe();
        full.startArenaInfernoTicker(400);
        // Master V7 §22.3: the 400-tick stage is only one heat cycle. The
        // environment must continue while OVERLOAD is live and retire only on
        // the phase change, which is what the owner saw missing in playtest.
        for(int tick=0;tick<400;tick++)Bukkit.scheduler.callback.run();
        check(!full.cleared,"the phase-long inferno ended at its authored 400-tick cycle");
        full.bossPhase=BossPhase.LAST_SEAL;
        Bukkit.scheduler.callback.run();
        check(full.cleared,"the inferno outlived OVERLOAD");
    }
}
''', encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", "-sourcepath", str(ROOT / "copimine-end-event/src"),
                             "-d", str(tmp_path), str(probe)], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
    result = subprocess.run(["java", "-cp", str(tmp_path), "InfernoRuntimeCadenceProbe"], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
