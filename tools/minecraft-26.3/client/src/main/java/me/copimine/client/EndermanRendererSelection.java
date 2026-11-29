package me.copimine.client;

import java.util.Objects;
import net.minecraft.resources.Identifier;

/** Pure selection and cleanup state used by the Enderman renderer mixin. */
public final class EndermanRendererSelection {
    private static final String CLIENT_NAMESPACE = "copimineclient";
    private static final String ENTITY_TEXTURE_PREFIX = "textures/entity/";

    private EndermanRendererSelection() {
    }

    public static Decision select(String entityUuid, String boundBossUuid,
                                  Identifier guardianTexture, boolean textureAvailable) {
        if (entityUuid == null || entityUuid.isBlank()
                || boundBossUuid == null || boundBossUuid.isBlank()
                || !Objects.equals(entityUuid, boundBossUuid)
                || !isValidGuardianTexture(guardianTexture)
                || !textureAvailable) {
            return vanilla();
        }
        return new Decision(Kind.GUARDIAN, guardianTexture,
                "END_RIFT_GUARDIAN_V1", "end_rift_guardian", "END_RIFT_GUARDIAN");
    }

    /**
     * Resolves the complete event visual contract before a renderer is
     * touched.  A non-event or unbound entity is deliberately returned as
     * vanilla; the custom texture path is never allowed to masquerade as a
     * custom geometry selection.
     */
    public static Decision selectVisual(String entityUuid, String visualId,
                                        String boundBossUuid, Identifier texture,
                                        boolean textureAvailable) {
        if (entityUuid == null || entityUuid.isBlank()) {
            return vanilla();
        }
        // The server now binds the Rift Guardian with its own visual id. Honouring
        // that id FIRST is what makes the authored god-body render; the legacy
        // "entity is the bound boss uuid" fallback stays for older servers.
        if (visualId != null && "END_RIFT_GUARDIAN_V1".equals(
                visualId.trim().toUpperCase(java.util.Locale.ROOT))
                && textureAvailable && isValidGuardianTexture(texture)) {
            return new Decision(Kind.GUARDIAN, texture,
                    "END_RIFT_GUARDIAN_V1", "end_rift_guardian", "END_RIFT_GUARDIAN");
        }
        if (boundBossUuid != null && !boundBossUuid.isBlank()
                && textureAvailable && isValidGuardianTexture(texture)) {
            return select(entityUuid, boundBossUuid, texture, textureAvailable);
        }
        if (visualId == null || visualId.isBlank() || !textureAvailable
                || !isValidGuardianTexture(texture)) {
            return vanilla();
        }
        return switch (visualId.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "END_RIFT_ENDERMAN_V1" -> new Decision(Kind.EVENT_ENDERMAN, texture,
                    "END_RIFT_ENDERMAN_V1", "end_rift_enderman_v1", "END_RIFT_ENDERMAN");
            case "END_RIFT_MATERIALIZED_OBSERVER_V1" -> new Decision(Kind.MATERIALIZED_OBSERVER, texture,
                    "END_RIFT_MATERIALIZED_OBSERVER_V1", "end_rift_materialized_observer", "END_RIFT_ENDERMAN");
            case "END_RIFT_ELITE_V1" -> new Decision(Kind.ELITE, texture,
                    "END_RIFT_ELITE_V1", "end_rift_elite_v1", "END_RIFT_ELITE");
            case "END_RIFT_WAVE_GUARDIAN_ENDERMAN_V1" -> new Decision(Kind.WAVE_GUARDIAN, texture,
                    "END_RIFT_WAVE_GUARDIAN_ENDERMAN_V1", "end_rift_wave_guardian_enderman_v1", "END_RIFT_WAVE_GUARDIAN");
            case "END_RIFT_RITUAL_GUARD_ENDERMAN_V1" -> new Decision(Kind.RITUAL_GUARD, texture,
                    "END_RIFT_RITUAL_GUARD_ENDERMAN_V1", "end_rift_ritual_guard_enderman_v1", "END_RIFT_RITUAL_GUARD");
            case "END_RIFT_RITUAL_CASTER_V1" -> new Decision(Kind.RITUAL_CASTER, texture,
                    "END_RIFT_RITUAL_CASTER_V1", "end_rift_ritual_caster_v1", "END_RIFT_RITUAL_CASTER");
            case "END_RIFT_GUARDIAN_V1" -> new Decision(Kind.GUARDIAN, texture,
                    "END_RIFT_GUARDIAN_V1", "end_rift_guardian", "END_RIFT_GUARDIAN");
            // Contract 15.2 and 15.3: an echo copy and a decoy wear the real
            // Guardian body, deliberately - the player is meant to struggle to
            // tell them apart. Without these two arms the exhaustive switch
            // falls to vanilla() and the deception renders as a plain Enderman,
            // which shows the trick at once and hides the authored model.
            // They keep their own visual id so server-side identity stays
            // distinct; geometry, texture and animation family come from the
            // Guardian.
            case "END_RIFT_ECHO_REPLICA_V1" -> new Decision(Kind.GUARDIAN, texture,
                    "END_RIFT_ECHO_REPLICA_V1", "end_rift_guardian", "END_RIFT_GUARDIAN");
            case "END_RIFT_ECHO_DECOY_V1" -> new Decision(Kind.GUARDIAN, texture,
                    "END_RIFT_ECHO_DECOY_V1", "end_rift_guardian", "END_RIFT_GUARDIAN");
            default -> vanilla();
        };
    }

    /**
     * Formats the same complete contract for every event visual, including
     * the spider and skeleton renderers that do not use the Enderman model
     * adapter.  This is intentionally diagnostic-only; the renderer still
     * performs its own type-scoped selection.
     */
    public static String diagnosticLineForVisual(String visualId, Identifier texture,
                                                 boolean textureAvailable) {
        String normalized = visualId == null ? "" : visualId.trim().toUpperCase(java.util.Locale.ROOT);
        if (normalized.equals("END_RIFT_GUARDIAN")) {
            normalized = "END_RIFT_GUARDIAN_V1";
        }
        if (normalized.isBlank()) {
            return vanilla().diagnosticLine() + ", resourcePresent=" + textureAvailable;
        }
        if (normalized.equals("END_RIFT_ENDERMAN_V1")
                || normalized.equals("END_RIFT_MATERIALIZED_OBSERVER_V1")
                || normalized.equals("END_RIFT_ELITE_V1")
                || normalized.equals("END_RIFT_WAVE_GUARDIAN_ENDERMAN_V1")
                || normalized.equals("END_RIFT_RITUAL_GUARD_ENDERMAN_V1")
                || normalized.equals("END_RIFT_RITUAL_CASTER_V1")
                || normalized.equals("END_RIFT_GUARDIAN_V1")) {
            Decision decision = selectVisual("diagnostic", normalized, null, texture, textureAvailable);
            return decision.diagnosticLine() + ", resourcePresent=" + textureAvailable;
        }
        return switch (normalized) {
            case "END_RIFT_SPIDER_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "EVENT_SPIDER", normalized,
                    "end_rift_spider_v1", "END_RIFT_SPIDER", texture);
            case "END_RIFT_ELITE_SPIDER_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "ELITE_SPIDER", normalized,
                    "end_rift_elite_spider_v1", "END_RIFT_ELITE_SPIDER", texture);
            case "END_RIFT_WAVE_GUARDIAN_SPIDER_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "WAVE_GUARDIAN_SPIDER", normalized,
                    "end_rift_wave_guardian_spider_v1", "END_RIFT_WAVE_GUARDIAN_SPIDER", texture);
            case "END_RIFT_RITUAL_GUARD_SPIDER_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "RITUAL_GUARD_SPIDER", normalized,
                    "end_rift_ritual_guard_spider_v1", "END_RIFT_RITUAL_GUARD_SPIDER", texture);
            case "END_RIFT_SKELETON_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "EVENT_SKELETON", normalized,
                    "end_rift_skeleton_v1", "END_RIFT_SKELETON", texture);
            case "END_RIFT_ELITE_SKELETON_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "ELITE_SKELETON", normalized,
                    "end_rift_elite_skeleton_v1", "END_RIFT_ELITE_SKELETON", texture);
            case "END_RIFT_WAVE_GUARDIAN_SKELETON_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "WAVE_GUARDIAN_SKELETON", normalized,
                    "end_rift_wave_guardian_skeleton_v1", "END_RIFT_WAVE_GUARDIAN_SKELETON", texture);
            case "END_RIFT_RITUAL_GUARD_SKELETON_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "RITUAL_GUARD_SKELETON", normalized,
                    "end_rift_ritual_guard_skeleton_v1", "END_RIFT_RITUAL_GUARD_SKELETON", texture);
            case "END_RIFT_TENTACLE_V1" -> formatNonEndermanDiagnostic(
                    textureAvailable, "TENTACLE", normalized,
                    "end_rift_tentacle_rig", "END_RIFT_TENTACLE", texture);
            default -> "variant=UNKNOWN, model=" + normalized
                    + ", geometry=UNKNOWN, texture=" + (texture == null ? "-" : texture)
                    + ", animationSet=UNKNOWN, resourcePresent=" + textureAvailable;
        };
    }

    private static String formatNonEndermanDiagnostic(boolean resourceAvailable,
                                                      String variant, String model,
                                                      String geometry, String animationSet,
                                                      Identifier texture) {
        if (!resourceAvailable || !isValidGuardianTexture(texture)) {
            return vanilla().diagnosticLine() + ", requestedVisual=" + model
                    + ", resourcePresent=" + resourceAvailable;
        }
        return "variant=" + variant
                + ", model=" + model
                + ", geometry=" + geometry
                + ", texture=" + texture
                + ", animationSet=" + animationSet
                + ", resourcePresent=" + resourceAvailable;
    }

    public static <T> ModelSwap<T> begin(T vanillaModel, T guardianModel, Decision decision) {
        Objects.requireNonNull(vanillaModel, "vanillaModel");
        boolean useGuardian = decision != null && decision.kind() != Kind.VANILLA;
        if (useGuardian) {
            Objects.requireNonNull(guardianModel, "guardianModel");
        }
        return new ModelSwap<>(vanillaModel, useGuardian ? guardianModel : vanillaModel, useGuardian);
    }

    private static boolean isValidGuardianTexture(Identifier texture) {
        return texture != null
                && CLIENT_NAMESPACE.equals(texture.getNamespace())
                && texture.getPath().startsWith(ENTITY_TEXTURE_PREFIX);
    }

    private static Decision vanilla() {
        return new Decision(Kind.VANILLA, null,
                "VANILLA_ENDERMAN", "vanilla", "VANILLA_ENDERMAN");
    }

    public enum Kind {
        VANILLA,
        EVENT_ENDERMAN,
        MATERIALIZED_OBSERVER,
        ELITE,
        WAVE_GUARDIAN,
        RITUAL_GUARD,
        RITUAL_CASTER,
        GUARDIAN
    }

    public record Decision(Kind kind, Identifier texture, String modelId,
                           String geometryId, String animationSet) {
        public Decision(Kind kind, Identifier texture) {
            this(kind, texture,
                    kind == Kind.GUARDIAN ? "END_RIFT_GUARDIAN_V1" : "VANILLA_ENDERMAN",
                    kind == Kind.GUARDIAN ? "end_rift_guardian" : "vanilla",
                    kind == Kind.GUARDIAN ? "END_RIFT_GUARDIAN" : "VANILLA_ENDERMAN");
        }

        public boolean usesGuardianModel() {
            return kind == Kind.GUARDIAN;
        }

        public boolean usesCustomModel() {
            return kind != Kind.VANILLA;
        }

        /**
         * Stable, human-readable proof of the complete renderer selection.
         * Keep the fields explicit so a log or in-game diagnostic cannot hide
         * a texture-only replacement behind a generic "custom" label.
         */
        public String diagnosticLine() {
            return "variant=" + kind
                    + ", model=" + modelId
                    + ", geometry=" + geometryId
                    + ", texture=" + (texture == null ? "-" : texture)
                    + ", animationSet=" + animationSet;
        }
    }

    public static final class ModelSwap<T> {
        private final T vanillaModel;
        private final T guardianModel;
        private boolean active;

        private ModelSwap(T vanillaModel, T guardianModel, boolean active) {
            this.vanillaModel = vanillaModel;
            this.guardianModel = guardianModel;
            this.active = active;
        }

        public T currentModel() {
            return active ? guardianModel : vanillaModel;
        }

        public T restore() {
            active = false;
            return vanillaModel;
        }

        public boolean isActive() {
            return active;
        }
    }
}
