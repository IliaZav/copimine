package me.copimine.client;

import java.util.Set;
import java.util.UUID;
import me.copimine.protocol.EndEventBridgeBodyCodec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Guardian bar must show the real 20 000-HP pool, not a value squeezed
 * through the legacy v3 fade fields.
 *
 * <p>{@link BridgePayload} is a fixed v3 record with no health fields, and both
 * {@code fadeInMillis}/{@code fadeOutMillis} are clamped to 10 000. The V4
 * adapter used to store {@code health} in {@code fadeInMillis} and
 * {@code maxHealth} in {@code fadeOutMillis}, so any real bar above 10 000 lost
 * its true values. These tests drive the real production routing
 * ({@link ClientBridgeProtocol#applyTypedBossBar}) and pin the boundaries called
 * out by the acceptance contract.</p>
 */
public final class EndEventBossBarHealthTest {
    private static final UUID EVENT_UUID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final String EVENT = EVENT_UUID.toString();
    private static final String INSTANCE = "boss-instance";
    private static final String BOSS = "boss";
    private static final long GENERATION = 1L;

    private static EndEventClientState boundState() {
        EndEventClientState state = new EndEventClientState();
        assertTrue(state.apply(new EndEventPacket("END_BOSS_BIND", EVENT, GENERATION, INSTANCE,
                0L, BOSS, "END_RIFT_GUARDIAN_V1", "", ""), 100L));
        return state;
    }

    private static EndEventBridgeBodyCodec.Body barBody(long generation, long health, long maxHealth) {
        return new EndEventBridgeBodyCodec.Body(
                EndEventBridgeBodyCodec.Type.END_BOSS_BAR, generation, 0L, EVENT_UUID,
                INSTANCE, "", "LAST_SEAL|NONE", 0L,
                maxHealth <= 0 ? 0.0F : (float) health / (float) maxHealth,
                health, maxHealth, BOSS, "", "", "", "");
    }

    @Test
    void typedHealthAboveTheLegacyFadeClampSurvives() {
        for (long health : new long[]{20000L, 19989L, 15000L, 10001L, 9999L}) {
            EndEventClientState state = boundState();
            assertTrue(ClientBridgeProtocol.applyTypedBossBar(state, barBody(GENERATION, health, 20000L), 200L),
                    "health " + health + " must be accepted");
            assertEquals(health, state.bossBar().health(), "typed health must not be clamped");
            assertEquals(20000, state.bossBar().maxHealth());
        }
    }

    @Test
    void legacyFadeFieldsAreTheCorruptionSource() {
        // Reproduce exactly what toLegacyAdapterPayload used to do: health into
        // fadeInMillis, maxHealth into fadeOutMillis.
        BridgePayload legacy = new BridgePayload("END_EVENT:END_BOSS_BAR", 4, GENERATION, 0L,
                EVENT, INSTANCE, false, false, false, false, Set.of(), "", "LAST_SEAL|NONE",
                0, 0.5F, 20000, 20000, BOSS, "", "", "", "");
        assertEquals(10_000, legacy.fadeInMillis(),
                "the v3 record clamps 20 000 HP down to 10 000; this is why typed routing is required");
        assertEquals(10_000, legacy.fadeOutMillis());
        assertEquals(9999, new BridgePayload("END_EVENT:END_BOSS_BAR", 4, GENERATION, 0L,
                EVENT, INSTANCE, false, false, false, false, Set.of(), "", "LAST_SEAL|NONE",
                0, 0.5F, 9999, 9999, BOSS, "", "", "", "").fadeInMillis(),
                "values at or below the clamp survive, which hides the bug on small bars");
    }

    @Test
    void zeroHealAndReconnectReconcile() {
        EndEventClientState state = boundState();
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state, barBody(GENERATION, 8000L, 20000L), 200L));
        assertEquals(8000, state.bossBar().health());

        // Healing back above the clamp must reach the same authoritative value.
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state, barBody(GENERATION, 19989L, 20000L), 300L));
        assertEquals(19989, state.bossBar().health());

        // A genuine zero is a legal snapshot, not "missing".
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state, barBody(GENERATION, 0L, 20000L), 400L));
        assertEquals(0, state.bossBar().health());

        // A reconnected client rebuilds from a fresh bind and keeps the true value.
        EndEventClientState reconnected = boundState();
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(reconnected, barBody(GENERATION, 19989L, 20000L), 500L));
        assertEquals(19989, reconnected.bossBar().health());
        assertEquals(20000, reconnected.bossBar().maxHealth());
    }

    @Test
    void outOfOrderGenerationIsRejectedAndDoesNotRewindHealth() {
        EndEventClientState state = boundState();
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state, barBody(2L, 5000L, 20000L), 200L));
        assertEquals(5000, state.bossBar().health());

        // A delayed packet from the previous generation must not resurrect old HP.
        assertFalse(ClientBridgeProtocol.applyTypedBossBar(state, barBody(1L, 19000L, 20000L), 300L));
        assertEquals(5000, state.bossBar().health());
    }

    @Test
    void healthClampsToItsOwnMaximumButNeverToTheFadeLimit() {
        EndEventClientState state = boundState();
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state, barBody(GENERATION, 20000L, 20000L), 200L));
        assertEquals(20000, state.bossBar().health());
        // applyBossBar clamps above-max to the real max; that is authoritative,
        // not the 10 000 fade clamp.
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state, barBody(GENERATION, 25000L, 20000L), 300L));
        assertEquals(20000, state.bossBar().health());
    }

    private static EndEventBridgeBodyCodec.Body barBodyWithShield(
            long generation, long health, long maxHealth, String shield) {
        return new EndEventBridgeBodyCodec.Body(
                EndEventBridgeBodyCodec.Type.END_BOSS_BAR, generation, 0L, EVENT_UUID,
                INSTANCE, "", "LAST_SEAL|NONE|" + shield, 0L,
                (float) health / (float) maxHealth, health, maxHealth, BOSS,
                "", "", "", "");
    }

    @Test
    void lastSealShieldLedgerComesFromTheServerPhaseSpec() {
        EndEventClientState state = boundState();
        // The real party-scaled cocoon is six to eight defenders.
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state,
                barBodyWithShield(GENERATION, 12000L, 20000L, "5/8"), 200L));
        assertEquals(5, state.bossBar().shieldLiving());
        assertEquals(8, state.bossBar().shieldTotal());

        // Killing defenders lowers the living count without touching HP.
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state,
                barBodyWithShield(GENERATION, 12000L, 20000L, "0/8"), 300L));
        assertEquals(0, state.bossBar().shieldLiving());
        assertEquals(8, state.bossBar().shieldTotal());
        assertEquals(12000, state.bossBar().health());
    }

    @Test
    void malformedOrAbsentShieldLedgerNeverDropsTheBar() {
        EndEventClientState state = boundState();
        // Older servers send only stage|cast: the bar still renders, with no
        // invented defenders.
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state, barBody(GENERATION, 9000L, 20000L), 200L));
        assertEquals(0, state.bossBar().shieldLiving());
        assertEquals(0, state.bossBar().shieldTotal());

        // Garbage and out-of-range values are bounded, not fatal.
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state,
                barBodyWithShield(GENERATION, 9000L, 20000L, "nonsense"), 300L));
        assertEquals(0, state.bossBar().shieldTotal());
        assertTrue(ClientBridgeProtocol.applyTypedBossBar(state,
                barBodyWithShield(GENERATION, 9000L, 20000L, "99/99"), 400L));
        assertEquals(8, state.bossBar().shieldLiving());
        assertEquals(8, state.bossBar().shieldTotal());
    }

    @Test
    void compactBarStaysInsideTheOwnerAllowanceAndFormatsTrueHp() {
        assertTrue(EndRiftBossBarHud.widthForTest() >= 210
                && EndRiftBossBarHud.widthForTest() <= 230,
                "bar width must stay in the approved compact class");
        assertTrue(EndRiftBossBarHud.heightForTest() >= 22
                && EndRiftBossBarHud.heightForTest() <= 26,
                "bar height must stay in the approved compact class");
        assertEquals("20 000 / 20 000 HP",
                EndRiftBossBarHud.healthTextForTest(20000, 20000));
        assertEquals("9 999 / 20 000 HP",
                EndRiftBossBarHud.healthTextForTest(9999, 20000));
        assertEquals("0 / 20 000 HP",
                EndRiftBossBarHud.healthTextForTest(0, 20000),
                "a true zero is a legal snapshot");
        assertEquals("20 000 / 20 000 HP",
                EndRiftBossBarHud.healthTextForTest(25000, 20000),
                "the readout never exceeds the authoritative maximum");
    }
}
