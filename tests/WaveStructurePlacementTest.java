import me.copimine.endevent.domain.ObeliskGeometryPolicy;
import me.copimine.endevent.domain.PortalCapturePolicy;
import me.copimine.endevent.domain.PortalPresentationPolicy;

public final class WaveStructurePlacementTest {
    public static void main(String[] args) {
        for (int layer = 0; layer < 5; layer++) {
            double height = ObeliskGeometryPolicy.visualHeightBlocks(layer);
            double centre = ObeliskGeometryPolicy.visualCenterY(layer);
            near(centre - height / 2, 0, "obelisk unit model floor");
            near(centre + height / 2, layer + 1, "obelisk crown");
        }
        check(ObeliskGeometryPolicy.VISUAL_WIDTH_BLOCKS >= 3,
                "visible model must cover the physical footprint");
        double priorMembrane = 10;
        for (int progress : new int[]{0, 1250, 2500, 3750}) {
            var state = new PortalCapturePolicy.PortalState(false, progress, progress, progress);
            var frame = PortalPresentationPolicy.frame(state, true, -1, progress);
            var solid = PortalPresentationPolicy.placement(frame, false, PortalPresentationPolicy.Layer.FRAME);
            var inner = PortalPresentationPolicy.placement(frame, false, PortalPresentationPolicy.Layer.INNER);
            near(solid.translateY() - solid.scale(), 0, "portal frame stays on floor during capture");
            // a877d864 enlarged the captured portal after the 13 December
            // playtest, so the authored half extent is 6.72 blocks. The frame
            // must never shrink below the ring it is meant to explain.
            near(solid.scale(), 6.72, "authored frame half extent");
            check(solid.scale() >= PortalCapturePolicy.CAPTURE_RADIUS_BLOCKS,
                    "the visible frame must cover the capture ring");
            // Both layers are placed by their centre, so an equal translateY
            // pins the membrane's centre to the frame's and only its extent
            // drains. It must stay inside the solid frame at every quarter.
            check(inner.translateY() == solid.translateY(),
                    "membrane keeps the frame's centre");
            check(inner.scale() <= solid.scale(), "membrane stays inside the frame");
            check(inner.scale() < priorMembrane, "every quarter reduces membrane energy");
            priorMembrane = inner.scale();
        }
        check(PortalCapturePolicy.contains(0, 0, 0), "centre");
        check(PortalCapturePolicy.contains(2.5, 1.5, 0), "actual edge and jump tolerance");
        check(!PortalCapturePolicy.contains(2.5001, 0, 0), "outside edge");
        check(!PortalCapturePolicy.contains(0, 1.5001, 0), "wrong elevation");
        check(!PortalCapturePolicy.contains(Double.NaN, 0, 0), "invalid coordinate");
        System.out.println("WaveStructurePlacementTest OK");
    }
    static void near(double value, double expected, String message) {
        check(Math.abs(value - expected) < 1e-5, message + ": " + value);
    }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
