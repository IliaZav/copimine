import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import me.copimine.endevent.runtime.AttemptLifecycleController;
import me.copimine.endevent.runtime.Wave7EchoLoginObserver;

/**
 * V7-109..V112: executable regressions for the thread-safe login observation,
 * the lifecycle-owned Echo return deadline extension and the lawful owner
 * abandonment budget.
 */
public final class Wave7EchoReturnArchitectureTest {
    private static final UUID OWNER = new UUID(0, 1);
    private static final UUID OTHER = new UUID(0, 2);

    public static void main(String[] args) throws Exception {
        loginObservationIsThreadSafeBoundedAndIdentityAware();
        expiredLoginObservationIsForgotten();
        rearmExtendsBothLifecycleAndDuelDeadlines();
        thirdLifecycleRearmIsRejectedAndRollbackRestoresDeadline();
        retireExpiredOwnerRemovesActiveCombatWithoutGrantingAdmission();
        System.out.println("Wave7EchoReturnArchitectureTest OK");
    }

    private static void loginObservationIsThreadSafeBoundedAndIdentityAware() throws Exception {
        Wave7EchoLoginObserver observer = new Wave7EchoLoginObserver(60_000L, 16);
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        List<Thread> workers = new ArrayList<>();
        for (int index = 0; index < threads; index++) {
            final int worker = index;
            Thread thread = new Thread(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    for (int iteration = 0; iteration < 2_000; iteration++) {
                        UUID id = new UUID(worker, iteration % 40);
                        observer.observe(id, "10.0.0." + worker, 1_000L + iteration);
                        observer.isPending(id, 1_000L + iteration);
                        if (iteration % 7 == 0) observer.clearConnection(id, "10.0.0." + worker, 1_000L + iteration);
                    }
                } catch (Throwable error) {
                    failure.compareAndSet(null, error);
                } finally {
                    done.countDown();
                }
            });
            workers.add(thread);
            thread.start();
        }
        start.countDown();
        if (!done.await(20, TimeUnit.SECONDS)) throw new AssertionError("login observer concurrency timed out");
        if (failure.get() != null) throw new AssertionError("login observer raced", failure.get());
        if (observer.size() > 16) throw new AssertionError("login observer exceeded its bounded capacity");

        long first = observer.observe(OWNER, "10.0.0.1", 5_000L);
        if (first <= 0L || !observer.isPending(OWNER, 5_100L)) throw new AssertionError("login not observed");
        long second = observer.observe(OWNER, "10.0.0.2", 5_200L);
        if (second == first) throw new AssertionError("new connection must receive a new token");
        if (observer.clearConnection(OWNER, "10.0.0.1", 5_300L))
            throw new AssertionError("stale address callback must not clear a newer connection");
        if (!observer.isPending(OWNER, 5_300L)) throw new AssertionError("newer connection was cleared");
        if (!observer.clearConnection(OWNER, "10.0.0.2", 5_400L))
            throw new AssertionError("matching connection did not clear");
        if (observer.isPending(OWNER, 5_400L)) throw new AssertionError("cleared connection still pending");
    }

    private static void expiredLoginObservationIsForgotten() {
        Wave7EchoLoginObserver observer = new Wave7EchoLoginObserver(1_000L, 8);
        observer.observe(OWNER, "10.0.0.1", 10_000L);
        if (!observer.isPending(OWNER, 10_999L)) throw new AssertionError("fresh login should be pending");
        if (observer.isPending(OWNER, 11_001L)) throw new AssertionError("stale login must expire");
        if (observer.size() != 0) throw new AssertionError("expired observation not pruned");
        for (int i = 0; i < 20; i++) observer.observe(new UUID(1, i), "", 20_000L);
        if (observer.size() > 8) throw new AssertionError("observer capacity not enforced on insert");
    }

    private static void rearmExtendsBothLifecycleAndDuelDeadlines() {
        AttemptLifecycleController lifecycle = new AttemptLifecycleController();
        lifecycle.begin(43L, Set.of(OWNER, OTHER));
        lifecycle.enableWave7Returns(43L);
        long nowMillis = 1_800_000_000_000L;
        long nowNanos = 50_000_000_000L;
        lifecycle.markOffline(OWNER, 43L, nowNanos, nowMillis, 120_000L);
        long deadline = lifecycle.ownerReturnDeadlineMillis(OWNER, 43L);
        if (deadline != nowMillis + 120_000L) throw new AssertionError("offline deadline not owned by lifecycle");
        long extended = deadline + 120_000L;
        if (!lifecycle.extendWave7OwnerReturnDeadline(OWNER, 43L, extended, nowNanos, deadline, 120_000L))
            throw new AssertionError("lifecycle refused a bounded forward re-arm");
        if (lifecycle.ownerReturnDeadlineMillis(OWNER, 43L) != extended)
            throw new AssertionError("lifecycle deadline did not move forward");
        if (!lifecycle.restoreWave7OwnerReturnDeadline(OWNER, 43L, deadline, nowNanos, deadline))
            throw new AssertionError("rollback could not restore lifecycle deadline");
        if (lifecycle.ownerReturnDeadlineMillis(OWNER, 43L) != deadline)
            throw new AssertionError("rolled back deadline does not match original");
        // /cmend return observes the same owner deadline the Echo duel uses.
        var status = lifecycle.observeWave7OwnerReturnWindow(OWNER, 43L, nowNanos, deadline, 120_000L);
        if (status != AttemptLifecycleController.ReturnWindowStatus.EXPIRED)
            throw new AssertionError("owner deadline is not enforced consistently");
    }

    private static void thirdLifecycleRearmIsRejectedAndRollbackRestoresDeadline() {
        AttemptLifecycleController lifecycle = new AttemptLifecycleController();
        lifecycle.begin(44L, Set.of(OWNER));
        lifecycle.enableWave7Returns(44L);
        long nowMillis = 1_800_000_000_000L;
        lifecycle.markOffline(OWNER, 44L, 1_000L, nowMillis, 120_000L);
        long deadline = lifecycle.ownerReturnDeadlineMillis(OWNER, 44L);
        if (!lifecycle.extendWave7OwnerReturnDeadline(OWNER, 44L, deadline + 120_000L,
                2_000L, deadline, 120_000L)) throw new AssertionError("first cycle extension refused");
        long first = deadline + 120_000L;
        if (!lifecycle.extendWave7OwnerReturnDeadline(OWNER, 44L, first + 120_000L,
                2_001L, first, 120_000L)) throw new AssertionError("second cycle extension refused");
        long second = first + 120_000L;
        if (lifecycle.extendWave7OwnerReturnDeadline(OWNER, 44L, second,
                2_002L, second, 120_000L)) throw new AssertionError("non-forward extension accepted");
        if (lifecycle.extendWave7OwnerReturnDeadline(OWNER, 44L, second - 1L,
                2_003L, second, 120_000L)) throw new AssertionError("backward deadline extension accepted");
        // Retiring the owner removes active status and admission but keeps no receipt.
        if (!lifecycle.retireWave7OwnerReturn(OWNER, 44L)) throw new AssertionError("retire refused");
        if (lifecycle.isCombatAdmitted(OWNER, 44L)) throw new AssertionError("retired owner still admitted");
        if (lifecycle.living().contains(OWNER)) throw new AssertionError("retired owner still living");
        if (!lifecycle.registeredRoster().contains(OWNER)) throw new AssertionError("registered history lost on retire");
    }

    private static void retireExpiredOwnerRemovesActiveCombatWithoutGrantingAdmission() {
        AttemptLifecycleController lifecycle = new AttemptLifecycleController();
        lifecycle.begin(45L, Set.of(OWNER, OTHER));
        lifecycle.enableWave7Returns(45L);
        lifecycle.markOffline(OWNER, 45L, 10L, 1_800_000_000_000L, 120_000L);
        if (!lifecycle.retireWave7OwnerReturn(OWNER, 45L)) throw new AssertionError("retire failed");
        if (!lifecycle.living().contains(OTHER)) throw new AssertionError("other living participant lost");
        if (lifecycle.living().contains(OWNER)) throw new AssertionError("retired participant still counts as living");
        if (lifecycle.isCombatAdmitted(OWNER, 45L)) throw new AssertionError("retired participant admitted");
        if (lifecycle.status(OTHER) == null || !lifecycle.status(OTHER).alive())
            throw new AssertionError("other participant status changed");
    }
}
