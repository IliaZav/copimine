package me.copimine.endevent;

import java.util.List;
import java.util.UUID;
import me.copimine.client.EndRiftTentacleAnimator;
import me.copimine.endevent.domain.KaguneGuardianFightPolicy;
import me.copimine.protocol.KaguneRingFrame;
import me.copimine.endevent.domain.TentacleAnimationPolicy;
import me.copimine.endevent.runtime.PermanentKaguneRig;
import me.copimine.endevent.runtime.MobileKaguneSweep;
import me.copimine.endevent.runtime.PermanentKaguneRig.Section;
import org.bukkit.Location;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PermanentKaguneRigTest {
    private static final UUID ID = UUID.fromString("6add9829-a532-40dc-a7da-af80c24acb7b");
    private static final Location ROOT = new Location(null, 60.5, 90.0, -20.5, 40.0F, 0.0F);

    @Test void visibleSegmentsAreIndividuallyAimableFromEitherSide() {
        List<Section> sections = PermanentKaguneRig.sample(ROOT, ID, "READY", 60, 140);
        assertEquals(6, sections.size());
        for (int index = 0; index < sections.size(); index++) {
            Section section = sections.get(index);
            assertEquals(index, section.index());
            Vector center = section.sectionCenter();
            Vector front = center.clone().add(new Vector(2, 0, 0));
            Vector back = center.clone().add(new Vector(-2, 0, 0));
            assertTrue(section.intersects(front, back), "aim misses section " + index);
            assertTrue(section.intersects(back, front), "reverse aim misses section " + index);
            assertFalse(section.intersects(front.clone().add(new Vector(0, 0, 4)),
                    back.clone().add(new Vector(0, 0, 4))));
            double size = section.carrierScale() * PermanentKaguneRig.SLIME_SIZE_ONE_WIDTH;
            Location feet = section.carrierFeet(ROOT);
            assertEquals(center.getY(), feet.getY() + size / 2.0D, 1.0E-6D);
            assertTrue(size + 1.0E-8D >= section.bounds().getHeight());
            assertTrue(size < 4.0D, "proxy is too large for section " + index);
        }
        double visibleHeight = sections.getLast().bounds().getMaxY() - ROOT.getY();
        assertTrue(visibleHeight >= 8.0D && visibleHeight <= 10.5D);
    }

    @Test void idlePhaseAndCommittedMotionMoveTheActualTip() {
        Vector idle = tip("READY", 0);
        assertTrue(List.of(35L, 70L, 105L).stream()
                .anyMatch(age -> idle.distance(tip("READY", age)) > 0.1D));
        assertEquals(0.0D, idle.distance(tip("READY", 140)), 1.0E-6D);
        assertTrue(tip("SMALL_STRIKE", 0).distance(tip("SMALL_STRIKE", 8)) > 0.1D);
    }

    @Test void onlyAPhysicalStrikePoseReachesThePlayerInFront() {
        var attack = KaguneGuardianFightPolicy.Attack.THRUST;
        var phase = TentacleAnimationPolicy.State.SMALL_STRIKE;
        var target = new BoundingBox(-.3, 0, 3.2, .3, 1.8, 3.8);
        var jumped = target.clone().shift(0, 3, 0);
        var side = target.clone().shift(2, 0, 0);
        var behind = target.clone().shift(0, 0, -7);
        var root = new Location(null, 0, 0, 0, KaguneGuardianFightPolicy.permanentModelYaw(0F), 0F);
        assertFalse(strikeTouches(PermanentKaguneRig.sample(root, ID, "SMALL_STRIKE", 4, 10), target));
        root.setPitch(KaguneGuardianFightPolicy.strikePitch(attack, phase, 4L, 10));
        var contact = PermanentKaguneRig.sample(root, ID, "SMALL_STRIKE", 4, 10);
        assertTrue(strikeTouches(contact, target));
        assertFalse(strikeTouches(contact, jumped));
        assertFalse(strikeTouches(contact, side));
        assertFalse(strikeTouches(contact, behind));
    }

    @Test void spinKeepsEveryJointVisibleAndInsideBothAdjacentSegments() {
        var attack = KaguneGuardianFightPolicy.Attack.SPIN;
        var states = List.of(TentacleAnimationPolicy.State.SMALL_WINDUP,
                TentacleAnimationPolicy.State.SMALL_STRIKE, TentacleAnimationPolicy.State.SMALL_RECOVERY);
        var durations = List.of(attack.windupTicks(), KaguneGuardianFightPolicy.SPIN_ACTIVE_TICKS,
                KaguneGuardianFightPolicy.SPIN_RECOVERY_TICKS);
        for (int phase = 0; phase < states.size(); phase++) {
            var state = states.get(phase);
            int length = durations.get(phase);
            for (int tick = 0; tick < length; tick++) {
                float yaw = 180F + (phase == 1 ? (float) KaguneGuardianFightPolicy.spinYawOffset(tick, length) : 0F);
                float pitch = KaguneGuardianFightPolicy.strikePitch(attack, state, tick, length);
                var sections = PermanentKaguneRig.sample(new Location(null, 0D, 0D, 0D, yaw, pitch),
                        ID, TentacleAnimationPolicy.wireName(state), tick, length);
                for (int i = 1; i < sections.size(); i++) {
                    var previous = sections.get(i - 1);
                    var next = sections.get(i);
                    var low = previous.min();
                    var high = previous.max();
                    var joint = previous.transform().transformPosition(new Vector3f(
                            (low.x() + high.x()) * .5F, high.y() - (high.y() - low.y()) * .14F,
                            (low.z() + high.z()) * .5F));
                    assertTrue(joint.y() > 0F, "joint hidden by floor");
                    var local = new Matrix4f(next.transform()).invert().transformPosition(joint);
                    assertTrue(local.x() > next.min().x() && local.x() < next.max().x()
                            && local.y() > next.min().y() && local.y() < next.max().y()
                            && local.z() > next.min().z() && local.z() < next.max().z(), "open joint");
                }
            }
        }
    }

    @Test void mobileSweepReachesNearTheAdvertisedRimInEachQuadrant() {
        Location root = new Location(null, 0, 0, 0, 180F, 0F);
        for (double[] point : new double[][]{{5.7, 0}, {-5.7, 0}, {0, 5.7}, {0, -5.7}}) {
            double x = point[0], z = point[1];
            var body = new BoundingBox(x - .3, 0, z - .3, x + .3, 1.8, z + .3);
            boolean touched = false;
            for (int sample = 0; sample <= MobileKaguneSweep.ACTIVE * 6; sample++) {
                if (strikeTouches(MobileKaguneSweep.activePose(root, ID, sample / 6D), body)) {
                    touched = true;
                    break;
                }
            }
            assertTrue(touched, "physical sweep failed to reach its rim at " + x + ", " + z);
        }
    }

    @Test void circularSweepKeepsAHighVisibleCrest() {
        Location root = new Location(null, 0, 0, 0, 180F, 0F);
        double crest = 0D;
        for (int tick = 0; tick <= MobileKaguneSweep.ACTIVE; tick++) {
            for (Section section : MobileKaguneSweep.activePose(root, ID, tick)) {
                crest = Math.max(crest, section.bounds().getMaxY());
            }
        }
        assertTrue(crest >= 5D && crest <= 7D, "sweep crest = " + crest);
    }

    @Test void sweepTurnsOnceAndConnectsItsThreePoses() {
        int start = EndRiftTentacleAnimator.SWEEP_WARNING;
        int end = start + EndRiftTentacleAnimator.SWEEP_ACTIVE;
        long seed = EndRiftTentacleAnimator.stableSeed(ID.toString());
        assertEquals(355F, EndRiftTentacleAnimator.sweepYaw(355F, start));
        assertEquals(715F, EndRiftTentacleAnimator.sweepYaw(355F, end));
        assertTrue(EndRiftTentacleAnimator.sweepYaw(355F, start + .1D) - 355F < .1F);
        assertTrue(715F - EndRiftTentacleAnimator.sweepYaw(355F, end - .1D) < .1F);
        assertEquals(EndRiftTentacleAnimator.sweepPitch(start), EndRiftTentacleAnimator.sweepPitch(end));
        assertEquals(EndRiftTentacleAnimator.sweepPose(start, seed).seg_05().pitch(),
                EndRiftTentacleAnimator.sweepPose(start - .001D, seed).seg_05().pitch(), .001F);
        assertEquals(EndRiftTentacleAnimator.sweepPose(end, seed).seg_05().pitch(),
                EndRiftTentacleAnimator.sweepPose(end + .001D, seed).seg_05().pitch(), .001F);
    }

    @Test void travellingRingStemsStayBetweenFiveAndSevenBlocks() {
        var frame = new KaguneRingFrame(0, KaguneRingFrame.TRAVEL, 28, 27.58, 1, .5,
                List.of(0D, Math.PI));
        for (int i = 0; i < frame.instances(); i++) {
            for (int n = 0; n <= 20; n++) {
                double height = KaguneRingFrame.HEIGHT * frame.stemHeightScale(i, n / 20D);
                assertTrue(height >= 5D && height <= 7D, "travelling height = " + height);
            }
        }
    }

    private static boolean strikeTouches(List<Section> sections, BoundingBox body) {
        return sections.stream().filter(section -> section.index() >= PermanentKaguneRig.BODY_SECTION)
                .anyMatch(section -> section.overlaps(body));
    }

    private Vector tip(String state, long age) {
        return PermanentKaguneRig.sample(ROOT, ID, state, age, 10).getLast().sectionCenter();
    }
}
