package me.copimine.client;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression for the Wave 7 client crash
 * "Tried to access entity ID before ID assignment".
 *
 * <p>The detached {@code EchoPlayerView} is never inserted into
 * {@code ClientLevel}, so the level never assigns it an entity id and
 * {@code Entity.id} stays {@code 0}. Vanilla's {@code ItemModelResolver}
 * (reached from {@code AvatarRenderer.extractRenderState}) calls
 * {@code getId()}, which throws for the unassigned sentinel. The derived id
 * must therefore never be zero.</p>
 *
 * <p>Driven through the real production helper
 * ({@link EchoPresentationIds#presentationEntityId}) rather than a copy, and
 * deliberately not through {@code EchoPlayerView} itself: loading that class
 * initialises the game registries, which is exactly what a rendering client
 * does and what a unit test cannot bootstrap.</p>
 */
public final class EchoPlayerViewIdTest {
    private static UUID presentationId(String seed) {
        return UUID.nameUUIDFromBytes(("copimine:echo:" + seed).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void derivedIdIsAlwaysAssigned() {
        for (int index = 0; index < 5000; index++) {
            int id = EchoPresentationIds.presentationEntityId(presentationId("actor-" + index));
            assertNotEquals(0, id, "id 0 is the unassigned sentinel and throws on getId()");
        }
    }

    @Test
    void derivedIdsStayClearOfRealLevelIds() {
        for (int index = 0; index < 5000; index++) {
            int id = EchoPresentationIds.presentationEntityId(presentationId("actor-" + index));
            assertTrue(id < 0, "client level entities use small non-negative ids");
        }
    }

    @Test
    void derivedIdIsDeterministic() {
        UUID presentation = presentationId("stable");
        assertEquals(EchoPresentationIds.presentationEntityId(presentation),
                EchoPresentationIds.presentationEntityId(presentation));
    }

    @Test
    void differentPresentationsGetDifferentIds() {
        assertNotEquals(EchoPresentationIds.presentationEntityId(presentationId("alpha")),
                EchoPresentationIds.presentationEntityId(presentationId("beta")));
    }

    @Test
    void theExtremeHashValueStillYieldsANonZeroId() {
        // UUID.hashCode() is a pure function of the 128-bit value; force the
        // exact all-zero hash case to prove the sign-bit OR cannot produce the
        // unassigned sentinel.
        UUID zeroHash = new UUID(0L, 0L);
        // new UUID(0,0).hashCode() is 0, so this exercises the boundary.
        assertEquals(0, zeroHash.hashCode(), "fixture sanity: this UUID hashes to zero");
        assertNotEquals(0, EchoPresentationIds.presentationEntityId(zeroHash));
        assertTrue(EchoPresentationIds.presentationEntityId(zeroHash) < 0);
    }

    @Test
    void idsArePracticallyUniqueAcrossAManyCopyWave() {
        Set<Integer> seen = new HashSet<>();
        for (int index = 0; index < 5000; index++) {
            seen.add(EchoPresentationIds.presentationEntityId(presentationId("copy-" + index)));
        }
        // Hash collisions are possible in principle; 5000 distinct inputs must
        // not collapse into a handful of shared ids or the render cache breaks.
        assertTrue(seen.size() > 4900, "id space collapsed: " + seen.size());
    }
}
