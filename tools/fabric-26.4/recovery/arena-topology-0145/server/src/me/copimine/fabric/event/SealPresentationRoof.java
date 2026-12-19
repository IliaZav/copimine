package me.copimine.fabric.event;

import java.util.function.IntBinaryOperator;
import me.copimine.fabric.SealSceneFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Visual anchor only. It never replaces collision authority or writes a block. */
public final class SealPresentationRoof {
    static final int EMPTY = 0, SOLID = 1, OBSTRUCTED = -1;
    static final double BELOW_FACE = 0.085;
    private static final int MAX_RISE = 64;

    private SealPresentationRoof() {}

    public static double find(ServerLevel level, SealSceneFrame plan) {
        BlockPos origin = BlockPos.containing(plan.startX(), plan.startY(), plan.startZ());
        int y0 = origin.getY();
        int ymax = Math.min(level.getMaxY() - 1, y0 + MAX_RISE);
        if (ymax <= y0 || level.isOutsideBuildHeight(origin)) return Double.NaN;
        // Preflight the 3x3 footprint plus a one-cell margin for neighbor-aware shapes.
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            BlockPos p = origin.offset(dx, 0, dz);
            if (!level.hasChunkAt(p) || !level.getWorldBorder().isWithinBounds(p))
                return Double.NaN;
        }
        BlockPos.MutableBlockPos pos = origin.mutable();
        return firstRoof(y0 + 1, ymax, (y, cell) -> {
            pos.set(origin.getX() + cell % 3 - 1, y, origin.getZ() + cell / 3 - 1);
            var state = level.getBlockState(pos);
            if (state.isAir()) return EMPTY;
            if (state.isCollisionShapeFullBlock(level, pos)) return SOLID;
            return state.getCollisionShape(level, pos).isEmpty() ? EMPTY : OBSTRUCTED;
        });
    }

    /** Reject an irregular/partly blocked shaft rather than drawing through an obstruction. */
    static double firstRoof(int from, int to, IntBinaryOperator sample) {
        for (int y = from; y <= to; y++) {
            int solids = 0;
            for (int cell = 0; cell < 9; cell++) {
                int value = sample.applyAsInt(y, cell);
                if (value != EMPTY && value != SOLID) return Double.NaN;
                solids += value;
            }
            if (solids == 9) return y - BELOW_FACE;
            if (solids != 0) return Double.NaN;
        }
        return Double.NaN;
    }

    public static SealSceneFrame published(SealSceneFrame frame, double roof) {
        if (!Double.isFinite(roof) || frame.mode() == SealSceneFrame.CLEAR
            || Math.abs(roof - frame.ceilingY()) < 1e-6) return frame;
        return new SealSceneFrame(frame.sceneId(), frame.generation(), frame.tick(), frame.age(),
            frame.seed(), frame.mode(), frame.locked(), frame.arenaX(), frame.arenaY(), frame.arenaZ(),
            frame.radius(), roof, frame.bossId(), frame.startX(), frame.startY(), frame.startZ(),
            frame.liftY(), frame.landX(), frame.landY(), frame.landZ(), frame.compact(), frame.integrity());
    }
}
