import java.util.OptionalLong;
import me.copimine.endevent.runtime.RealitySplitEchoDuelState;

public final class Wave7EchoDuelLifecyclePolicyTest {
    public static void main(String[] args) {
        bedRespawnRequiresExplicitCombatAdmission();
        reconnectAndRepeatedDisconnectKeepOriginalDeadline();
        expiredDeadlineCannotBeExtended();
        onlineButUnadmittedOwnerStillExpires();
        ownerReturnStagesFollowRealReadiness();
        System.out.println("Wave7EchoDuelLifecyclePolicyTest OK");
    }

    private static void ownerReturnStagesFollowRealReadiness() {
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.classify(
                        true, true, true, true, false, false)
                        == me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.State.RETURN_ADMITTED,
                "an admitted, ready owner is RETURN_ADMITTED");
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.classify(
                        true, true, true, false, true, false)
                        == me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.State.RETURN_STAGING,
                "a staged return is RETURN_STAGING even before admission");
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.classify(
                        true, true, false, false, false, false)
                        == me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.State.WORLD_READY,
                "an owner in the world without admission is WORLD_READY");
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.classify(
                        false, false, false, false, false, true)
                        == me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.State.LOGIN_HANDSHAKE,
                "a pre-login connection crossing the window is LOGIN_HANDSHAKE, not OFFLINE");
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.classify(
                        false, false, false, false, false, false)
                        == me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.State.OFFLINE,
                "no connection at all is OFFLINE");

        var login = me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.State.LOGIN_HANDSHAKE;
        var offline = me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.State.OFFLINE;
        int max = me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.MAX_REENTRY_REARMS;
        check(max > 0 && max <= 3, "re-entry re-arms are bounded and cover a slow handshake");
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.mayRearm(login, 0),
                "a live login may re-arm the expired window once");
        check(!me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.mayRearm(offline, 0),
                "a genuinely offline owner never re-arms");
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.mayRearm(login, max - 1),
                "the last allowed re-arm is still inside the budget");
        check(!me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.mayRearm(login, max),
                "an online owner that never reaches admission cannot hold the slot forever");
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.expiresThroughRoster(offline, 0),
                "genuine expiry goes to the roster policy");
        check(me.copimine.endevent.domain.Wave7EchoOwnerReturnPolicy.expiresThroughRoster(login, max),
                "exhausted re-arms also expire through the roster policy");
    }

    private static void bedRespawnRequiresExplicitCombatAdmission() {
        check(!RealitySplitEchoDuelState.ownerMayResume(true, true, true, true, false),
                "a bed-respawned but not admitted owner cannot resume Echo teleport or combat");
        check(RealitySplitEchoDuelState.ownerMayResume(true, true, true, true, true),
                "an online, alive, ready owner resumes only after explicit admission");
        check(!RealitySplitEchoDuelState.ownerMayResume(false, true, true, true, true), "offline owner cannot resume");
        check(!RealitySplitEchoDuelState.ownerMayResume(true, false, true, true, true), "dead owner cannot resume");
        check(!RealitySplitEchoDuelState.ownerMayResume(true, true, false, true, true), "owner in another world cannot resume");
        check(!RealitySplitEchoDuelState.ownerMayResume(true, true, true, false, true), "owner without a ready client bridge cannot resume");
    }

    private static void reconnectAndRepeatedDisconnectKeepOriginalDeadline() {
        long firstDisconnectAt = 1_800_000_000_000L;
        long graceMillis = 120_000L;
        long originalDeadline = firstDisconnectAt + graceMillis;
        OptionalLong initial = RealitySplitEchoDuelState.ownerOfflineDeadlineMillis(
                0L, firstDisconnectAt, graceMillis);
        check(initial.isPresent() && initial.getAsLong() == originalDeadline,
                "first disconnect initializes the offline deadline");

        OptionalLong repeated = RealitySplitEchoDuelState.ownerOfflineDeadlineMillis(
                originalDeadline, firstDisconnectAt + 30_000L, graceMillis);
        check(repeated.isPresent() && repeated.getAsLong() == originalDeadline,
                "reconnect followed by another disconnect preserves the original deadline");
    }

    private static void expiredDeadlineCannotBeExtended() {
        OptionalLong expired = RealitySplitEchoDuelState.ownerOfflineDeadlineMillis(
                1_800_000_120_000L, 1_800_000_120_000L, 120_000L);
        check(expired.isEmpty(), "a reconnect after the original deadline fails closed");
        OptionalLong overflow = RealitySplitEchoDuelState.ownerOfflineDeadlineMillis(
                0L, 253_402_300_799_999L, 120_000L);
        check(overflow.isEmpty(), "deadline arithmetic cannot overflow the supported epoch range");
    }

    private static void onlineButUnadmittedOwnerStillExpires() {
        long deadline = 1_800_000_120_000L;
        check(RealitySplitEchoDuelState.ownerReturnDeadlineExpired(
                        RealitySplitEchoDuelState.Lifecycle.OWNER_OFFLINE, deadline, deadline),
                "an online but unadmitted owner cannot keep an expired Echo duel frozen");
        check(!RealitySplitEchoDuelState.ownerReturnDeadlineExpired(
                        RealitySplitEchoDuelState.Lifecycle.OWNER_OFFLINE, deadline, deadline - 1L),
                "the original return window remains usable until its deadline");
        check(!RealitySplitEchoDuelState.ownerReturnDeadlineExpired(
                        RealitySplitEchoDuelState.Lifecycle.ACTIVE, deadline, deadline + 1L),
                "an admitted active owner is not expired by the offline return deadline");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
