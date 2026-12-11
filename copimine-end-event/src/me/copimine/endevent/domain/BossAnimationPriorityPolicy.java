package me.copimine.endevent.domain;

/** Prevents a routine hit flinch from replacing a terminal or authored strike pose. */
public final class BossAnimationPriorityPolicy {
    private BossAnimationPriorityPolicy() {
    }

    public static boolean canInterruptWithHurt(String currentAnimation) {
        BossAnimationId current = BossAnimationId.fromWire(currentAnimation);
        if (current == BossAnimationId.UNKNOWN) {
            return false;
        }
        return current != BossAnimationId.DYING
                && current != BossAnimationId.FINAL_STRIKE
                && current != BossAnimationId.PHASE_TRANSITION
                && current != BossAnimationId.COCOON_FALL
                && current != BossAnimationId.COCOON_LAND
                && current != BossAnimationId.FORGE_CHANNEL
                && current != BossAnimationId.FORGE_SLAM
                && current != BossAnimationId.GROUND_SLAM
                && current != BossAnimationId.MELEE_SWIPE
                && current != BossAnimationId.CHEST_STRIKE;
    }
}
