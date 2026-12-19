package me.copimine.fabric.event;

import java.util.UUID;

/** Internal server receipt for the active physical cast, written only after native hurt succeeds. */
public interface GuardianEarlyContactSink {
    void copimine$recordEarlyGuardianContact(GuardianDirector.Cast cast, UUID target);
}
