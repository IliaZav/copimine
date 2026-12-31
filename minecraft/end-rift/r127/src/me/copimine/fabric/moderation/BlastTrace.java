package me.copimine.fabric.moderation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;

/**
 * R127 BlastTrace: preserves 100% compatibility with AuditExplosion mixin & BlockAudit
 * while simultaneously capturing full forensic BlockState + BlockEntity NBT + cause into GriefRollbackEngine.
 */
public final class BlastTrace {
    private final BlockAudit.Scope scope;
    private final GriefRollbackEngine.BlastCapture griefCapture;

    private BlastTrace(BlockAudit.Scope scope, GriefRollbackEngine.BlastCapture griefCapture) {
        this.scope = scope;
        this.griefCapture = griefCapture;
    }

    public static BlastTrace begin(ServerLevel level, BlockPos pos, Explosion explosion) {
        GriefRollbackEngine.BlastCapture capture = GriefRollbackEngine.beginBlastCapture(level, pos, explosion);
        BlockAudit audit = BlockAudit.forLevel(level);
        BlockAudit.Scope sc = null;
        if (audit != null && level.isLoaded(pos) && !level.getBlockState(pos).isAir() && !audit.inRift(level, pos)) {
            LivingEntity indirect = explosion == null ? null : explosion.getIndirectSourceEntity();
            ServerPlayer actor = (indirect instanceof ServerPlayer sp && BlockAudit.actor(sp)) ? sp : null;
            sc = new BlockAudit.Scope(audit, level, actor, ModerationPolicy.Edit.RESTORE_PENDING);
            BlockAudit.select(level, pos);
        }
        if (sc == null && capture == null) return null;
        return new BlastTrace(sc, capture);
    }

    public long finish(long blastId) {
        try {
            GriefRollbackEngine.finishBlastCapture(griefCapture);
        } catch (Throwable ignored) {}
        if (scope == null) return blastId;
        try {
            if (scope.at != null && scope.level.isLoaded(scope.at) && scope.before != null) {
                BlockState after = scope.level.getBlockState(scope.at);
                if (!after.equals(scope.before)) {
                    ServerPlayer sp = scope.player;
                    ModerationPolicy.Edit edit = after.isAir() ? ModerationPolicy.Edit.BREAK : ModerationPolicy.Edit.TOUCH;
                    String uuid = sp == null ? "" : sp.getUUID().toString();
                    String name = sp == null ? "" : sp.getGameProfile().name();
                    boolean safe = BlockAudit.safeState(scope.before) && BlockAudit.safeState(after);
                    var rec = scope.journal.record(
                        BlockAudit.key(scope.level, scope.at),
                        edit, uuid, name,
                        BlockAudit.label(scope.before),
                        BlockAudit.label(after),
                        safe, blastId, false
                    );
                    if (blastId == 0L && rec != null) {
                        blastId = rec.seq();
                    }
                }
            }
            return blastId;
        } finally {
            BlockAudit.finish(scope, false);
        }
    }
}
