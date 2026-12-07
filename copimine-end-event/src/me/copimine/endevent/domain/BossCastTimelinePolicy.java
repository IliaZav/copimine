package me.copimine.endevent.domain;

/**
 * V7-83 (audit A03): one authored timeline for a cast that is charged once and
 * then resolves. The common dispatcher used to add its own charge before the
 * chest beam started a second one, so the party waited 430 ticks for a
 * 50/160/30 ultimate, the FIRE receipt was written before the dangerous part
 * and the cooldown started ticking while the beam was still firing.
 *
 * <p>Every answer here is derived from absolute cast ticks, so a phase change,
 * a reconnect or a second tick of the same epoch cannot restart a window. A
 * caller that re-enters is handed "already done" instead of a fresh charge.</p>
 */
public final class BossCastTimelinePolicy {

    /** What the scheduler should do with one spell on this attempt. */
    public enum Admission {
        /** The spell opens its own authored timeline during this cast. */
        OPEN,
        /** The spell is already resolved by this cast and must not be staged again. */
        AGAIN,
        /** The spell may not be staged in this state. */
        REFUSED
    }

    private BossCastTimelinePolicy() {
    }

    /**
     * Admission for a spell with the given telegraph.
     *
     * @param ownsTimeline true when the resolve stage stages this spell itself,
     *                     so the dispatcher must not run a second charge
     * @param elapsedTicks how far this cast already is (>= 0)
     * @param telegraph    the authored charge of this spell
     */
    public static Admission admission(boolean ownsTimeline, int elapsedTicks, int telegraph) {
        if (telegraph <= 0) {
            return Admission.REFUSED;
        }
        if (!ownsTimeline) {
            return Admission.OPEN;
        }
        return elapsedTicks <= 0 ? Admission.OPEN : Admission.AGAIN;
    }

    /** Telegraph ticks the dispatcher runs for a spell; zero when the spell stages itself. */
    public static int dispatcherTelegraph(boolean ownsTimeline, int telegraph) {
        return ownsTimeline ? 0 : Math.max(1, telegraph);
    }

    /**
     * Absolute tick of the release inside one cast (charge end). A release is a
     * single scripted transition, so it happens exactly once no matter how many
     * times the tick clock is re-read.
     */
    public static long releaseTick(int chargeTicks) {
        return Math.max(1, chargeTicks);
    }

    /** True only on the exact release tick of a cast. */
    public static boolean releasesAt(int elapsedTicks, int chargeTicks) {
        return elapsedTicks == releaseTick(chargeTicks);
    }

    /**
     * True only while the cast is genuinely dangerous: after the release and
     * before the safe decay. The receipt of a release must be written inside
     * this window, never during the charge.
     */
    public static boolean dangerousAt(int elapsedTicks, int chargeTicks, int fireTicks) {
        return elapsedTicks >= releaseTick(chargeTicks)
                && elapsedTicks < releaseTick(chargeTicks) + Math.max(0, fireTicks);
    }

    /**
     * The cooldown is anchored to the true end of the dangerous phase, so it
     * cannot expire while the ultimate still damages, and a long safe decay
     * does not stretch the next availability.
     */
    public static long cooldownFrom(int chargeTicks, int fireTicks) {
        return releaseTick(chargeTicks) + Math.max(0, fireTicks);
    }

    /** True when the next cast may open at {@code nowTick}. */
    public static boolean cooledDown(long nowTick, long cooldownEndTick) {
        return nowTick >= cooldownEndTick;
    }

    /**
     * The deadline of a self-staged cast, in server milliseconds relative to
     * its start. It covers every stage, so a reconnect or a phase change that
     * keeps the cast alive never cuts the timeline short.
     */
    public static long deadlineMillis(int chargeTicks, int fireTicks, int decayTicks) {
        long total = releaseTick(chargeTicks) + Math.max(0, fireTicks) + Math.max(0, decayTicks);
        return total * 50L;
    }
}
