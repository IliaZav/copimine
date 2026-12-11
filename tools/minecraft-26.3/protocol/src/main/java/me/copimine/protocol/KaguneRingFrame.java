package me.copimine.protocol;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/** One authoritative frame of a batched ring, carried by one ItemDisplay. */
public record KaguneRingFrame(int row, int stage, double radius, double previousRadius,
                              double rise, double strike, List<Double> gaps) {
    public static final int MODEL = 830017;
    public static final int MARKER = 830117;
    public static final int EMERGE = 0, TRAVEL = 1, RETRACT = 2;
    public static final int EMERGE_TICKS = 20, TRAVEL_TICKS = 40, RETRACT_TICKS = 18, GAP_TICKS = 8;
    public static final double GAP_WIDTH = 2.6D;
    public static final double RIG_SCALE = 1.4D;
    public static final double HEIGHT = 7.8681D * .62D * RIG_SCALE;
    public static final double CONTACT_RADIUS = .75D;
    private static final int BASE_INSTANCES = 24;
    public static final int MAX_INSTANCES = 192;
    private static final double SUBDIVIDE_SPACING = 2.0D;
    private static final double EMERGE_DISTANCE = 2.5D;
    public static final double MAX_RADIUS = 96D;

    public KaguneRingFrame {
        if (row < 0 || row > 2 || stage < EMERGE || stage > RETRACT
                || !bounded(radius, .5D, MAX_RADIUS) || !bounded(previousRadius, .5D, MAX_RADIUS)
                || !bounded(rise, 0D, 1D) || !bounded(strike, 0D, 1D)
                || gaps == null || gaps.size() < 2 || gaps.size() > 7)
            throw new IllegalArgumentException("Invalid Kagune ring frame");
        List<Double> normalized = new ArrayList<>(gaps.size());
        for (Double angle : gaps) {
            // Angles cross a float component; preserve valid +/-PI endpoints.
            if (angle == null || !bounded(angle, -Math.PI - 1E-6D, Math.PI + 1E-6D))
                throw new IllegalArgumentException("Invalid Kagune gap");
            normalized.add(wrap(angle));
        }
        gaps = List.copyOf(normalized);
    }

    private static boolean bounded(double value, double min, double max) {
        return Double.isFinite(value) && value >= min && value <= max;
    }

    public int instances() {
        int count = BASE_INSTANCES;
        while (count < MAX_INSTANCES && radius > subdivisionRadius(count)) count *= 2;
        return count;
    }

    /** Subdivision inserts new stems between fixed neighbours. The index survives the full row. */
    public double direction(int index) {
        int tier = Integer.highestOneBit(index / BASE_INSTANCES) * BASE_INSTANCES;
        double turn = tier == 0 ? (double) index / BASE_INSTANCES
                : (index - tier + .5D) / tier;
        return wrap(turn * Math.PI * 2D);
    }

    public int angularPhaseIndex(int index) {
        return Math.floorMod((int) Math.round(direction(index) * MAX_INSTANCES / (2D * Math.PI)), MAX_INSTANCES);
    }

    public double stemRise(int index, double sampledRadius) {
        int tier = Integer.highestOneBit(index / BASE_INSTANCES) * BASE_INSTANCES;
        if (tier == 0) return 1D;
        double progress = Math.clamp((sampledRadius - subdivisionRadius(tier)) / EMERGE_DISTANCE, 0D, 1D);
        return progress * progress * (3D - 2D * progress);
    }

    private static double subdivisionRadius(int count) {
        return count * SUBDIVIDE_SPACING / (2D * Math.PI);
    }

    public boolean insideGap(double direction) {
        for (double gap : gaps) if (Math.abs(wrap(direction - gap)) * radius <= GAP_WIDTH / 2D) return true;
        return false;
    }

    /** Keep the authored mesh's width out of the actual escape opening. */
    public boolean drawsInstance(int index) {
        return drawsInstance(index, radius);
    }

    public boolean drawsInstance(int index, double sampledRadius) {
        double direction = direction(index);
        for (double gap : gaps)
            if (Math.abs(wrap(direction - gap)) * sampledRadius <= GAP_WIDTH / 2D + CONTACT_RADIUS) return false;
        return true;
    }

    /** Travelling silhouette stays 5.6–6.8 blocks tall, with a crest moving across the row. */
    public double stemHeightScale(int index, double progress) {
        double cycle = direction(index) * 2D - progress * Math.PI * 4D;
        return .91D + .09D * Math.cos(cycle);
    }

    public boolean canDamage() { return stage == TRAVEL && rise >= .99D && strike > 0D; }

    public double renderRise(double partialTick) {
        double partial=Double.isFinite(partialTick) ? Math.max(0D,Math.min(1D,partialTick)) : 1D;
        double previous=stage==EMERGE ? Math.max(0D,rise-1D/EMERGE_TICKS)
                : stage==RETRACT ? Math.min(1D,rise+1D/RETRACT_TICKS)
                : strike==0D ? 1D-1D/EMERGE_TICKS : rise;
        return previous+(rise-previous)*partial;
    }

    /** Moving player against moving upright stems, all coordinates relative to the ring origin. */
    public boolean contacts(double bx,double by,double bz,double x,double y,double z,
                            double halfWidth,double playerHeight) {
        return contacts(bx, by, bz, x, y, z, halfWidth, playerHeight, (stemX, stemZ) -> true);
    }

    /** Test cover from the same swept stem that can contact the body. */
    public boolean contacts(double bx, double by, double bz, double x, double y, double z,
                            double halfWidth, double playerHeight, BiPredicate<Double, Double> gate) {
        if (!canDamage() || !Double.isFinite(bx+by+bz+x+y+z+halfWidth+playerHeight)
                || halfWidth <= 0D || playerHeight <= 0D) return false;
        double dy=y-by, low=0D, high=1D;
        double bottom=-playerHeight-.15D, top=HEIGHT+.15D;
        if (Math.abs(dy)<1E-9D) { if (by<bottom || by>top) return false; }
        else {
            double a=(bottom-by)/dy,b=(top-by)/dy;
            low=Math.max(low,Math.min(a,b)); high=Math.min(high,Math.max(a,b));
            if (low>high) return false;
        }
        // The stems occupy stable angles. The band is broad-phase only: a
        // player between two visible stems must not hit an invisible wall.
        double dx = x - bx, dz = z - bz, dr = radius - previousRadius;
        double motion = Math.hypot(dx, dz) + Math.abs(dr);
        int steps = Math.clamp((int) Math.ceil(motion / .14D), 1, 64);
        double contact = CONTACT_RADIUS + halfWidth;
        for (int sample = 0; sample <= steps; sample++) {
            double t = low + (high - low) * sample / steps;
            double px = bx + dx * t, pz = bz + dz * t;
            double front = previousRadius + dr * t;
            if (Math.abs(Math.hypot(px, pz) - front) > contact) continue;
            int count = BASE_INSTANCES;
            while (count < MAX_INSTANCES && front > subdivisionRadius(count)) count *= 2;
            double feet = by + dy * t;
            double squared = contact * contact;
            for (int index = 0; index < count; index++) {
                if (!drawsInstance(index, front)) continue;
                double visibleHeight = HEIGHT * stemRise(index, front) * stemHeightScale(index, strike);
                if (visibleHeight <= .15D || feet > visibleHeight) continue;
                double direction = direction(index);
                double stemX = Math.cos(direction) * front;
                double stemZ = Math.sin(direction) * front;
                double ox = px - stemX;
                double oz = pz - stemZ;
                if (ox * ox + oz * oz <= squared && gate.test(stemX, stemZ)) return true;
            }
        }
        return false;
    }

    public List<Float> encode() {
        List<Float> values = new ArrayList<>(9 + gaps.size());
        values.add((float) MODEL); values.add((float) MARKER);
        values.add((float) row); values.add((float) stage);
        values.add((float) radius); values.add((float) previousRadius);
        values.add((float) rise); values.add((float) strike); values.add((float) gaps.size());
        for (double gap : gaps) values.add((float) gap);
        return List.copyOf(values);
    }

    /** Rendering data never authorizes damage; malformed/old data renders no ring. */
    public static KaguneRingFrame decode(List<Float> values) {
        try {
            if (values == null || values.size() < 11 || values.get(0) != MODEL
                    || values.get(1) != MARKER) return null;
            int row = integer(values.get(2)), stage = integer(values.get(3)), count = integer(values.get(8));
            if (count < 2 || count > 7 || values.size() != 9 + count) return null;
            List<Double> gaps = new ArrayList<>(count);
            for (int i = 0; i < count; i++) gaps.add((double) values.get(9 + i));
            return new KaguneRingFrame(row, stage, values.get(4), values.get(5),
                    values.get(6), values.get(7), gaps);
        } catch (RuntimeException invalid) { return null; }
    }

    private static int integer(float value) {
        if (!Float.isFinite(value) || value != Math.rint(value)) throw new IllegalArgumentException();
        return (int) value;
    }

    public static double wrap(double angle) { return Math.atan2(Math.sin(angle), Math.cos(angle)); }
}
