package me.copimine.fabric.event;

import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class EarlyGuardianTerrain {
    private static final double MAX_SUPPORT_DEPTH = 3.2;
    private EarlyGuardianTerrain() {}

    public static boolean physicalDeck(Guardian boss, Vec3 origin, ServerPlayer player, GuardianDirector.Skill skill) {
        if (!(boss.level() instanceof ServerLevel level) || player.level() != level || origin == null) return false;
        final double a = support(level, boss, origin);
        final double b = support(level, boss, player.position());
        // Permit nearby slab/step variation without accepting a different storey.
        final double tolerance = switch (skill) {
            case CRUSH, CLEAVE -> 1.05;
            default -> 0.65;
        };
        return Math.abs(a - b) <= tolerance;
    }

    public static boolean matchesSurface(Guardian boss, ServerPlayer player, double drawnSurface) {
        if (!(boss.level() instanceof ServerLevel level) || player.level() != level) return false;
        return Math.abs(support(level, boss, player.position()) - drawnSurface) <= 0.60;
    }

    private static double support(ServerLevel level, Guardian boss, Vec3 feet) {
        if (!Double.isFinite(feet.x) || !Double.isFinite(feet.y) || !Double.isFinite(feet.z)) return Double.NaN;
        final var pos = BlockPos.containing(feet);
        if (!level.hasChunkAt(pos) || level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            return Double.NaN;
        }
        final var hit = level.clip(new ClipContext(feet.add(0, .12, 0), feet.subtract(0, MAX_SUPPORT_DEPTH, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        return hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP
                ? hit.getLocation().y : Double.NaN;
    }
}
