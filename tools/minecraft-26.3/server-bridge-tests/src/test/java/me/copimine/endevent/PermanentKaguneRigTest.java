package me.copimine.endevent;

import java.util.List;
import java.util.UUID;
import me.copimine.endevent.runtime.PermanentKaguneRig;
import me.copimine.endevent.runtime.PermanentKaguneRig.Section;
import org.bukkit.Location;
import org.bukkit.util.Vector;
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

    private Vector tip(String state, long age) {
        return PermanentKaguneRig.sample(ROOT, ID, state, age, 10).getLast().sectionCenter();
    }
}
