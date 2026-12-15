package me.copimine.endevent.domain;

/**
 * P0-ECHO-RETURN: separates the observable stages of a Wave 7 owner coming back
 * to their Personal Echo so the return window follows real readiness instead of
 * a single offline timer.
 *
 * <p>The stages are derived from server facts only:</p>
 * <ul>
 *   <li>{@link State#OFFLINE} — no connection at all: neither a live player
 *       nor a pre-login connection in progress;</li>
 *   <li>{@link State#LOGIN_HANDSHAKE} — the connection authenticated or the
 *       player exists but the world/login configuration has not finished;</li>
 *   <li>{@link State#WORLD_READY} — the player is in the arena world but has
 *       not yet reached a return gate or been admitted;</li>
 *   <li>{@link State#RETURN_STAGING} — the player entered the documented
 *       {@code /cmend return} staging near the entrance;</li>
 *   <li>{@link State#RETURN_ADMITTED} — combat admission is confirmed and the
 *       duel may resume.</li>
 * </ul>
 *
 * <p>A live connection may never be scored as an abandonment, but a connection
 * that never reaches admission must also not hold the slot forever: re-arms are
 * counted and bounded. When both the window and its bounded re-arms are used
 * up, the caller must hand the outcome to the existing roster policy rather
 * than failing a single duel into terminal recovery.</p>
 */
public final class Wave7EchoOwnerReturnPolicy {
    /**
     * A returning owner gets at most this many full grace windows size by side
     * while a live connection is still completing login, world entry, return
     * staging or combat admission. Two windows cover the observed slow
     * handshake without permitting an unbounded hold of the duel slot.
     */
    public static final int MAX_REENTRY_REARMS = 2;

    public enum State { OFFLINE, LOGIN_HANDSHAKE, WORLD_READY, RETURN_STAGING, RETURN_ADMITTED }

    private Wave7EchoOwnerReturnPolicy() {
    }

    /**
     * Classifies the owner's return stage from server facts.
     *
     * @param online       Bukkit already exposes a joined, online player
     * @param inWorld      that player is present in the arena world
     * @param clientReady  the client bridge for the Echo presentation is ready
     * @param admitted     combat admission for this attempt is confirmed
     * @param staging      the official {@code /cmend return} staging is pending
     * @param loginPending async pre-login was observed for this connection and
     *                     no join or quit has consumed it yet
     */
    public static State classify(boolean online, boolean inWorld, boolean clientReady,
                                 boolean admitted, boolean staging, boolean loginPending) {
        if (online && inWorld && admitted && clientReady) return State.RETURN_ADMITTED;
        if (!online && !loginPending) return State.OFFLINE;
        if (staging) return State.RETURN_STAGING;
        if (online && inWorld) return State.WORLD_READY;
        return State.LOGIN_HANDSHAKE;
    }

    /** Whether a live connection stage may hold the Echo duel open. */
    public static boolean holdsDuelOpen(State state) {
        return state != null && state != State.OFFLINE;
    }

    /**
     * Whether an expired window may be re-armed for this owner. Only a live
     * connection stage qualifies and only within the bounded re-arm budget.
     */
    public static boolean mayRearm(State state, int rearmsUsed) {
        if (rearmsUsed < 0 || rearmsUsed >= MAX_REENTRY_REARMS) return false;
        return holdsDuelOpen(state);
    }

    /**
     * Whether an expired window has to be handled by the roster policy rather
     * than as a duel runtime failure.
     */
    public static boolean expiresThroughRoster(State state, int rearmsUsed) {
        return !mayRearm(state, rearmsUsed);
    }
}
