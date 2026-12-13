package me.copimine.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Locale;
import java.util.UUID;

/** Main-thread-owned client state for the optional End Rift boss/reverse-control visuals. */
public final class EndEventClientState {
    // Keep transitions soft without consuming most of the shortened grab
    // lunge; a 300 ms blend visibly stalled the authored clip before it sped
    // through the remaining pose.
    private static final long TENTACLE_POSE_BLEND_MILLIS = 120L;
    static final int MAX_ENTITY_BINDINGS = 256;
    private static final int MAX_RENDER_SUPPRESSIONS = 256;

    private String eventId = "";
    private long generation;
    private String bossUuid = "";
    private String bossBindingInstance = "";
    private String bossVisualId = "";
    private BossBarState bossBar;
    private final Map<String, BossPhaseBinding> bossPhase = new HashMap<>();
    private final Map<String, EntityVisualBinding> entityVisuals = new HashMap<>();
    private final Map<String, EntityAnimationBinding> entityAnimations = new HashMap<>();
    private record TrialBinding(me.copimine.protocol.Wave7AnimationFrame frame, long receivedAt) { }
    private final Map<String, TrialBinding> trialAnimations = new HashMap<>();
    /**
     * One decoy's actor clock. The server caps a cue at ten seconds, so a
     * looping idle/run clip is re-sent under a new cast every ten seconds.
     * {@code loopPhaseMillis} carries the wall time already played so that
     * rollover continues the loop instead of restarting it mid-breath.
     */
    private record GuardianActorBinding(me.copimine.protocol.GuardianActorFrame frame, long receivedAt,
                                        long loopPhaseMillis) { }
    private final Map<String, GuardianActorBinding> guardianActors = new HashMap<>();

    /** The two authored clips that loop; a rollover of these must not snap. */
    private static boolean loopsGuardianAction(me.copimine.protocol.GuardianActorFrame.Action action) {
        return action == me.copimine.protocol.GuardianActorFrame.Action.IDLE_BREATH
                || action == me.copimine.protocol.GuardianActorFrame.Action.RUN;
    }

    public synchronized me.copimine.protocol.Wave7AnimationFrame trialFrame(String uuid, long now) {
        TrialBinding cue = trialAnimations.get(uuid);
        if (cue == null || now < cue.receivedAt()) return null;
        var frame = cue.frame().advance(now - cue.receivedAt());
        return frame.elapsedMillis() >= frame.durationMillis() ? null : frame;
    }
    private record TentacleHealthPulse(double health, long untilMillis) {}
    private final Map<String, TentacleHealthPulse> tentacleHealthPulses = new HashMap<>();
    private final LinkedHashSet<String> suppressedEntityRenders = new LinkedHashSet<>();
    private String controlInstance = "";
    private String controlMode = "";
    private String controlTargetUuid = "";
    private String controlPairId = "";
    private long controlExpiresAt;

    public synchronized boolean apply(EndEventPacket packet, long nowMillis) {
        if (packet == null || nowMillis < 0L) {
            return false;
        }
        if (!acceptEnvelope(packet)) {
            return false;
        }
        return switch (packet.type()) {
            case "END_BOSS_BIND" -> bindBoss(packet);
            case "END_BOSS_UNBIND" -> unbindBoss(packet);
            case "END_BOSS_PHASE" -> applyBossPhase(packet, nowMillis);
            // The bar carries its numeric state in the bridge envelope's
            // bounded metadata fields, so ClientBridgeProtocol dispatches it
            // through the overload below.
            case "END_BOSS_BAR" -> false;
            case "END_ENTITY_BIND" -> bindEntity(packet, nowMillis);
            case "END_ENTITY_UNBIND" -> unbindEntity(packet);
            case "END_ENTITY_PHASE" -> applyEntityPhase(packet, nowMillis);
            case "END_CONTROL_START" -> startControl(packet, nowMillis);
            case "END_CONTROL_STOP" -> stopControl(packet);
            default -> false;
        };
    }

    /** Apply the server-authoritative health/progress snapshot for this boss. */
    public synchronized boolean applyBossBar(EndEventPacket packet, float progress,
                                             int health, int maxHealth, long nowMillis) {
        if (packet == null || nowMillis < 0L || !"END_BOSS_BAR".equals(packet.type())
                || !acceptEnvelope(packet)) {
            return false;
        }
        if (packet.subjectId().isBlank()
                || packet.instanceId().isBlank()
                || bossUuid.isBlank()
                || !Objects.equals(bossUuid, packet.subjectId())
                || !Objects.equals(bossBindingInstance, packet.instanceId())) {
            return false;
        }
        float normalizedProgress = Float.isFinite(progress)
                ? Math.max(0.0F, Math.min(1.0F, progress)) : -1.0F;
        int normalizedMax = Math.max(1, maxHealth);
        int normalizedHealth = Math.max(0, Math.min(normalizedMax, health));
        if (normalizedProgress < 0.0F) {
            return false;
        }
        String[] phaseParts = packet.phaseId().split("\\|", -1);
        String phaseId = phaseParts.length == 0 ? "" : phaseParts[0].trim().toUpperCase();
        String castState = phaseParts.length > 1 ? phaseParts[1].trim().toUpperCase() : "NONE";
        if (!BOSS_PHASES.contains(phaseId) || !BOSS_CAST_STATES.contains(castState)) {
            return false;
        }
        // Optional third field is the real Last Seal shield ledger
        // "living/total". Older servers send two fields; the bar then shows
        // no shield pips instead of inventing defenders.
        int shieldTotal = 0;
        int shieldLiving = 0;
        if (phaseParts.length > 2) {
            String[] shieldParts = phaseParts[2].trim().split("/", -1);
            if (shieldParts.length == 2) {
                shieldTotal = boundedShieldCount(shieldParts[1]);
                shieldLiving = Math.min(shieldTotal, boundedShieldCount(shieldParts[0]));
            }
        }
        boolean grounded = "LAST_SEAL".equals(phaseId) && shieldLiving == 0
                && phaseParts.length == 4 && "GROUND".equals(phaseParts[3]);
        bossBar = new BossBarState(
                packet.instanceId(), packet.subjectId(), phaseId, castState,
                normalizedHealth, normalizedMax, normalizedProgress, true, nowMillis,
                shieldLiving, shieldTotal, grounded);
        return true;
    }

    /** Bounded, non-throwing parse so a malformed shield field never drops the bar. */
    private static int boundedShieldCount(String raw) {
        try {
            return Math.max(0, Math.min(8, Integer.parseInt(raw.trim())));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    public synchronized boolean isReverseActive(long nowMillis) {
        return isControlActive("REVERSE", nowMillis);
    }

    /** Whether the server has an unexpired paired control-swap receipt. */
    public synchronized boolean isControlSwapActive(long nowMillis) {
        return isControlActive("SWAP", nowMillis);
    }

    /** Current control mode, or {@code NONE} when no control effect is active. */
    public synchronized String controlMode() {
        return controlMode.isBlank() ? "NONE" : controlMode;
    }

    /** UUID of the paired player selected by the server, if any. */
    public synchronized String controlTargetUuid() {
        return controlTargetUuid;
    }

    /** Server-issued pair identifier used to authenticate client input. */
    public synchronized String controlPairId() {
        return controlPairId;
    }

    public synchronized boolean isBossBound(String uuid) {
        return uuid != null && !uuid.isBlank() && Objects.equals(bossUuid, uuid);
    }

    public synchronized boolean hasBossBinding() {
        return !bossUuid.isBlank();
    }

    public synchronized boolean hasActiveBossBar() {
        return hasActiveBossBar(System.currentTimeMillis());
    }

    synchronized boolean hasActiveBossBar(long nowMillis) {
        return bossBar != null && bossBar.visible()
                && !bossBar.bossUuid().isBlank()
                && nowMillis >= bossBar.updatedAtMillis() && nowMillis - bossBar.updatedAtMillis() < 4_000L
                && Objects.equals(bossUuid, bossBar.bossUuid())
                && Objects.equals(bossBindingInstance, bossBar.instanceId());
    }

    public synchronized BossBarState bossBar() {
        return bossBar;
    }

    public synchronized String visualForEntity(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return "";
        }
        if (Objects.equals(bossUuid, uuid)) {
            return bossVisualId;
        }
        EntityVisualBinding binding = entityVisuals.get(uuid);
        return binding == null ? "" : binding.visualId();
    }

    public synchronized float wavePoseProgress(String uuid,long nowMillis) {
        EntityAnimationBinding binding=entityAnimations.get(uuid);
        if(binding==null || binding.durationMillis()<=0 || nowMillis<binding.startedAtMillis()) return 0;
        return Math.clamp((nowMillis-binding.startedAtMillis())/(float)binding.durationMillis(),0F,1F);
    }

    /** Server-selected animation state for a bound event display. */
    public synchronized String entityAnimationForEntity(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return "";
        }
        EntityAnimationBinding binding = entityAnimations.get(uuid);
        return binding == null ? "" : binding.animationId();
    }

    /**
     * Server-selected health presentation for the articulated guardian.
     * Unknown or missing values deliberately fall back to FULL so a malformed
     * visual suffix can never hide a gameplay entity or affect its hitbox.
     */
    public synchronized String tentacleHealthStateForEntity(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return "FULL";
        }
        EntityAnimationBinding binding = entityAnimations.get(uuid);
        return binding == null ? "FULL" : binding.healthState();
    }

    /**
     * Server-selected target used only to turn the local visual toward the
     * current victim.  The server still owns contact, locking and damage.
     */
    /** Accepted server HP changes flash the mesh without restarting its attack clip. */
    public synchronized boolean tentacleHurtFlashAt(String uuid, long nowMillis) {
        TentacleHealthPulse pulse = tentacleHealthPulses.get(uuid);
        return pulse != null && nowMillis >= 0L && nowMillis < pulse.untilMillis();
    }

    private void updateTentacleHealthPulse(String uuid, String phase, long nowMillis) {
        for (String part : phase.split("\\|", -1)) {
            if (!part.startsWith("hp=")) continue;
            try {
                double health = Double.parseDouble(part.substring(3));
                if (!Double.isFinite(health) || health < 0.0D || health > 100_000.0D) return;
                TentacleHealthPulse previous = tentacleHealthPulses.get(uuid);
                long until = previous == null ? 0L : health < previous.health()
                        ? nowMillis + 200L : previous.untilMillis();
                tentacleHealthPulses.put(uuid, new TentacleHealthPulse(health, until));
            } catch (NumberFormatException ignored) { /* Optional visual-only field. */ }
            return;
        }
    }

    public synchronized String tentacleRoleForEntity(String uuid) {
        EntityAnimationBinding binding = entityAnimations.get(uuid);
        return binding == null ? "LEGACY" : binding.role();
    }

    public synchronized String tentacleTargetForEntity(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return "";
        }
        EntityAnimationBinding binding = entityAnimations.get(uuid);
        return binding == null ? "" : binding.targetId();
    }

    /**
     * Resolve a smooth client pose from the server state. The elapsed time is
     * visual-only; server marker timing remains authoritative for gameplay.
     */
    public synchronized EndRiftTentaclePose.TentaclePose tentaclePoseForEntity(
            String uuid, long elapsedTicks) {
        EndRiftTentaclePose.TentaclePose pose = EndRiftTentacleRenderer.poseFor(
                visualForEntity(uuid), entityAnimationForEntity(uuid), elapsedTicks);
        EntityAnimationBinding binding = entityAnimations.get(uuid);
        return pose == null || binding == null ? pose : pose.withRigScale(binding.roleScale());
    }

    /** Resolve a pose from the phase receipt timeline rather than entity age. */
    public synchronized EndRiftTentaclePose.TentaclePose tentaclePoseForEntityAt(
            String uuid, long nowMillis) {
        if (uuid == null || uuid.isBlank() || nowMillis < 0L) {
            return EndRiftTentaclePose.TentaclePose.identity();
        }
        EntityAnimationBinding binding = entityAnimations.get(uuid);
        if (binding == null) {
            return null;
        }
        return resolveTentaclePose(binding, visualForEntity(uuid), nowMillis, stableSeed(uuid));
    }

    /** IDs are used by the renderer only as a bounded lookup hint. */
    public synchronized Set<String> eventVisualEntityIds() {
        return Set.copyOf(entityVisuals.keySet());
    }

    /**
     * Whether a server unbind explicitly disabled marker-based fallback for
     * this display. The marker can remain on its ItemStack after a viewer-only
     * clear, so renderers must honor this per-client state.
     */
    public synchronized boolean isEntityRenderSuppressed(String uuid) {
        return uuid != null && !uuid.isBlank() && suppressedEntityRenders.contains(uuid);
    }

    /**
     * Exposes the server-bound visual contract currently held by the client.
     * The command using this method is deliberately read-only: it reports the
     * UUID, selected variant, model, geometry, texture and animation set that
     * the renderer will resolve, plus resource availability at this client.
     */
    public synchronized List<String> selectionDiagnosticLines() {
        List<String> lines = new ArrayList<>();
        if (!bossUuid.isBlank()) {
            String visual = bossVisualId.isBlank() ? "END_RIFT_GUARDIAN_V1" : bossVisualId;
            var texture = EndEventTextureCatalog.textureForVisual(visual);
            lines.add("entity=" + bossUuid + " "
                    + EndermanRendererSelection.diagnosticLineForVisual(
                    visual, texture, EndEventTextureCatalog.isAvailable(texture))
                    + ", phase=" + bossPhaseForEntity(bossUuid)
                    + ", animation=" + bossAnimationForEntity(bossUuid));
        }
        entityVisuals.keySet().stream().sorted().forEach(uuid -> {
            String visual = entityVisuals.get(uuid).visualId();
            var texture = EndEventTextureCatalog.textureForVisual(visual);
            lines.add("entity=" + uuid + " "
                    + EndermanRendererSelection.diagnosticLineForVisual(
                    visual, texture, EndEventTextureCatalog.isAvailable(texture))
                    + ", animation=" + entityAnimationForEntity(uuid));
        });
        return List.copyOf(lines);
    }

    public synchronized TentacleAnimationSnapshot tentacleAnimationSnapshot(String uuid) {
        EntityAnimationBinding binding = uuid == null ? null : entityAnimations.get(uuid);
        if (binding == null) {
            return null;
        }
        return new TentacleAnimationSnapshot(binding.instanceId(), binding.animationId(),
                binding.stateStartServerTick(), binding.startedAtMillis(), binding.durationMillis(),
                binding.healthState(), binding.targetId(), binding.role(), binding.roleScale());
    }

    public synchronized String bossUuid() {
        return bossUuid;
    }

    public synchronized String bossPhaseForEntity(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return "";
        }
        if (guardianActors.containsKey(uuid)) return "RAGE";
        BossPhaseBinding binding = bossPhase.get(uuid);
        if (binding == null) return "";
        if (bossBar != null && Objects.equals(bossBar.bossUuid(), uuid)
                && Objects.equals(bossBar.instanceId(), binding.instanceId())) return bossBar.phaseId();
        String phase = basePhase(binding.phaseId());
        return BOSS_PHASES.contains(phase) ? phase : "";
    }

    /** Returns the current model animation without exposing the wire suffix as a phase id. */
    public synchronized String bossAnimationForEntity(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return "";
        }
        GuardianActorBinding actor = guardianActors.get(uuid);
        if (actor != null) return actor.frame().action().name();
        BossPhaseBinding binding = bossPhase.get(uuid);
        if (binding == null) {
            return "";
        }
        String raw = binding.phaseId() == null ? "" : binding.phaseId().trim();
        int separator = raw.indexOf('|');
        if (separator >= 0) {
            return normalizeAnimation(raw.substring(separator + 1));
        }
        // The strict V4 codec carries the canonical animation alone. Legacy
        // adapters used PHASE|ANIMATION, but a bare GROUND_SLAM is not idle.
        if (BossAnimationId.isKnown(raw)) return normalizeAnimation(raw);
        BossBarState bar = bossBar;
        if (bar != null && Objects.equals(bar.bossUuid(), uuid)
                && Objects.equals(bar.instanceId(), binding.instanceId())
                && !"NONE".equals(bar.castState())) {
            return normalizeAnimation(bar.castState());
        }
        return "IDLE_BREATH";
    }

    public synchronized String bossCastStateForEntity(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return "NONE";
        }
        BossBarState bar = bossBar;
        if (bar != null && Objects.equals(bar.bossUuid(), uuid)
                && Objects.equals(bar.instanceId(), bossBindingInstance)) {
            return bar.castState();
        }
        BossPhaseBinding binding = bossPhase.get(uuid);
        if (binding == null || binding.phaseId() == null) {
            return "NONE";
        }
        String raw = binding.phaseId();
        int separator = raw.indexOf('|');
        if (separator < 0) {
            return "NONE";
        }
        String animation = normalizeAnimation(raw.substring(separator + 1));
        return BOSS_CAST_STATES.contains(animation) ? animation : "NONE";
    }

    public synchronized long bossPhaseTransitionMillisForEntity(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return 0L;
        }
        BossPhaseBinding binding = bossPhase.get(uuid);
        return binding == null ? 0L : binding.transitionDurationMillis();
    }

    /**
     * Returns the client clock elapsed since the latest server-selected boss
     * animation cue.  A new cue always starts at zero, so one-shot clips are
     * not evaluated against the entity's unrelated lifetime.
     */
    public synchronized long bossAnimationElapsedMillisForEntity(String uuid, long nowMillis) {
        if (uuid == null || uuid.isBlank() || nowMillis < 0L) {
            return 0L;
        }
        GuardianActorBinding actor = guardianActors.get(uuid);
        if (actor != null) {
            return actor.loopPhaseMillis() + actor.frame().elapsedAt(nowMillis - actor.receivedAt());
        }
        BossPhaseBinding binding = bossPhase.get(uuid);
        if (binding == null) {
            return 0L;
        }
        return Math.max(0L, nowMillis - binding.startedAtMillis());
    }

    public synchronized String controlInstanceId() {
        return controlInstance;
    }

    public synchronized String eventId() {
        return eventId;
    }

    public synchronized long generation() {
        return generation;
    }

    public synchronized void clear() {
        clearEffects();
        suppressedEntityRenders.clear();
        eventId = "";
        generation = 0L;
    }

    private boolean bindBoss(EndEventPacket packet) {
        if (packet.subjectId().isBlank() || packet.instanceId().isBlank()) {
            return false;
        }
        if (!Objects.equals(bossUuid, packet.subjectId())) {
            bossPhase.clear();
            bossBar = null;
        }
        bossUuid = packet.subjectId();
        bossBindingInstance = packet.instanceId();
        bossVisualId = packet.visualId().isBlank() ? "END_RIFT_GUARDIAN_V1" : packet.visualId();
        return true;
    }

    private boolean unbindBoss(EndEventPacket packet) {
        if (bossUuid.isBlank() || !Objects.equals(bossBindingInstance, packet.instanceId())) {
            return false;
        }
        bossPhase.remove(bossUuid);
        bossBar = null;
        bossUuid = "";
        bossBindingInstance = "";
        bossVisualId = "";
        return true;
    }

    public synchronized boolean applyBossPhase(EndEventPacket packet) {
        return applyBossPhase(packet, System.currentTimeMillis());
    }

    private synchronized boolean applyBossPhase(EndEventPacket packet, long nowMillis) {
        if (packet.subjectId().isBlank()
                || packet.instanceId().isBlank()
                || packet.phaseId().isBlank()
                || bossUuid.isBlank()
                || !Objects.equals(bossUuid, packet.subjectId())
                || !Objects.equals(bossBindingInstance, packet.instanceId())) {
            return false;
        }
        BossPhaseBinding previous = bossPhase.get(packet.subjectId());
        long cocoonLength = me.copimine.protocol.BossAnimationPlayback.cocoonClipMillis(
                bossCueAnimation(packet.phaseId()));
        long elapsed = cocoonLength == 0L ? 0L
                : me.copimine.protocol.BossAnimationPlayback.cocoonElapsedMillis(
                        bossCueAnimation(packet.phaseId()), packet.durationMillis());
        if (elapsed < 0L) return false;
        if (previous != null && Objects.equals(previous.instanceId(), packet.instanceId())
                && Objects.equals(previous.phaseId(), packet.phaseId()) && cocoonLength == 0L) {
            // Per-viewer binding heartbeats reassert presentation; they do not
            // restart a nine-second slam or its client impact timeline.
            return true;
        }
        bossPhase.put(packet.subjectId(), new BossPhaseBinding(
                packet.instanceId(),
                packet.phaseId(),
                packet.durationMillis(),
                nowMillis - elapsed));
        return true;
    }

    private static String bossCueAnimation(String phaseSpec) {
        int separator = phaseSpec.lastIndexOf('|');
        return BossAnimationId.fromWire(phaseSpec.substring(separator + 1)).wireId();
    }

    private boolean bindEntity(EndEventPacket packet, long nowMillis) {
        if (packet.subjectId().isBlank() || packet.instanceId().isBlank() || packet.visualId().isBlank()) {
            return false;
        }
        suppressedEntityRenders.remove(packet.subjectId());
        EntityVisualBinding current = entityVisuals.get(packet.subjectId());
        if (current != null
                && Objects.equals(current.instanceId(), packet.instanceId())
                && Objects.equals(current.visualId(), packet.visualId())) {
            // Server bindings are also heartbeats. Replacing the animation
            // snapshot here restarts looping client clips on every heartbeat.
            return true;
        }
        if (current == null && entityVisuals.size() >= MAX_ENTITY_BINDINGS) {
            return false;
        }
        tentacleHealthPulses.remove(packet.subjectId());
        trialAnimations.remove(packet.subjectId());
        guardianActors.remove(packet.subjectId());
        entityVisuals.put(packet.subjectId(), new EntityVisualBinding(packet.instanceId(), packet.visualId()));
        entityAnimations.put(packet.subjectId(), new EntityAnimationBinding(
                packet.instanceId(), "READY", -1L, nowMillis, 60_000L, "FULL", "",
                "LEGACY", 1.0F, null, 0L, 0L));
        return true;
    }

    private boolean unbindEntity(EndEventPacket packet) {
        if (packet.subjectId().isBlank() || packet.instanceId().isBlank()) {
            return false;
        }
        EntityVisualBinding binding = entityVisuals.get(packet.subjectId());
        if (binding != null && !Objects.equals(binding.instanceId(), packet.instanceId())) {
            return false;
        }
        entityVisuals.remove(packet.subjectId());
        entityAnimations.remove(packet.subjectId());
        trialAnimations.remove(packet.subjectId());
        guardianActors.remove(packet.subjectId());
        tentacleHealthPulses.remove(packet.subjectId());
        suppressedEntityRenders.add(packet.subjectId());
        while (suppressedEntityRenders.size() > MAX_RENDER_SUPPRESSIONS) {
            suppressedEntityRenders.remove(suppressedEntityRenders.iterator().next());
        }
        return true;
    }

    private boolean applyEntityPhase(EndEventPacket packet, long nowMillis) {
        if (packet.subjectId().isBlank() || packet.instanceId().isBlank()
                || packet.phaseId().isBlank()) {
            return false;
        }
        EntityVisualBinding visual = entityVisuals.get(packet.subjectId());
        EntityAnimationBinding binding = entityAnimations.get(packet.subjectId());
        if (visual == null || binding == null
                || !Objects.equals(visual.instanceId(), packet.instanceId())
                || !Objects.equals(binding.instanceId(), packet.instanceId())) {
            return false;
        }
        if (packet.phaseId().startsWith("GACT1|")) {
            final me.copimine.protocol.GuardianActorFrame frame;
            try { frame = me.copimine.protocol.GuardianActorFrame.parse(packet.phaseId()); }
            catch (IllegalArgumentException invalid) { return false; }
            if (!frame.matchesVisual(visual.visualId())) return false;
            GuardianActorBinding old = guardianActors.get(packet.subjectId());
            if (old != null && (frame.cast() < old.frame().cast()
                    || frame.cast() == old.frame().cast() && frame.action() != old.frame().action())) return false;
            if (old != null && frame.cast() == old.frame().cast()
                    && old.frame().elapsedAt(nowMillis-old.receivedAt()) > frame.elapsedMillis()) return true;
            // A looping decoy cue is renewed under a NEW cast every ten seconds
            // (the wire cap), carrying elapsed zero. Keep the time already
            // played so the idle breath or run cycle continues from the same
            // phase instead of popping back to its first frame.
            //
            // Between renewals the server sends heartbeats under the SAME cast
            // with an advancing elapsed. Those must not accumulate the phase:
            // the frame's own elapsed already advances, so adding the previous
            // segment again would double-count and run the clip fast.
            long loopPhase = old == null ? 0L : old.loopPhaseMillis();
            if (old != null && frame.cast() != old.frame().cast()
                    && frame.action() == old.frame().action()
                    && loopsGuardianAction(frame.action())) {
                loopPhase = old.loopPhaseMillis()
                        + old.frame().elapsedAt(nowMillis - old.receivedAt());
            } else if (old != null && frame.action() != old.frame().action()) {
                // A genuinely new action drops the carried phase.
                loopPhase = 0L;
            }
            guardianActors.put(packet.subjectId(),
                    new GuardianActorBinding(frame, nowMillis, loopPhase));
            return true;
        }
        if (packet.phaseId().startsWith("TRIAL1|")) {
            final me.copimine.protocol.Wave7AnimationFrame cue;
            try { cue = me.copimine.protocol.Wave7AnimationFrame.parse(packet.phaseId()); }
            catch (IllegalArgumentException invalid) { return false; }
            if (!cue.matchesVisual(visual.visualId())) return false;
            TrialBinding old = trialAnimations.get(packet.subjectId());
            if (old != null && cue.cast() < old.frame().cast()) return false;
            if (old != null && cue.cast() == old.frame().cast()
                    && (cue.action() != old.frame().action()
                    || cue.stage().ordinal() < old.frame().stage().ordinal())) return false;
            // Heartbeats correct drift without restarting the same authored pose.
            if (old != null && old.frame().cast() == cue.cast() && old.frame().stage() == cue.stage()
                    && old.frame().advance(nowMillis - old.receivedAt()).elapsedMillis() > cue.elapsedMillis()) return true;
            trialAnimations.put(packet.subjectId(), new TrialBinding(cue, nowMillis));
            return true;
        }
        boolean tentacleVisual = EndRiftTentacleModel.VISUAL_ID.equals(visual.visualId());
        String phase = packet.phaseId().split("\\|", -1)[0].trim().toUpperCase(Locale.ROOT);
        boolean ritualPhase = phase.startsWith("RITUAL_");
        boolean wavePhase = phase.startsWith("WAVE_");
        if (wavePhase && (!knownWavePose(phase) || !wavePoseVisual(visual.visualId()))) return false;
        if (("WAVE_CHARGE".equals(phase) || "WAVE_MISS".equals(phase))
                && !RiftRamVisualPolicy.isRiftRamVisual(visual.visualId())) return false;
        if ((phase.startsWith("WAVE_HAIL_") || "WAVE_FALL".equals(phase) || "WAVE_LANCE_WINDUP".equals(phase))
                && !"END_RIFT_SPIRE_HARBINGER_V1".equals(visual.visualId())) return false;
        if (ritualPhase && (!"END_RIFT_RITUAL_CASTER_V1".equals(visual.visualId())
                || !knownRitualCasterPhase(phase))) return false;
        AnimationCue cue = parseAnimationCue(packet.phaseId(), tentacleVisual, ritualPhase || wavePhase);
        String animation = cue.animationId();
        if (tentacleVisual && !EndRiftTentacleModel.supportsAnimation(animation)) {
            return false;
        }
        long durationMillis = packet.durationMillis() > 0L
                ? packet.durationMillis() : EndRiftTentacleAnimator.durationTicks(animation) * 50L;
        boolean sameClip = tentacleVisual
                ? EndRiftTentacleAnimator.sameClip(binding.animationId(), animation)
                : Objects.equals(binding.animationId(), animation);
        boolean continuousAttack=tentacleVisual
                && EndRiftTentacleAnimator.continuousAttackTransition(binding.animationId(),animation);
        boolean keepClock = sameClip
                && (cue.ageMillis() < 0L || "PERMANENT".equals(binding.role()));
        EndRiftTentaclePose.TentaclePose blendFrom = continuousAttack ? null : sameClip || !tentacleVisual
                ? binding.blendFromPose()
                : resolveTentaclePose(binding, visual.visualId(), nowMillis,
                        stableSeed(packet.subjectId()));
        if (tentacleVisual) updateTentacleHealthPulse(packet.subjectId(), packet.phaseId(), nowMillis);
        entityAnimations.put(packet.subjectId(), new EntityAnimationBinding(
                packet.instanceId(), animation,
                sameClip ? binding.stateStartServerTick() : cue.stateStartServerTick(),
                keepClock ? binding.startedAtMillis()
                        : nowMillis - Math.max(0L, cue.ageMillis()),
                sameClip ? binding.durationMillis() : durationMillis,
                cue.healthState(), cue.targetId(), cue.role(), cue.roleScale(), blendFrom,
                sameClip ? binding.blendStartedAtMillis() : blendFrom == null ? 0L : nowMillis,
                sameClip ? binding.blendDurationMillis()
                        : blendFrom == null ? 0L : TENTACLE_POSE_BLEND_MILLIS));
        return true;
    }

    private static EndRiftTentaclePose.TentaclePose resolveTentaclePose(
            EntityAnimationBinding binding, String visualId, long nowMillis, long seed) {
        long elapsedMillis = Math.max(0L, nowMillis - binding.startedAtMillis());
        EndRiftTentaclePose.TentaclePose current = EndRiftTentacleRenderer.poseForAt(
                visualId, binding.animationId(), elapsedMillis,
                binding.durationMillis(), seed);
        if ("UNDER_PLAYER".equals(binding.role())) {
            current=EndRiftTentacleAnimator.ambushPose(binding.animationId(),elapsedMillis,binding.durationMillis(),seed);
        }
        if (binding.blendFromPose() == null || binding.blendDurationMillis() <= 0L) {
            return current.withRigScale(binding.roleScale());
        }
        float linear = (float) ((nowMillis - binding.blendStartedAtMillis())
                / (double) binding.blendDurationMillis());
        if (!Float.isFinite(linear) || linear >= 1.0F) {
            return current.withRigScale(binding.roleScale());
        }
        float t = Math.max(0.0F, linear);
        float smooth = t * t * (3.0F - 2.0F * t);
        return EndRiftTentaclePose.TentaclePose.lerp(binding.blendFromPose(), current, smooth)
                .withRigScale(binding.roleScale());
    }

    private static boolean knownRitualCasterPhase(String phase) {
        return switch (phase) {
            case "RITUAL_CHANNEL", "RITUAL_WINDUP", "RITUAL_RELEASE", "RITUAL_COMBAT" -> true;
            default -> false;
        };
    }

    private static boolean knownWavePose(String phase) {
        return Set.of("WAVE_COMBAT", "WAVE_WINDUP", "WAVE_RELEASE", "WAVE_RECOVER", "WAVE_FROZEN",
                "WAVE_HIT", "WAVE_DEATH", "WAVE_ROAR", "WAVE_CHARGE", "WAVE_MISS",
                "WAVE_HAIL_AIM", "WAVE_HAIL_CHARGE", "WAVE_HAIL_RELEASE", "WAVE_LANCE_WINDUP",
                "WAVE_FALL").contains(phase);
    }

    private static boolean wavePoseVisual(String visual) {
        if (RiftRamVisualPolicy.isRiftRamVisual(visual)) return true;
        return Set.of("END_RIFT_ENDERMAN_V1", "END_RIFT_MATERIALIZED_OBSERVER_V1", "END_RIFT_ELITE_V1", "END_RIFT_SKELETON_V1", "END_RIFT_ELITE_SKELETON_V1",
                "END_RIFT_SPIRE_HARBINGER_V1",
                "END_RIFT_SPIDER_V1", "END_RIFT_ELITE_SPIDER_V1", "END_RIFT_WAVE_GUARDIAN_ENDERMAN_V1",
                "END_RIFT_ZOMBIE_V1", "END_RIFT_ELITE_ZOMBIE_V1",
                "END_RIFT_WAVE_GUARDIAN_SKELETON_V1", "END_RIFT_WAVE_GUARDIAN_SPIDER_V1",
                "END_RIFT_RITUAL_GUARD_ENDERMAN_V1", "END_RIFT_RITUAL_GUARD_SKELETON_V1", "END_RIFT_RITUAL_GUARD_SPIDER_V1",
                // Wave 7 named trials. Their attacks are resolved by the plugin,
                // so no vanilla animation state ever becomes true for them; the
                // only thing that can animate them is this lease.
                "END_RIFT_WAVE7_WARDEN_V1", "END_RIFT_WAVE7_ARCHMAGE_V1", "END_RIFT_WAVE7_MARKSMAN_V1").contains(visual);
    }

    /** Wave preparation/recovery is a short lease, not an indefinite animation binding. */
    public synchronized String wavePoseForEntity(String uuid, long nowMillis) {
        EntityAnimationBinding binding = entityAnimations.get(uuid);
        if (binding == null || !knownWavePose(binding.animationId())) return "";
        return nowMillis < binding.startedAtMillis() || nowMillis - binding.startedAtMillis() >= binding.durationMillis()
                ? "WAVE_COMBAT" : binding.animationId();
    }

    private static AnimationCue parseAnimationCue(String raw, boolean tentacleVisual, boolean ritualPhase) {
        String value = raw == null ? "" : raw.trim();
        String[] parts = value.split("\\|", -1);
        String animation = ritualPhase ? parts[0].trim().toUpperCase(Locale.ROOT) : tentacleVisual
                ? normalizeTentacleAnimation(parts.length == 0 ? value : parts[0])
                : normalizeAnimation(parts.length == 0 ? value : parts[0]);
        long stateStartServerTick = -1L;
        String healthState = "FULL";
        String targetId = "";
        String role = "LEGACY";
        float roleScale = 1.0F;
        long ageMillis = -1L;
        for (int index = 1; index < parts.length; index++) {
            String part = parts[index].trim();
            if (part.startsWith("t=")) {
                try {
                    long parsed = Long.parseLong(part.substring(2));
                    if (parsed >= 0L) {
                        stateStartServerTick = parsed;
                    }
                } catch (NumberFormatException ignored) {
                    // A missing optional server tick does not make gameplay fail.
                }
            } else if (tentacleVisual && part.startsWith("age=")) {
                try {
                    ageMillis = Math.clamp(Long.parseLong(part.substring(4)), 0L, 120_000L);
                } catch (NumberFormatException ignored) {
                    // Legacy visual packets use the receipt clock.
                }
            } else if (part.startsWith("health=")) {
                healthState = normalizeHealthState(part.substring("health=".length()));
            } else if (part.startsWith("target=")) {
                targetId = normalizeTargetId(part.substring("target=".length()));
            } else if (tentacleVisual && part.startsWith("role=")) {
                String candidate = part.substring("role=".length()).toUpperCase(Locale.ROOT);
                if (Set.of("PERMANENT", "UNDER_PLAYER", "TEMPORARY", "SMALL").contains(candidate)) {
                    role = candidate;
                }
            } else if (tentacleVisual && part.startsWith("scale=")) {
                try {
                    float candidate = Float.parseFloat(part.substring("scale=".length()));
                    if (Float.isFinite(candidate) && candidate >= 0.2F && candidate <= 1.0F) {
                        roleScale = candidate;
                    }
                } catch (NumberFormatException ignored) {
                    // Old or malformed optional presentation fields retain the full-size fallback.
                }
            }
        }
        if (!Set.of("SMALL", "UNDER_PLAYER", "TEMPORARY").contains(role)) {
            roleScale = 1.0F;
        }
        return new AnimationCue(animation, stateStartServerTick, healthState, targetId, role, roleScale, ageMillis);
    }

    private static String normalizeTentacleAnimation(String animationId) {
        String normalized = animationId == null ? "" : animationId.trim().toUpperCase(Locale.ROOT);
        if (EndRiftTentacleModel.supportsAnimation(normalized)) {
            return normalized;
        }
        CopiMineClientLogger.warnFromServer("Unknown End Rift tentacle animation in event packet: " + normalized);
        return "UNKNOWN";
    }

    private static long stableSeed(String uuid) {
        return EndRiftTentacleAnimator.stableSeed(uuid);
    }

    private static String normalizeTargetId(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isBlank()) {
            return "";
        }
        try {
            return UUID.fromString(normalized).toString();
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }

    private boolean startControl(EndEventPacket packet, long nowMillis) {
        if (packet.instanceId().isBlank() || packet.durationMillis() <= 0L) {
            return false;
        }
        boolean swap = packet.controlId().startsWith("swap:");
        String mode = swap ? "SWAP" : "REVERSE";
        String target = normalizeTargetId(packet.subjectId());
        if (swap && (target.isBlank() || packet.controlId().isBlank())) {
            return false;
        }
        if (Objects.equals(controlInstance, packet.instanceId())) {
            // A retransmitted START is an idempotent delivery confirmation.
            // It must not turn a ten-second effect into a longer one.
            return Objects.equals(controlMode, mode)
                    && Objects.equals(controlTargetUuid, target)
                    && Objects.equals(controlPairId, swap ? packet.controlId() : "");
        }
        if (!controlInstance.isBlank() && nowMillis < controlExpiresAt) {
            // The server owns the one-active-effect invariant.  Refuse a
            // second instance until the current deadline has elapsed rather
            // than silently replacing the first effect.
            return false;
        }
        controlInstance = packet.instanceId();
        controlMode = mode;
        controlTargetUuid = target;
        controlPairId = swap ? packet.controlId() : "";
        controlExpiresAt = nowMillis + packet.durationMillis();
        return true;
    }

    private boolean stopControl(EndEventPacket packet) {
        if (controlInstance.isBlank() || !Objects.equals(controlInstance, packet.instanceId())) {
            return false;
        }
        controlInstance = "";
        controlMode = "";
        controlTargetUuid = "";
        controlPairId = "";
        controlExpiresAt = 0L;
        return true;
    }

    private boolean isControlActive(String expectedMode, long nowMillis) {
        if (nowMillis < 0L || controlInstance.isBlank() || nowMillis >= controlExpiresAt) {
            controlInstance = "";
            controlMode = "";
            controlTargetUuid = "";
            controlPairId = "";
            controlExpiresAt = 0L;
            return false;
        }
        return Objects.equals(controlMode, expectedMode);
    }

    private static String basePhase(String phaseId) {
        if (phaseId == null) {
            return "";
        }
        int separator = phaseId.indexOf('|');
        return phaseId.substring(0, separator < 0 ? phaseId.length() : separator)
                .trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeAnimation(String animationId) {
        if (animationId == null || animationId.isBlank()) {
            return BossAnimationId.IDLE_BREATH.wireId();
        }
        String raw = animationId.replace('|', '_').trim();
        BossAnimationId resolved = BossAnimationId.fromWire(raw);
        if (resolved == BossAnimationId.UNKNOWN
                && !BossAnimationId.UNKNOWN.wireId().equalsIgnoreCase(raw)) {
            CopiMineClientLogger.warnFromServer("Unknown End Rift animation in event packet: " + raw);
        }
        return resolved.wireId();
    }

    private void clearEffects() {
        bossUuid = "";
        bossBindingInstance = "";
        bossVisualId = "";
        bossBar = null;
        bossPhase.clear();
        entityVisuals.clear();
        entityAnimations.clear();
        trialAnimations.clear();
        guardianActors.clear();
        tentacleHealthPulses.clear();
        controlInstance = "";
        controlMode = "";
        controlTargetUuid = "";
        controlPairId = "";
        controlExpiresAt = 0L;
    }

    private boolean acceptEnvelope(EndEventPacket packet) {
        // Generation is the monotonic ordering key even when a new event ID is
        // introduced.  Compare it before adopting a different ID; otherwise a
        // delayed packet from the previous event can clear the current event
        // and resurrect stale client visuals.
        if (!eventId.isBlank() && packet.generation() < generation) {
            return false;
        }
        if (!eventId.isBlank() && !Objects.equals(eventId, packet.eventId())) {
            clearEffects();
            eventId = packet.eventId();
            generation = packet.generation();
        } else if (!Objects.equals(eventId, packet.eventId())) {
            eventId = packet.eventId();
            generation = packet.generation();
        } else if (packet.generation() > generation) {
            generation = packet.generation();
        }
        return true;
    }

    private static final Set<String> BOSS_PHASES = Set.of(
            "AWAKENING", "HUNT", "RIFT", "OVERLOAD", "RAGE", "LAST_SEAL");
    private static final Set<String> BOSS_CAST_STATES = Set.of(
            "NONE", "TELEGRAPHING", "EXECUTING", "RECOVERY");

    public record BossBarState(
            String instanceId,
            String bossUuid,
            String phaseId,
            String castState,
            int health,
            int maxHealth,
            float progress,
            boolean visible,
            long updatedAtMillis,
            int shieldLiving,
            int shieldTotal,
            boolean grounded) {
        public BossBarState(String instanceId, String bossUuid, String phaseId,
                            String castState, int health, int maxHealth, float progress,
                            boolean visible, long updatedAtMillis, int shieldLiving, int shieldTotal) {
            this(instanceId, bossUuid, phaseId, castState, health, maxHealth, progress,
                    visible, updatedAtMillis, shieldLiving, shieldTotal, false);
        }

        /** Backwards-compatible view for callers that predate the shield ledger. */
        public BossBarState(String instanceId, String bossUuid, String phaseId,
                            String castState, int health, int maxHealth, float progress,
                            boolean visible, long updatedAtMillis) {
            this(instanceId, bossUuid, phaseId, castState, health, maxHealth, progress,
                    visible, updatedAtMillis, 0, 0);
        }
    }

    private record EntityVisualBinding(String instanceId, String visualId) {
    }

    private record EntityAnimationBinding(String instanceId, String animationId,
                                          long stateStartServerTick,
                                          long startedAtMillis, long durationMillis,
                                          String healthState, String targetId,
                                          String role, float roleScale,
                                          EndRiftTentaclePose.TentaclePose blendFromPose,
                                          long blendStartedAtMillis,
                                          long blendDurationMillis) {
    }

    private record AnimationCue(String animationId, long stateStartServerTick,
                                String healthState, String targetId,
                                String role, float roleScale, long ageMillis) {
    }

    public record TentacleAnimationSnapshot(String instanceId, String animationId,
                                             long stateStartServerTick,
                                             long startedAtMillis, long durationMillis,
                                             String healthState, String targetId,
                                             String role, float roleScale) {
    }

    private record BossPhaseBinding(String instanceId, String phaseId, long transitionDurationMillis,
                                    long startedAtMillis) {
    }

    private static String normalizeHealthState(String value) {
        if (value == null) {
            return "FULL";
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "DAMAGED" -> "DAMAGED";
            case "CRITICAL" -> "CRITICAL";
            case "DEAD" -> "DEAD";
            default -> "FULL";
        };
    }
}
