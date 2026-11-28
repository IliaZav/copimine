package me.copimine.client;

import java.util.UUID;

/**
 * Presentation-only entity ids for detached Echo copies.
 *
 * <p>An {@code EchoPlayerView} is a {@code RemotePlayer} that is deliberately
 * never inserted into {@code ClientLevel}. Because the level is what assigns
 * entity ids, the vanilla {@code Entity.id} field stays {@code 0}, which is the
 * unassigned sentinel: {@code Entity#getId()} throws "Tried to access entity ID
 * before ID assignment". Vanilla's {@code ItemModelResolver} (reached from
 * {@code AvatarRenderer.extractRenderState}) calls {@code getId()}, so every
 * Echo render crashed.</p>
 *
 * <p>Real level entities use small non-negative ids, so a deterministic
 * high-bit-set id can never collide with a genuine actor while always being
 * accepted as assigned. The derivation is kept in this Minecraft-free class so
 * it can be unit-tested without bootstrapping the game registries.</p>
 */
public final class EchoPresentationIds {
    private EchoPresentationIds() {
    }

    /**
     * Deterministic, always-negative, never-zero presentation entity id.
     *
     * @param presentationId stable identity of the presented Echo
     * @return a negative id suitable for {@code Entity#setId(int)}
     */
    public static int presentationEntityId(UUID presentationId) {
        if (presentationId == null) {
            throw new IllegalArgumentException("presentationId is required");
        }
        // Forcing the sign bit makes the value both non-zero and disjoint from
        // the non-negative ids ClientLevel hands to real entities.
        return presentationId.hashCode() | 0x8000_0000;
    }
}
