package me.copimine.endevent.bridge;

import java.util.UUID;
import me.copimine.protocol.EndEventBridgeBodyCodec;

/** The published site for one stream owner, independent of the current playable mask. */
public record EndRiftPresentationEnvelope(EndEventBridgeV4Access.EventContext context, String planDigest) {
    public static final String STATE_KEY = "v4-presentation-envelope";

    public EndRiftPresentationEnvelope {
        if (context == null || planDigest == null || !planDigest.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid published presentation plan");
        }
        EndEventBridgeBodyCodec.validateBounds(new EndEventBridgeBodyCodec.ArenaBounds(
                context.eventUuid(), context.generation(), context.dimension(),
                context.minX(), context.minY(), context.minZ(), context.maxX(), context.maxY(), context.maxZ()));
    }

    public boolean owns(UUID event, long generation, String dimension) {
        return context.eventUuid().equals(event) && context.generation() == generation
                && context.dimension().equals(dimension);
    }

    public String encode() {
        return String.join("|", "1", context.eventUuid().toString(), Long.toString(context.generation()),
                context.dimension(), Integer.toString(context.minX()), Integer.toString(context.minY()),
                Integer.toString(context.minZ()), Integer.toString(context.maxX()), Integer.toString(context.maxY()),
                Integer.toString(context.maxZ()), planDigest);
    }

    public static EndRiftPresentationEnvelope decode(String encoded) {
        if (encoded == null || encoded.length() > 256) throw new IllegalArgumentException("Invalid envelope size");
        String[] parts = encoded.split("\\|", -1);
        if (parts.length != 11 || !"1".equals(parts[0])) throw new IllegalArgumentException("Invalid envelope version");
        return new EndRiftPresentationEnvelope(new EndEventBridgeV4Access.EventContext(
                UUID.fromString(parts[1]), Long.parseLong(parts[2]), parts[3],
                Integer.parseInt(parts[4]), Integer.parseInt(parts[5]), Integer.parseInt(parts[6]),
                Integer.parseInt(parts[7]), Integer.parseInt(parts[8]), Integer.parseInt(parts[9])), parts[10]);
    }
}
