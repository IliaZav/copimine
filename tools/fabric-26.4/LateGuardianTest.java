package me.copimine.fabric.event;

import net.minecraft.world.phys.Vec3;

public final class LateGuardianTest {
    private static void must(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args) {
        var arena=new ArenaConfig("minecraft:overworld",0,70,0,30,0,70,0);
        var target=new Vec3(8,70,0);
        var fissure=LateGuardianGeometry.fissure(target,0,arena,(x,z)->70);
        must(fissure.size()==7,"both planned arms visible");
        must(fissure.stream().filter(vent->vent.delay()==0).count()==3,"first contact three linked mouths");
        must(fissure.stream().filter(vent->vent.delay()==14).count()==4,"one staggered branch each side of both exits");
        must(LateGuardianGeometry.insideVent(target,fissure.getFirst().base()),"still target really within danger");
        for(double direction:new double[]{-1,1}){
            var dodge=target.add(3.1*direction,0,0);
            must(fissure.stream().noneMatch(v->LateGuardianGeometry.insideVent(dodge,v.base())),"either axial dodge stays safe");
        }
        must(fissure.stream().noneMatch(v->LateGuardianGeometry.insideVent(target.add(0,5,0),v.base())),"no invisible overhead damage");
        var edge=LateGuardianGeometry.fissure(new Vec3(28.5,70,0),0,arena,(x,z)->x<27?70:Double.NaN);
        must(edge.stream().allMatch(v->arena.distanceSqr(v.base().x,v.base().z)<28*28),"hazards cannot extend off arena");
        var from=new Vec3(24,72,0);
        var out=LateGuardianGeometry.arenaEnd(from,new Vec3(1,0,0),arena,64);
        must(Math.abs(out.x-30)<1e-8,"ray facing the rim must stop in six blocks");
        var in=LateGuardianGeometry.arenaEnd(from,new Vec3(-1,0,0),arena,64);
        must(Math.abs(in.x+30)<1e-8,"same edge facing center has 54 blocks");
        var diag=LateGuardianGeometry.arenaEnd(from,new Vec3(0,.1,1).normalize(),arena,64);
        must(Math.abs(arena.distanceSqr(diag.x,diag.z)-900)<1e-6,"vertical angle preserves circular boundary");
        var outside=new Vec3(31,70,0);
        must(outside.equals(LateGuardianGeometry.arenaEnd(outside,new Vec3(1,0,0),arena,64)),"unsafe muzzle cannot emit across world");
        must(LastSealClock.BEAM_ACTIVE==400 && LastSealController.Family.BEAM.cooldown==2400,"do not rebalance the long beam by accident");
        var root=new RunState.LiveRoot(-12.4,70,9.5,31.25f,2,75);
        must(root.equals(RunState.LiveRoot.decode(root.encode())),"persist actual wounded root and delay");
        boolean rejected=false;
        try{RunState.LiveRoot.decode("9,70,0,NaN,2,75");}catch(IllegalArgumentException ex){rejected=true;}
        must(rejected,"bad root HP must never invent a shield");
        System.out.println("LateGuardianTest PASS fork=true bothExits=true rim=true beam400_2400=true woundedRoot=true");
    }
}
