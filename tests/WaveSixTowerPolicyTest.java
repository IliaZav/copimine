import me.copimine.endevent.domain.RiftRamPolicy;
import me.copimine.endevent.domain.WaveSixForgePolicy;
import me.copimine.endevent.domain.WaveSixTowerPolicy;
import me.copimine.endevent.domain.WaveSixTowerPolicy.Phase;
import me.copimine.endevent.domain.WaveSixTowerPolicy.Tier;

/**
 * The main Rift Ram tower as one building with four readable levels.
 *
 * <p>§6.4–§6.7 describe the tower by what is still working after each accepted
 * collision, so the rules must be a single ladder: cannons die on the first hit,
 * the yard stops on the second, and the third brings the building down while a
 * surviving marksman keeps fighting on the floor. Reordering those stages or
 * letting a disabled level keep attacking would silently undo the encounter.</p>
 */
public final class WaveSixTowerPolicyTest {
    private static int checks;

    private WaveSixTowerPolicyTest() {
    }

    public static void main(String[] args) {
        fourReadableTiers();
        tierHeightsFitTheTower();
        stageOneKillsOnlyTheCannons();
        stageTwoStopsTheYardAndSpillsTheForge();
        stageThreeCollapsesEverything();
        theStructureCapIsSix();
        theWallProfileIsInsideTheSpecification();
        theLavaNetworkIsNotADecorativePuddle();
        theFourCannonsPointOutward();
        aTelegraphedVolleySurvivesASkippedReleaseTick();
        theForgeSurfaceIsOnlyUnderFeetNearTheFloor();
        System.out.println("WaveSixTowerPolicyTest: PASS (" + checks + " checks)");
    }

    private static void fourReadableTiers() {
        check("there are exactly four levels",
                Tier.values().length == 4);
        check("the forge sits at the bottom",
                WaveSixTowerPolicy.tierBottom(Tier.FORGE) == 0.0D);
        check("the construction yard is above the forge",
                WaveSixTowerPolicy.tierBottom(Tier.CONSTRUCTION)
                        == WaveSixTowerPolicy.FORGE_TOP);
        check("the cannon deck is above the yard",
                WaveSixTowerPolicy.tierBottom(Tier.CANNON)
                        == WaveSixTowerPolicy.CONSTRUCTION_TOP);
        check("the marksman platform is the top level",
                WaveSixTowerPolicy.tierBottom(Tier.PLATFORM)
                        == WaveSixTowerPolicy.CANNON_TOP);
    }

    private static void tierHeightsFitTheTower() {
        double total = 0.0D;
        for (Tier tier : Tier.values()) {
            check("tier " + tier + " has a positive height",
                    WaveSixTowerPolicy.tierHeight(tier) > 0.0D);
            total += WaveSixTowerPolicy.tierHeight(tier);
        }
        check("the four levels fill the final tower exactly",
                Math.abs(total - RiftRamPolicy.FINAL_PILLAR_HEIGHT) < 1.0E-6D);
        check("the tower stays inside the 16-18 block silhouette",
                total >= 16.0D && total <= 18.0D);
    }

    private static void stageOneKillsOnlyTheCannons() {
        Phase phase = WaveSixTowerPolicy.phase(1);
        check("the first hit is CANNONS_DOWN", phase == Phase.CANNONS_DOWN);
        check("the cannon deck is dead", !WaveSixTowerPolicy.cannonsActive(phase));
        check("the yard still builds", WaveSixTowerPolicy.constructionActive(phase));
        check("the forge is still hot", WaveSixTowerPolicy.forgeActive(phase));
        check("the platform is still occupied", WaveSixTowerPolicy.tierActive(phase, Tier.PLATFORM));
    }

    private static void stageTwoStopsTheYardAndSpillsTheForge() {
        Phase phase = WaveSixTowerPolicy.phase(2);
        check("the second hit is WORKS_DOWN", phase == Phase.WORKS_DOWN);
        check("the yard is dead", !WaveSixTowerPolicy.constructionActive(phase));
        check("no new structure may be admitted",
                !WaveSixTowerPolicy.mayBuild(phase, 0));
        check("the forge releases its final spill",
                WaveSixTowerPolicy.forgeRadius(phase) > WaveSixTowerPolicy.FORGE_RADIUS);
        check("the platform is still up until the collapse",
                WaveSixTowerPolicy.tierActive(phase, Tier.PLATFORM));
    }

    private static void stageThreeCollapsesEverything() {
        Phase phase = WaveSixTowerPolicy.phase(3);
        check("the third hit is COLLAPSED", phase == Phase.COLLAPSED);
        for (Tier tier : Tier.values()) {
            check("tier " + tier + " is off after the collapse",
                    !WaveSixTowerPolicy.tierActive(phase, tier));
        }
        check("the forge no longer burns",
                WaveSixTowerPolicy.forgeRadius(phase) == 0.0D
                        && WaveSixTowerPolicy.forgeDamage(phase) == 0.0D);
        check("the yard cannot resurrect a wall",
                !WaveSixTowerPolicy.mayBuild(phase, 0));
    }

    private static void theStructureCapIsSix() {
        check("the starting set is five", WaveSixTowerPolicy.initialStructureBudget() == 5);
        check("the hard cap is six", WaveSixTowerPolicy.MAX_STRUCTURES == 6);
        check("five structures may still grow",
                WaveSixTowerPolicy.mayBuild(Phase.INTACT, 5));
        check("six structures may not grow",
                !WaveSixTowerPolicy.mayBuild(Phase.INTACT, 6));
        check("a disabled yard admits nothing",
                !WaveSixTowerPolicy.mayBuild(Phase.WORKS_DOWN, 0));
    }

    private static void theWallProfileIsInsideTheSpecification() {
        boolean lengths = true, lifetimes = true;
        for (int slot = 0; slot < WaveSixTowerPolicy.MAX_STRUCTURES; slot++) {
            int length = WaveSixTowerPolicy.wallLength(slot);
            lengths &= length >= WaveSixTowerPolicy.WALL_MIN_LENGTH
                    && length <= WaveSixTowerPolicy.WALL_MAX_LENGTH;
            int lifetime = WaveSixTowerPolicy.wallLifetimeTicks(slot);
            lifetimes &= lifetime >= WaveSixTowerPolicy.WALL_LIFETIME_MIN_TICKS
                    && lifetime <= WaveSixTowerPolicy.WALL_LIFETIME_MAX_TICKS;
        }
        check("walls are 5-8 blocks long", lengths);
        check("walls stand 12-18 s", lifetimes);
        check("both wall and turret lie inside the cap",
                WaveSixTowerPolicy.WALL_HEIGHT >= 3
                        && WaveSixTowerPolicy.TURRET_HEIGHT >= 5
                        && WaveSixTowerPolicy.TURRET_HEIGHT <= 7);
    }

    private static void theLavaNetworkIsNotADecorativePuddle() {
        check("the forge has 4-5 main channels",
                WaveSixTowerPolicy.FORGE_CHANNELS >= 4
                        && WaveSixTowerPolicy.FORGE_CHANNELS <= 5);
        check("the forge has 8-12 branches",
                WaveSixTowerPolicy.FORGE_BRANCHES >= 8
                        && WaveSixTowerPolicy.FORGE_BRANCHES <= 12);
        check("the intact surface reaches past the tower base",
                WaveSixTowerPolicy.FORGE_RADIUS > 3.5D);
    }

    private static void theFourCannonsPointOutward() {
        double[][] offsets = WaveSixTowerPolicy.cannonOffsets();
        check("there are four cannon muzzles", offsets.length == WaveSixTowerPolicy.CANNON_COUNT);
        boolean cardinal = true, spread = true;
        for (int index = 0; index < offsets.length; index++) {
            cardinal &= Math.abs(Math.abs(offsets[index][0]) - WaveSixTowerPolicy.CANNON_MUZZLE_OFFSET) < 1.0E-9D
                    || Math.abs(Math.abs(offsets[index][1]) - WaveSixTowerPolicy.CANNON_MUZZLE_OFFSET) < 1.0E-9D;
            for (int other = index + 1; other < offsets.length; other++) {
                spread &= Math.abs(offsets[index][0] - offsets[other][0]) > .1D
                        || Math.abs(offsets[index][1] - offsets[other][1]) > .1D;
            }
        }
        check("each muzzle sits on its own side", cardinal);
        check("no two cannons share a side", spread);
        check("a volley never addresses more targets than muzzles",
                WaveSixTowerPolicy.CANNON_MAX_TARGETS <= WaveSixTowerPolicy.CANNON_COUNT);
        check("cannons warn before the core is released",
                WaveSixTowerPolicy.CANNON_WARNING_TICKS > 0
                        && WaveSixTowerPolicy.CANNON_WARNING_TICKS < WaveSixTowerPolicy.CANNON_COOLDOWN_TICKS);
    }

    private static void aTelegraphedVolleySurvivesASkippedReleaseTick() {
        int warning = WaveSixTowerPolicy.CANNON_WARNING_TICKS;
        check("an armed waggle stays silent inside the warning window",
                !WaveSixTowerPolicy.cannonReleaseDue(warning - 1, true));
        check("an armed waggle fires on the exact release tick",
                WaveSixTowerPolicy.cannonReleaseDue(warning, true));
        // The forge rescue returns before the tower ticks, so a waggle can be
        // observed one or more ticks late; it must still fire once.
        check("a late release still fires",
                WaveSixTowerPolicy.cannonReleaseDue(warning + 1, true)
                        && WaveSixTowerPolicy.cannonReleaseDue(warning + 48, true));
        check("a cleared waggle never fires an empty volley",
                !WaveSixTowerPolicy.cannonReleaseDue(warning, false)
                        && !WaveSixTowerPolicy.cannonReleaseDue(warning + 48, false));
    }

    private static void theForgeSurfaceIsOnlyUnderFeetNearTheFloor() {
        Phase intact = Phase.INTACT;
        // Channel 0 runs along +x from the tower foot, so (12, 0) is its middle:
        // two blocks deep, which is exactly where a party member falls.
        check("a channel point burns while standing in it",
                WaveSixTowerPolicy.onForgeSurface(intact, 21.0D, 0.0D, -1.0D));
        check("the dry bank beside a channel is cold",
                WaveSixTowerPolicy.onForgeSurface(intact, 21.0D, 3.1D, 0.0D) == false);
        check("a point between two channels is cold",
                !WaveSixTowerPolicy.onForgeSurface(intact, 10.6D, 5.6D, 0.0D));
        check("under the tower is cold",
                !WaveSixTowerPolicy.onForgeSurface(intact, 1.0D, 0.0D, 0.0D));
        check("outside the network is cold",
                !WaveSixTowerPolicy.onForgeSurface(intact, 40.0D, 0.0D, 0.0D));
        check("a player standing on a wall is not burned",
                !WaveSixTowerPolicy.onForgeSurface(intact, 21.0D, 0.0D, 3.0D));
        check("a bridge stays dry",
                !WaveSixTowerPolicy.onForgeSurface(intact,
                        WaveSixForgePolicy.bridgeRects()[0][0],
                        WaveSixForgePolicy.bridgeRects()[0][1], -1.0D));
        check("an invalid sample is cold",
                !WaveSixTowerPolicy.onForgeSurface(intact, Double.NaN, 0.0D, 0.0D));
    }

    private static void check(String label, boolean condition) {
        checks++;
        if (!condition) {
            throw new AssertionError("WaveSixTowerPolicy: " + label);
        }
    }
}
