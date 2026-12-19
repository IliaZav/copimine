package me.copimine.fabric.event;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class LastSealTerrainContractTest {
    private static void require(boolean actual, String message) {
        if (!actual) throw new AssertionError(message);
    }

    private static double floor(double x, double z, double near) { return 64; }

    public static void main(String[] args) {
        require(LastSealTerrain.openLane(new Vec3(0, 64, 0), 34, 0,
            LastSealTerrainContractTest::floor), "flat open floor supports the full marked corridor");
        require(!LastSealTerrain.openLane(new Vec3(0, 64, 0), 34, 0,
            (x,z,near) -> x >= 9.91 && x <= 10.91 ? Double.NaN : 64),
            "one-block hole between old radial probes invalidates the lane");
        require(!LastSealTerrain.openLane(new Vec3(0, 64, 0), 34, 0,
            (x,z,near) -> Math.abs(z) > .42 && x >= 10 && x <= 12 ? Double.NaN : 64),
            "a one-player choke cannot masquerade as a two-block escape route");
        require(LastSealTerrain.openLane(new Vec3(0, 64, 0), 34, 0,
            (x,z,near) -> x >= 10 && x <= 14 ? 64.5 : 64), "half slabs preserve a continuous deck");
        require(!LastSealTerrain.openLane(new Vec3(0, 64, 0), 34, 0,
            (x,z,near) -> x >= 10 ? 67 : 64), "an unrelated upper deck is rejected");
        require(LastSealTerrain.sameRingDeck(64,64.5), "same ring deck admits slabs");
        require(!LastSealTerrain.sameRingDeck(64,67), "visible ring is not projected onto another deck");

        StringBuilder visited = new StringBuilder();
        require(!LastSealTerrain.loadedBox(new AABB(15.6,64,-0.3,18.3,67,0.3),
            (x,z) -> { visited.append(x).append('/').append(z).append(' '); return x != 0 || z != -1; }),
            "all columns at the origin and destination must be loaded");
        require(visited.toString().startsWith("0/-1"), "checks the side of the swept box before the end chunk");
        require(LastSealTerrain.loadedBox(new AABB(15.6,64,15.7,16.3,67,16.4),(x,z)->true),
            "loaded diagonal spans may cross a chunk corner");

        require(LastSealTerrain.loadedLine(new Vec3(2,64,2),new Vec3(42,64,42),
            (x,z)->Math.abs(x-z)<=1), "distant rectangle corners are irrelevant to the warned beam");
        require(!LastSealTerrain.loadedLine(new Vec3(2,64,2),new Vec3(42,64,42),
            (x,z)->x!=1 || z!=1), "a missing traversed chunk terminates the beam safely");

        Vec3 start = new Vec3(0, 65.2, 0);
        AABB body = new AABB(-.3, 65.2, -.3, .3, 67, .3);
        Vec3 outward = new Vec3(1, 0, 0);
        var flat = new LastSealTerrain.ThrowSpace() {
            public boolean available(AABB volume) { return true; }
            public boolean free(AABB volume) { return volume.minY >= 64 - .0001; }
            public double landing(double x,double z,double belowY,double aboveY) { return 64; }
        };
        var longThrow = LastSealTerrain.bestThrow(start,body,outward,flat);
        require(longThrow != null && longThrow.distance() >= 18 && longThrow.distance() <= 26,
            "clear deck selects a genuinely long safe trajectory");
        var ceiling = new LastSealTerrain.ThrowSpace() {
            public boolean available(AABB volume) { return volume.maxX < 24; }
            public boolean free(AABB volume) { return volume.minY >= 64 - .0001 && volume.maxY <= 69.55; }
            public double landing(double x,double z,double belowY,double aboveY) { return 64; }
        };
        var shorter = LastSealTerrain.bestThrow(start,body,outward,ceiling);
        require(shorter != null && shorter.distance() < longThrow.distance() && shorter.velocity().y < longThrow.velocity().y,
            "low ceiling or boundary selects the best safe lower alternative");
        var noLanding = new LastSealTerrain.ThrowSpace() {
            public boolean available(AABB volume) { return true; }
            public boolean free(AABB volume) { return volume.minY >= 64 - .0001; }
            public double landing(double x,double z,double belowY,double aboveY) { return Double.NaN; }
        };
        require(LastSealTerrain.bestThrow(start,body,outward,noLanding)==null,
            "descending collision alone is not proof of a landing");
        require(LastSealTerrain.beamLimit(13, 30) == 13,
            "removed cover does not expand beyond the announced ray");
        require(LastSealTerrain.beamLimit(13, 5) == 5,
            "new cover shortens the original warned path");
        require(LastSealTerrain.beamLimit(13, Double.NaN) == 0,
            "invalid terrain cannot become a damaging beam");
        require(LastSealTerrain.beamFromOrigin(13,1.5)==11.5,
            "a 1.5m forward animation cannot advance the warned world endpoint");
        require(LastSealTerrain.beamFromOrigin(13,-1.5)==14.5,
            "a backwards animation still ends at the original world projection");
        require(LastSealTerrain.beamFromOrigin(LastSealTerrain.beamLimit(13,5),1.5)==3.5,
            "cover shortens the warning plane even while the socket moves");
        require(LastSealTerrain.beamFromOrigin(5,6)==0 && LastSealTerrain.beamFromOrigin(13,Double.NaN)==0,
            "a frame past the plane, or indeterminate geometry, cannot damage");
        System.out.println("LAST_SEAL_TERRAIN_CONTRACT_PASS");
    }
}
