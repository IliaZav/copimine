package me.copimine.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import me.copimine.protocol.ClientModHandshakePolicy;
import me.copimine.protocol.BridgeEnvelope;
import me.copimine.protocol.BridgeRequestCodec;
import me.copimine.protocol.BridgeSigningPolicy;
import me.copimine.protocol.EndEventBridgeBodyCodec;
import me.copimine.protocol.NarcoticsBridgeBodyCodec;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class ClientBridgeProtocol {
    public static final String MOD_CHANNEL = "copimine:client_bridge";
    public static final String MOD_CHANNEL_V4 = "copimine:client_bridge_v4";
    public static final int PROTOCOL_VERSION = ClientModHandshakePolicy.PROTOCOL_VERSION;
    public static final String TYPE_CLIENT_MOD_CHALLENGE = ClientModHandshakePolicy.CHALLENGE_MESSAGE_TYPE;
    public static final String TYPE_HELLO = "hello";
    public static final String TYPE_HEARTBEAT = "heartbeat";
    public static final String TYPE_CAPABILITIES_UPDATE = "capabilities_update";
    public static final String TYPE_VISUAL_ACK = "visual_ack";
    public static final String TYPE_VISUAL_FINISHED = "visual_finished";
    public static final String TYPE_VISUAL_ERROR = "visual_error";
    public static final String TYPE_VISUAL_START = "visual_start";
    public static final String TYPE_VISUAL_STOP = "visual_stop";
    public static final String TYPE_VISUAL_CLEAR_ALL = "visual_clear_all";
    public static final String TYPE_PING = "ping";
    public static final String TYPE_END_EVENT_PREFIX = "END_EVENT:";
    public static final String TYPE_END_BOSS_PHASE = "END_BOSS_PHASE";
    public static final String TYPE_END_BOSS_BAR = "END_BOSS_BAR";
    public static final String TYPE_PRISONER_ABILITY_REQUEST = "END_PRISONER_ABILITY_REQUEST";
    public static final String TYPE_PRISONER_STATE = "END_PRISONER_STATE";
    public static final String TYPE_PRISONER_CLEAR = "END_PRISONER_CLEAR";
    public static final String TYPE_END_WORLD_BEAM = "END_WORLD_BEAM";
    public static final String TYPE_END_WORLD_VFX_CLEAR = "END_WORLD_VFX_CLEAR";
    public static final Set<String> SUPPORTED_EFFECTS = Set.of(
            "DESATURATE",
            "COLOR_CONVOLVE",
            "SCAN_PINCUSHION",
            "GREEN_NOISE",
            "INVERT",
            "WOBBLE",
            "BLOBS",
            "PENCIL",
            "CHAOS",
            "OVERDOSE",
            "ZHUZEVO_TRIP"
    );

    private static final int MAX_HELLO_ATTEMPTS = 10;
    private static final long HELLO_RETRY_INTERVAL_MS = 1_000L;
    private static final long HEARTBEAT_INTERVAL_MS = 10_000L;

    private static int helloAttempts;
    private static boolean helloSent;
    private static boolean helloAcknowledged;
    private static boolean connected;
    private static long lastHelloAttemptAt;
    private static long lastHeartbeatSentAt;
    private static long lastServerPingAt;
    private static long lastAckSeq;
    private static String lastError = "";
    private static String sessionId = "";
    private static String clientVersion = CopiMineClient.CLIENT_VERSION;
    private static boolean irisShaderPackActive;
    private static boolean lastReportedIrisShaderPackActive;
    private static boolean irisDetectionFailureLogged;
    private static ClientVisualManager registeredVisualManager;
    private static final ClientBridgeConnectionState BRIDGE_V4_STATE = new ClientBridgeConnectionState();
    private static final ClientBridgeProtocolV4 BRIDGE_V4 = new ClientBridgeProtocolV4(
            BRIDGE_V4_STATE,
            BridgeSigningPolicy.parsePinnedPublicKey(),
            new ClientBridgeProtocolV4.Transport() {
                @Override
                public boolean canSendRequest() {
                    return ClientPlayNetworking.canSend(BridgeV4Payload.ID);
                }

                @Override
                public boolean sendRequest(byte[] requestBytes) {
                    if (!canSendRequest()) {
                        return false;
                    }
                    ClientPlayNetworking.send(new BridgeV4Payload(requestBytes));
                    return true;
                }

                @Override
                public void executeOnClient(Runnable task) {
                    Minecraft.getInstance().execute(task);
                }

                @Override
                public UUID currentPlayerUuid() {
                    Minecraft client = Minecraft.getInstance();
                    return client.player == null ? null : client.player.getUUID();
                }

                @Override
                public long currentTimeMillis() {
                    return System.currentTimeMillis();
                }
            },
            new ClientBridgeProtocolV4.MutationHandler() {
                @Override
                public void apply(BridgeRequestCodec.Sender sender, Object typedBody) {
                    applyV4Mutation(sender, typedBody);
                }

                @Override
                public BridgePayload applyNarcotics(NarcoticsBridgeBodyCodec.Body body,
                        BridgeEnvelope.Metadata metadata) {
                    ClientVisualManager manager = registeredVisualManager;
                    boolean applied = manager != null && manager.applyAuthenticatedRemoteVisual(
                            body, metadata.streamId(), metadata.counter());
                    if (applied) {
                        return BridgePayload.visualAck(body.sessionUuid().toString(), body.commandSeq(),
                                body.effectId(), ClientVisualReportPolicy.ackStatus(body.type()));
                    }
                    if (!ClientVisualReportPolicy.shouldReportStartError(body.type())) {
                        return null;
                    }
                    return BridgePayload.visualError(body.sessionUuid().toString(), body.commandSeq(),
                            body.effectId(), ClientVisualReportPolicy.errorReason(manager != null,
                                    manager == null ? null : manager.lastAuthenticatedRemoteVisualRejectionReason()));
                }

                @Override
                public void reportNarcotics(BridgePayload report) {
                    if (!ClientPlayNetworking.canSend(BridgePayload.ID)) {
                        return;
                    }
                    ClientPlayNetworking.send(report);
                    if (TYPE_VISUAL_ACK.equals(report.messageType())) {
                        lastAckSeq = report.seq();
                    } else if (TYPE_VISUAL_ERROR.equals(report.messageType())) {
                        lastError = report.reason();
                        CopiMineClientLogger.warnFromServer("Visual error reported to server: seq="
                                + report.seq() + ", effect=" + report.effectId() + ", reason=" + report.reason());
                    }
                }

                @Override
                public void clear(BridgeRequestCodec.Sender sender) {
                    clearV4Sender(sender);
                }
            });
    private static final EndEventClientState END_EVENT_STATE = new EndEventClientState();
    private static final EndEventWorldVfxManager END_EVENT_WORLD_VFX = new EndEventWorldVfxManager();
    private static final SignedSpellVisuals END_SPELL_VISUALS = new SignedSpellVisuals();
    private static final EndEventBlackFogManager END_EVENT_BLACK_FOG = new EndEventBlackFogManager();
    private static final EndEventPlayerVisualManager END_EVENT_PLAYER_VISUALS = new EndEventPlayerVisualManager();
    // The Wave 2 hunt mark drives the vanilla Enderman screen effect. It owns its own
    // ClientPostProcessController so it can never collide with a narcotics effect, which uses the
    // same controller slot for a different visual channel.
    private static final EndermanMarkShaderController ENDERMAN_MARK_SHADER =
            new EndermanMarkShaderController(new ClientPostProcessController());
    private static final WaveTwoPhantomActivationManager END_EVENT_WAVE_TWO_PHANTOM_ACTIVATIONS =
            new WaveTwoPhantomActivationManager();
    private static final WaveTwoPhantomLayoutManager END_EVENT_WAVE_TWO_PHANTOM_LAYOUTS =
            new WaveTwoPhantomLayoutManager();
    private static final PrisonerHudController PRISONER_HUD = new PrisonerHudController();

    private ClientBridgeProtocol() {
    }

    public static void registerNetworking(ClientVisualManager manager) {
        registeredVisualManager = manager;
        // A channel that is registered on the client appears in the player's
        // ADVERTISE payload, which is what the server checks when it says
        // "client-mod-channel-not-registered". If the client ever registers
        // LATE (or not at all) the only evidence used to be a server-side
        // disconnect with no local counterpart, so record both halves here:
        // the moment receivers are actually installed, and whether the
        // connection advertises them. Without this line a rejection is
        // indistinguishable from a missing mod on the player's side.
        CopiMineClientLogger.info("CopiMineClient receivers registering: channel=" + MOD_CHANNEL
                + ", v4=" + MOD_CHANNEL_V4 + ", version=" + clientVersion);
        PayloadTypeRegistry.serverboundPlay().register(BridgePayload.ID, BridgePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BridgePayload.ID, BridgePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(BridgeV4Payload.ID, BridgeV4Payload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BridgeV4Payload.ID, BridgeV4Payload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(BridgePayload.ID, (payload, context) -> {
            if (payload.protocol() != PROTOCOL_VERSION) {
                lastError = "protocol-mismatch:" + payload.protocol();
                CopiMineClientLogger.warnFromServer("Rejected bridge payload because of protocol mismatch: " + payload.protocol());
                return;
            }
            if (TYPE_CLIENT_MOD_CHALLENGE.equals(payload.messageType())) {
                context.client().execute(() -> acceptClientModChallenge(payload));
                return;
            }
            if (payload.messageType().startsWith(TYPE_END_EVENT_PREFIX)) {
                CopiMineClientLogger.warnFromServer(
                        "Ignored unsigned v3 End Event mutation: " + payload.messageType());
                return;
            }
            switch (payload.messageType()) {
                case TYPE_PING -> context.client().execute(() -> {
                    if (!BridgeHandshakePolicy.acceptsAcknowledgement(
                            connected, helloSent, sessionId, payload.sessionId())) {
                        CopiMineClientLogger.warnFromServer(
                                "Ignored bridge handshake acknowledgement for an inactive or stale session");
                        return;
                    }
                    lastServerPingAt = System.currentTimeMillis();
                    if (!helloAcknowledged) {
                        CopiMineClientLogger.infoFromServer(
                                "Bridge handshake acknowledged: protocol=" + payload.protocol()
                                        + ", session=" + sessionId);
                    }
                    helloAcknowledged = true;
                    try {
                        BRIDGE_V4.acceptVerifiedSession(UUID.fromString(sessionId));
                    } catch (IllegalArgumentException invalidSession) {
                        lastError = "invalid-v3-session-id";
                        BRIDGE_V4.invalidateSession();
                        CopiMineClientLogger.warnFromServer("Ignored v3 PING with invalid session UUID");
                    }
                });
                case TYPE_VISUAL_START, TYPE_VISUAL_STOP, TYPE_VISUAL_CLEAR_ALL,
                        TYPE_PRISONER_ABILITY_REQUEST -> CopiMineClientLogger.warnFromServer(
                                "Ignored unsigned v3 server mutation: " + payload.messageType());
                case TYPE_VISUAL_ACK, TYPE_VISUAL_FINISHED, TYPE_VISUAL_ERROR -> {
                    // These reports are client-originated on v3 and are never server commands.
                }
                default -> {
                }
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(BridgeV4Payload.ID, (payload, context) -> {
            Minecraft client = context.client();
            UUID currentPlayer = client.player == null ? null : client.player.getUUID();
            BRIDGE_V4.onEnvelope(payload, currentPlayer, System.currentTimeMillis());
        });
    }

    private static void applyV4Mutation(BridgeRequestCodec.Sender sender, Object typedBody) {
        if (sender == BridgeRequestCodec.Sender.END_EVENT
                && typedBody instanceof EndEventBridgeBodyCodec.Body body) {
            if (body.type() == EndEventBridgeBodyCodec.Type.CONTEXT_BIND) {
                END_SPELL_VISUALS.bind(body, System.currentTimeMillis());
                return;
            }
            if (body.type() == EndEventBridgeBodyCodec.Type.END_SPELL_CAST) {
                END_SPELL_VISUALS.apply(body, System.currentTimeMillis());
                return;
            }
            if (body.type() == EndEventBridgeBodyCodec.Type.CONTEXT_UNBIND) {
                resetEndEventConnection();
                return;
            }
            if (body.type() == EndEventBridgeBodyCodec.Type.END_PLAYER_STATE
                    && "WAVE2_PHANTOM_ACTIVATION_V1".equals(body.visualId())) {
                CopiMineClientLogger.runFromServer(() -> {
                    boolean applied = END_EVENT_WAVE_TWO_PHANTOM_ACTIVATIONS.apply(body, System.currentTimeMillis());
                    logWorldVfxResult("END_PLAYER_STATE", toLegacyAdapterPayload(body), applied);
                });
                return;
            }
            if (body.type() == EndEventBridgeBodyCodec.Type.END_PLAYER_STATE
                    && "WAVE2_HUNT_MARK_V1".equals(body.visualId())) {
                END_EVENT_WAVE_TWO_PHANTOM_LAYOUTS.apply(body, System.currentTimeMillis());
            }
            if (body.type() == EndEventBridgeBodyCodec.Type.END_BOSS_BAR) {
                // The V4 body carries typed health/maxHealth. The legacy v3
                // envelope has no such fields, so the adapter used to squeeze
                // them into fadeInMillis/fadeOutMillis, which are clamped to
                // 10 000 and corrupted every bar above that. Route the typed
                // values straight to the boss-bar state; the v3 fallback in
                // applyEndEventPayload stays unchanged for old servers.
                CopiMineClientLogger.runFromServer(() -> {
                    boolean applied = applyTypedBossBar(END_EVENT_STATE, body,
                            System.currentTimeMillis());
                    logEndEventResult(TYPE_END_BOSS_BAR,
                            body.eventUuid().toString(), body.generation(), applied);
                });
                return;
            }
            BridgePayload payload = toLegacyAdapterPayload(body);
            CopiMineClientLogger.runFromServer(() -> applyEndEventPayload(payload));
            return;
        }
    }

    /**
     * Apply a signed V4 {@code END_BOSS_BAR} body without the legacy v3 fade
     * fields, which clamp every value to 10 000.
     *
     * <p>Package-private so the real production routing can be exercised by a
     * boundary test instead of re-implementing it.</p>
     */
    static boolean applyTypedBossBar(EndEventClientState state,
                                     EndEventBridgeBodyCodec.Body body, long nowMillis) {
        if (state == null || body == null
                || body.type() != EndEventBridgeBodyCodec.Type.END_BOSS_BAR) {
            return false;
        }
        EndEventPacket packet = EndEventPacket.fromBridgeBody(TYPE_END_BOSS_BAR, body);
        return state.applyBossBar(packet, body.progressOrIntensity(),
                clampHealth(body.health()), clampHealth(body.maxHealth()), nowMillis);
    }

    /** Saturating long-to-int health conversion; health never exceeds an int. */
    private static int clampHealth(long value) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, value));
    }

    private static void logEndEventResult(String eventType, String eventId, long generation,
                                          boolean applied) {
        if (applied) {
            CopiMineClientLogger.infoFromServer("End Rift client state applied: type=" + eventType
                    + ", event=" + eventId + ", generation=" + generation);
        } else {
            CopiMineClientLogger.warnFromServer("End Rift client state ignored packet: type="
                    + eventType + ", event=" + eventId);
        }
    }

    private static BridgePayload toLegacyAdapterPayload(EndEventBridgeBodyCodec.Body body) {
        return new BridgePayload(
                TYPE_END_EVENT_PREFIX + body.type().name(),
                PROTOCOL_VERSION,
                body.generation(),
                body.bodyTimestampMillis(),
                body.eventUuid().toString(),
                body.instanceId(),
                false, false, false, false, Set.of(),
                "",
                body.visualId(),
                (int) body.durationMillis(),
                body.progressOrIntensity(),
                (int) body.health(),
                (int) body.maxHealth(),
                body.subjectOrMode(),
                body.clearPolicy(),
                body.controlId(),
                body.reservedOne(),
                body.status());
    }

    private static void clearV4Sender(BridgeRequestCodec.Sender sender) {
        if (sender == BridgeRequestCodec.Sender.END_EVENT) {
            resetEndEventConnection();
            return;
        }
        ClientVisualManager manager = registeredVisualManager;
        if (manager != null) {
            manager.clearAuthenticatedRemoteVisuals();
        }
    }

    private static void applyEndEventPayload(BridgePayload payload) {
        try {
            String eventType = payload.messageType().substring(TYPE_END_EVENT_PREFIX.length());
            long nowMillis = System.currentTimeMillis();
            if (eventType.equals("END_ECHO_BIND") || eventType.equals("END_ECHO_STATE")
                    || eventType.equals("END_ECHO_REMOVE")) {
                EchoVanillaRenderer.apply(payload, nowMillis);
                return;
            }
            if ("END_PRESENTATION_RESUME".equals(eventType)) {
                Minecraft client = Minecraft.getInstance();
                if (!"PRESENTATION_RESUME_V1".equals(payload.shaderpack()) || client.player == null
                        || client.player.isDeadOrDying() || client.level == null
                        || !client.level.dimension().identifier().getPath().equals(payload.mode())) return;
                END_SPELL_VISUALS.resume(payload.sessionId(), payload.seq(), payload.timestampMillis());
                END_EVENT_WORLD_VFX.resumeAfterLocalExit(payload.sessionId(), payload.seq(), payload.timestampMillis());
                END_EVENT_BLACK_FOG.resumeAfterLocalExit(payload.sessionId(), payload.seq(), payload.timestampMillis());
                END_EVENT_PLAYER_VISUALS.resumeAfterLocalExit(payload.sessionId(), payload.seq(),
                        payload.timestampMillis(), payload.mode());
                return;
            }
            if (TYPE_END_WORLD_BEAM.equals(eventType)) {
                boolean applied = END_EVENT_WORLD_VFX.applyBeam(payload, nowMillis);
                logWorldVfxResult(eventType, payload, applied);
                return;
            }
            if (TYPE_END_WORLD_VFX_CLEAR.equals(eventType)) {
                boolean applied = END_EVENT_WORLD_VFX.applyClear(payload, nowMillis);
                logWorldVfxResult(eventType, payload, applied);
                return;
            }
            if ("END_FOG_STATE".equals(eventType)) {
                boolean applied = END_EVENT_BLACK_FOG.apply(payload, nowMillis);
                if (applied) BlackFogSmokeRuntime.tick(Minecraft.getInstance());
                logWorldVfxResult(eventType, payload, applied);
                return;
            }
            if ("END_PLAYER_STATE".equals(eventType)) {
                boolean applied = END_EVENT_PLAYER_VISUALS.apply(payload, nowMillis);
                logWorldVfxResult(eventType, payload, applied);
                return;
            }
            if (TYPE_PRISONER_STATE.equals(eventType)) {
                int deaths = Integer.parseInt(payload.mode());
                long[] cooldowns = parsePrisonerCooldowns(payload.clearPolicy());
                UUID prisoner = UUID.fromString(payload.clientVersion());
                boolean applied = "PRISONER_V1".equals(payload.shaderpack())
                        && PRISONER_HUD.applyState(payload.sessionId(), payload.seq(), prisoner,
                        deaths, cooldowns, PrisonerTargetEligibility.parse(payload.status()), nowMillis,
                        payload.timestampMillis());
                if (applied) {
                    CopiMineClientLogger.infoFromServer("End Rift prisoner HUD state applied: event="
                            + payload.sessionId() + ", generation=" + payload.seq());
                }
                return;
            }
            if (TYPE_PRISONER_CLEAR.equals(eventType)) {
                boolean applied = PRISONER_HUD.clear(payload.sessionId(), payload.seq());
                if (applied) {
                    CopiMineClientLogger.infoFromServer("End Rift prisoner input restored: event="
                            + payload.sessionId() + ", generation=" + payload.seq());
                }
                return;
            }
            if ("END_PRISONER_RESUME".equals(eventType)) {
                Minecraft client = Minecraft.getInstance();
                if ("PRISONER_SESSION_V1".equals(payload.shaderpack()) && client.player != null
                        && !client.player.isDeadOrDying() && client.level != null
                        && client.level.dimension().identifier().getPath().equals(payload.mode())
                        && client.player.getStringUUID().equals(payload.clientVersion())) {
                    PRISONER_HUD.resumeSession(payload.sessionId(), payload.seq());
                }
                return;
            }
            EndEventPacket packet = EndEventPacket.fromBridgePayload(
                    eventType, payload);
            boolean applied = TYPE_END_BOSS_BAR.equals(eventType)
                    ? END_EVENT_STATE.applyBossBar(packet, payload.intensity(),
                    payload.fadeInMillis(), payload.fadeOutMillis(), nowMillis)
                    : END_EVENT_STATE.apply(packet, nowMillis);
            if (applied) {
                CopiMineClientLogger.infoFromServer("End Rift client state applied: type=" + eventType + ", event=" + packet.eventId() + ", generation=" + packet.generation());
            } else {
                CopiMineClientLogger.warnFromServer("End Rift client state ignored packet: type=" + eventType + ", event=" + packet.eventId());
            }
        } catch (RuntimeException error) {
            CopiMineClientLogger.warnFromServer("End Rift client packet rejected", error);
        }
    }

    private static void logWorldVfxResult(String eventType, BridgePayload payload, boolean applied) {
        if (applied) {
            CopiMineClientLogger.infoFromServer("End Rift world VFX applied: type=" + eventType
                    + ", event=" + payload.sessionId() + ", generation=" + payload.seq());
        } else {
            CopiMineClientLogger.warnFromServer("End Rift world VFX ignored packet: type=" + eventType
                    + ", event=" + payload.sessionId());
        }
    }

    private static long[] parsePrisonerCooldowns(String raw) {
        if (raw == null || raw.length() > 64) {
            throw new IllegalArgumentException("Prisoner cooldown field exceeds bound");
        }
        String[] parts = raw.split("\\|", -1);
        if (parts.length != 4) {
            throw new IllegalArgumentException("Prisoner cooldown field must have four values");
        }
        long[] cooldowns = new long[4];
        for (int index = 0; index < cooldowns.length; index++) {
            cooldowns[index] = Long.parseLong(parts[index]);
        }
        return cooldowns;
    }

    public static boolean sendHello() {
        if (sessionId.isBlank()) {
            return false;
        }
        irisShaderPackActive = detectIrisShaderPackInUse();
        boolean visualsAvailable = detectServerVisualsAllowed();
        boolean shaderpackRuntimeAvailable = visualsAvailable && detectShaderpackRuntimeAvailable();
        ClientPlayNetworking.send(BridgePayload.hello(
                sessionId,
                clientVersion,
                supportedEffects(),
                visualsAvailable,
                shaderpackRuntimeAvailable,
                irisShaderPackActive
        ));
        helloSent = true;
        lastReportedIrisShaderPackActive = irisShaderPackActive;
        CopiMineClientLogger.info("Bridge hello sent: session=" + sessionId + ", shaderpackRuntimeAvailable=" + shaderpackRuntimeAvailable + ", irisActive=" + irisShaderPackActive);
        return true;
    }

    public static void sendCapabilitiesUpdate() {
        if (!connected || !helloSent || !helloAcknowledged || !ClientPlayNetworking.canSend(BridgePayload.ID)) {
            return;
        }
        irisShaderPackActive = detectIrisShaderPackInUse();
        boolean visualsAvailable = detectServerVisualsAllowed();
        boolean shaderpackRuntimeAvailable = visualsAvailable && detectShaderpackRuntimeAvailable();
        ClientPlayNetworking.send(BridgePayload.capabilitiesUpdate(
                sessionId,
                clientVersion,
                supportedEffects(),
                visualsAvailable,
                shaderpackRuntimeAvailable,
                irisShaderPackActive
        ));
        lastReportedIrisShaderPackActive = irisShaderPackActive;
        CopiMineClientLogger.info("Bridge capabilities update sent: irisActive=" + irisShaderPackActive + ", shaderpackRuntimeAvailable=" + shaderpackRuntimeAvailable);
    }

    public static void sendHeartbeat() {
        if (!connected || !helloSent || !helloAcknowledged || !ClientPlayNetworking.canSend(BridgePayload.ID)) {
            return;
        }
        boolean visualsAvailable = detectServerVisualsAllowed();
        boolean shaderpackRuntimeAvailable = visualsAvailable && detectShaderpackRuntimeAvailable();
        ClientPlayNetworking.send(BridgePayload.heartbeat(sessionId, visualsAvailable, shaderpackRuntimeAvailable, irisShaderPackActive));
        lastHeartbeatSentAt = System.currentTimeMillis();
    }

    public static void sendVisualAck(long seq, String effectId, String status) {
        if (!ClientPlayNetworking.canSend(BridgePayload.ID)) {
            return;
        }
        ClientPlayNetworking.send(BridgePayload.visualAck(sessionId, seq, effectId, status));
        lastAckSeq = seq;
    }

    public static void sendVisualFinished(long seq, String effectId, String reason) {
        if (!ClientPlayNetworking.canSend(BridgePayload.ID)) {
            return;
        }
        ClientPlayNetworking.send(BridgePayload.visualFinished(sessionId, seq, effectId, reason));
    }

    public static void sendVisualError(long seq, String effectId, String reason) {
        if (!ClientPlayNetworking.canSend(BridgePayload.ID)) {
            return;
        }
        lastError = reason == null ? "" : reason;
        ClientPlayNetworking.send(BridgePayload.visualError(sessionId, seq, effectId, reason));
        CopiMineClientLogger.warnFromServer("Visual error reported to server: seq=" + seq + ", effect=" + effectId + ", reason=" + reason);
    }

    public static void onJoin(UUID playerUuid) {
        if (playerUuid != null) {
            BRIDGE_V4.openConnection(playerUuid);
        } else {
            BRIDGE_V4.close();
        }
        resetEndEventConnection();
        connected = true;
        sessionId = "";
        helloAttempts = 0;
        helloSent = false;
        helloAcknowledged = false;
        lastHelloAttemptAt = 0L;
        lastHeartbeatSentAt = 0L;
        lastServerPingAt = 0L;
        lastAckSeq = 0L;
        lastError = "";
        irisShaderPackActive = false;
        lastReportedIrisShaderPackActive = false;
        irisDetectionFailureLogged = false;
        // Evidence for the server's "client-mod-channel-not-registered" verdict.
        // canSend() is true only when the active connection advertised this
        // channel to the server, so it answers "is the mod visible from the
        // server's side" at the exact moment the session opens.
        CopiMineClientLogger.info("Bridge session opened: " + sessionId + ", version=" + clientVersion
                + ", registered=" + ClientPlayNetworking.canSend(BridgePayload.ID)
                + ", v4registered=" + ClientPlayNetworking.canSend(BridgeV4Payload.ID));
    }

    private static long lastV4DiagnosticAt;

    public static void onDisconnect() {
        CopiMineClientLogger.info(BRIDGE_V4.diagnosticSummary());
        BRIDGE_V4.close();
        resetEndEventConnection();
        connected = false;
        helloAttempts = 0;
        helloSent = false;
        helloAcknowledged = false;
        lastHelloAttemptAt = 0L;
        lastHeartbeatSentAt = 0L;
        lastServerPingAt = 0L;
        lastAckSeq = 0L;
        lastError = "";
        sessionId = "";
        irisShaderPackActive = false;
        lastReportedIrisShaderPackActive = false;
        irisDetectionFailureLogged = false;
        CopiMineClientLogger.info("Bridge session closed");
    }

    public static void tickNetwork(Minecraft client) {
        long now = System.currentTimeMillis();
        BRIDGE_V4.tick(now);
        if (connected && now - lastV4DiagnosticAt >= 10_000L) {
            lastV4DiagnosticAt = now;
            CopiMineClientLogger.info(BRIDGE_V4.diagnosticSummary());
        }
        END_SPELL_VISUALS.tickAudio(Minecraft.getInstance());
        END_EVENT_WORLD_VFX.tick(now);
        END_EVENT_BLACK_FOG.tick(now);
        WaveMusicMix.tick(client, now);
        END_EVENT_PLAYER_VISUALS.tick(now);
        EndEventTextureCatalog.beginTick();
        EchoVanillaRenderer.tick(client, now);
        tickHelloRetry(client);
        if (!connected || client.getConnection() == null || !helloAcknowledged) {
            return;
        }
        irisShaderPackActive = detectIrisShaderPackInUse();
        if (irisShaderPackActive != lastReportedIrisShaderPackActive) {
            sendCapabilitiesUpdate();
        }
        if (lastHeartbeatSentAt == 0L || now - lastHeartbeatSentAt >= HEARTBEAT_INTERVAL_MS) {
            sendHeartbeat();
        }
    }

    public static void tickHelloRetry(Minecraft client) {
        if (!BridgeHandshakePolicy.shouldAttemptHello(
                connected, sessionId, helloAcknowledged, helloAttempts, MAX_HELLO_ATTEMPTS)
                || client.getConnection() == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (lastHelloAttemptAt != 0L && now - lastHelloAttemptAt < HELLO_RETRY_INTERVAL_MS) {
            return;
        }
        lastHelloAttemptAt = now;
        try {
            helloAttempts++;
            sendHello();
        } catch (RuntimeException error) {
            CopiMineClientLogger.error("Bridge hello retry failed", error);
        }
    }

    private static void acceptClientModChallenge(BridgePayload payload) {
        if (!connected) {
            return;
        }
        if (!ClientModHandshakePolicy.isValidChallenge(
                payload.messageType(),
                TYPE_CLIENT_MOD_CHALLENGE,
                payload.sessionId(),
                payload.mode(),
                CopiMineClient.MOD_ID,
                payload.protocol(),
                PROTOCOL_VERSION
        )) {
            lastError = "invalid-client-mod-challenge";
            CopiMineClientLogger.warnFromServer("Rejected malformed or unexpected CopiMineClient challenge");
            return;
        }
        if (!sessionId.equals(payload.sessionId())) {
            BRIDGE_V4.invalidateSession();
            resetHandshakeForChallenge(payload.sessionId());
        }
        if (!helloSent) {
            try {
                helloAttempts = 1;
                lastHelloAttemptAt = System.currentTimeMillis();
                if (!sendHello()) {
                    helloAttempts = 0;
                    lastHelloAttemptAt = 0L;
                }
            } catch (RuntimeException error) {
                lastError = "client-mod-hello-failed";
                CopiMineClientLogger.error("Unable to answer CopiMineClient server challenge", error);
            }
        }
    }

    private static void resetHandshakeForChallenge(String challengeId) {
        sessionId = challengeId;
        helloAttempts = 0;
        helloSent = false;
        helloAcknowledged = false;
        lastHelloAttemptAt = 0L;
        lastHeartbeatSentAt = 0L;
        lastServerPingAt = 0L;
        lastAckSeq = 0L;
        lastError = "";
    }

    public static String handshakeStatusLine() {
        return "protocol=" + PROTOCOL_VERSION
                + ", session=" + (sessionId.isBlank() ? "-" : sessionId)
                + ", helloSent=" + (helloSent ? "yes" : "no")
                + ", helloAck=" + (helloAcknowledged ? "yes" : "no")
                + ", attempts=" + helloAttempts + "/" + MAX_HELLO_ATTEMPTS
                + ", lastHeartbeat=" + ageSeconds(lastHeartbeatSentAt)
                + ", lastPing=" + ageSeconds(lastServerPingAt)
                + ", lastAckSeq=" + lastAckSeq
                + ", irisShaderPackActive=" + (irisShaderPackActive ? "yes" : "no")
                + ", shaderpackRuntimeAvailable=" + (detectShaderpackRuntimeAvailable() ? "yes" : "no")
                + ", renderer=shaderpack-first+post-process-fallback"
                + ", lastError=" + (lastError.isBlank() ? "-" : lastError)
                + "; " + BRIDGE_V4.diagnosticSummary();
    }

    public static boolean isIrisShaderPackActive() {
        return irisShaderPackActive;
    }

    public static EndEventClientState endEventState() {
        return END_EVENT_STATE;
    }

    public static PrisonerHudController prisonerHud() {
        return PRISONER_HUD;
    }

    public static boolean isPrisonerModeActive() {
        Minecraft client = Minecraft.getInstance();
        return client.player != null && PRISONER_HUD.activeFor(client.player.getUUID());
    }

    /** Send a single selected target only in response to a Q/W/E/R key press. */
    public static void sendPrisonerAbility(PrisonerHudController.Ability ability) {
        if (!connected || !helloSent || !helloAcknowledged || !BRIDGE_V4.isReady(BridgeRequestCodec.Sender.END_EVENT)) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || ability == null
                || !PRISONER_HUD.activeFor(client.player.getUUID())) {
            return;
        }
        PrisonerTargetSelector.Preview preview = PrisonerTargetSelector.preview(client);
        String targetUuid = preview.targetUuidFor(ability);
        if (targetUuid.isBlank()) {
            return;
        }
        try {
            BRIDGE_V4.sendPrisonerAbility(
                    UUID.fromString(PRISONER_HUD.eventId()),
                    PRISONER_HUD.generation(),
                    ability.name(),
                    java.util.Optional.of(UUID.fromString(targetUuid)));
        } catch (IllegalArgumentException invalidUuid) {
            CopiMineClientLogger.warn("Rejected prisoner ability request with invalid event or target UUID");
        }
    }

    public static boolean isBoundEndBoss(String uuid) {
        return END_EVENT_STATE.isBossBound(uuid);
    }

    public static String endEventVisualForEntity(String uuid) {
        return END_EVENT_STATE.visualForEntity(uuid);
    }

    public static boolean isEndEventEntityRenderSuppressed(String uuid) {
        return END_EVENT_STATE.isEntityRenderSuppressed(uuid);
    }

    public static Set<String> endEventVisualEntityIds() {
        return END_EVENT_STATE.eventVisualEntityIds();
    }

    public static String endEventAnimationForEntity(String uuid) {
        return END_EVENT_STATE.entityAnimationForEntity(uuid);
    }

    public static String endEventWavePoseForEntity(String uuid) {
        return END_EVENT_STATE.wavePoseForEntity(uuid, System.currentTimeMillis());
    }

    public static String endEventTentacleHealthForEntity(String uuid) {
        return END_EVENT_STATE.tentacleHealthStateForEntity(uuid);
    }

    public static String endEventTentacleTargetForEntity(String uuid) {
        return END_EVENT_STATE.tentacleTargetForEntity(uuid);
    }

    public static EndRiftTentaclePose.TentaclePose endEventTentaclePoseForEntity(
            String uuid, long elapsedTicks) {
        return END_EVENT_STATE.tentaclePoseForEntity(uuid, elapsedTicks);
    }

    public static EndRiftTentaclePose.TentaclePose endEventTentaclePoseAt(
            String uuid, long nowMillis) {
        return END_EVENT_STATE.tentaclePoseForEntityAt(uuid, nowMillis);
    }

    public static String bossPhaseForEntity(String uuid) {
        return END_EVENT_STATE.bossPhaseForEntity(uuid);
    }

    public static long bossPhaseTransitionMillisForEntity(String uuid) {
        return END_EVENT_STATE.bossPhaseTransitionMillisForEntity(uuid);
    }

    public static String bossAnimationForEntity(String uuid) {
        return END_EVENT_STATE.bossAnimationForEntity(uuid);
    }

    public static float bossAnimationElapsedTicksForEntity(String uuid, long nowMillis) {
        long elapsedMillis = END_EVENT_STATE.bossAnimationElapsedMillisForEntity(uuid, nowMillis);
        return elapsedMillis / 50.0F;
    }

    static boolean firingBeam(String uuid) {
        return uuid.equals(END_EVENT_STATE.bossUuid()) && END_SPELL_VISUALS.hasChestBeam(System.currentTimeMillis());
    }

    public static String bossCastStateForEntity(String uuid) {
        return END_EVENT_STATE.bossCastStateForEntity(uuid);
    }

    public static EndEventClientState.BossBarState endBossBar() {
        return END_EVENT_STATE.bossBar();
    }

    /**
     * Return the server-authoritative maximum only for the currently bound
     * End Rift boss.  Every ordinary entity keeps Minecraft's native value.
     */
    public static double projectedBossMaxHealth(String entityUuid, double nativeMaxHealth) {
        return EndRiftBossHealthProjection.resolveMaxHealth(
                entityUuid, nativeMaxHealth, END_EVENT_STATE.bossUuid(), END_EVENT_STATE.bossBar());
    }

    public static boolean isBossHealthProjected(String entityUuid) {
        return EndRiftBossHealthProjection.isProjected(
                entityUuid, END_EVENT_STATE.bossUuid(), END_EVENT_STATE.bossBar());
    }

    public static boolean hasMaterializedObserverLift(String entityId) {
        if (entityId == null || entityId.isBlank()) return false;
        java.util.UUID id;
        try {
            id = java.util.UUID.fromString(entityId);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        return END_SPELL_VISUALS.hasObserverLift(id.getMostSignificantBits() ^ id.getLeastSignificantBits(),
                System.currentTimeMillis());
    }

    public static void clearEndEventState() {
        END_EVENT_STATE.clear();
        clearEndEventLocalPresentation();
    }

    /** Death hides local player effects while keeping signed entity model bindings. */
    public static void clearEndEventLocalPresentation() {
        ENDERMAN_MARK_SHADER.update(false);
        END_EVENT_WORLD_VFX.clear();
        END_SPELL_VISUALS.suspend();
        END_EVENT_BLACK_FOG.clear();
        END_EVENT_PLAYER_VISUALS.clear();
        END_EVENT_WAVE_TWO_PHANTOM_ACTIVATIONS.clearPresentation();
        END_EVENT_WAVE_TWO_PHANTOM_LAYOUTS.clearPresentation();
        EchoVanillaRenderer.clear();
        PRISONER_HUD.clear();
    }

    private static void resetEndEventConnection() {
        ENDERMAN_MARK_SHADER.update(false);
        END_EVENT_STATE.clear();
        END_EVENT_WORLD_VFX.reset();
        END_SPELL_VISUALS.reset();
        END_EVENT_BLACK_FOG.reset();
        END_EVENT_PLAYER_VISUALS.reset();
        END_EVENT_WAVE_TWO_PHANTOM_ACTIVATIONS.reset();
        END_EVENT_WAVE_TWO_PHANTOM_LAYOUTS.reset();
        EchoVanillaRenderer.reset();
        PRISONER_HUD.reset();
    }

    public static float endEventBlackFogEndBlocks(String dimension, long nowMillis) {
        return END_EVENT_BLACK_FOG.fogEndBlocks(dimension, nowMillis);
    }

    public static EndEventBlackFogManager endEventBlackFog() {
        return END_EVENT_BLACK_FOG;
    }

    public static EndEventBridgeBodyCodec.ArenaBounds endEventArenaBounds(String eventId, long generation) {
        return BRIDGE_V4.arenaBounds(eventId, generation);
    }

    public static EndEventPlayerVisualManager endEventPlayerVisuals() {
        return END_EVENT_PLAYER_VISUALS;
    }

    public static EndermanMarkShaderController endermanMarkShader() {
        return ENDERMAN_MARK_SHADER;
    }

    static WaveTwoPhantomActivationManager waveTwoPhantomActivations() {
        return END_EVENT_WAVE_TWO_PHANTOM_ACTIVATIONS;
    }

    static WaveTwoPhantomLayoutManager waveTwoPhantomLayouts() {
        return END_EVENT_WAVE_TWO_PHANTOM_LAYOUTS;
    }

    public static void renderEndEventWorldVfx(net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext context) {
        END_EVENT_WORLD_VFX.render(context);
        END_SPELL_VISUALS.render(context);
    }

    public static void renderEndEventTentacles(
            net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext context) {
        EndRiftTentacleRenderer.render(context);
    }

    public static EndEventWorldVfxManager endEventWorldVfx() {
        return END_EVENT_WORLD_VFX;
    }

    private static Set<String> supportedEffects() {
        Set<String> supported = new LinkedHashSet<>();
        supported.add("ECHO_PRESENTATION_V1");
        supported.add("TRIAL_ANIMATION_V1");
        supported.add("TENTACLE_ROLE_POSE_V1");
        for (String effectId : SUPPORTED_EFFECTS) {
            supported.add(effectId.toUpperCase(Locale.ROOT));
        }
        return supported;
    }

    private static String ageSeconds(long timestampMillis) {
        if (timestampMillis <= 0L) {
            return "-";
        }
        return Math.max(0L, (System.currentTimeMillis() - timestampMillis) / 1000L) + "s ago";
    }

    private static boolean managerStatusAllowsServerVisuals(ClientVisualManager manager) {
        return manager != null && manager.serverVisualsAllowed();
    }

    private static boolean detectServerVisualsAllowed() {
        return managerStatusAllowsServerVisuals(registeredVisualManager);
    }

    private static boolean detectShaderpackRuntimeAvailable() {
        return registeredVisualManager != null && registeredVisualManager.shaderpackRuntimeAvailable();
    }

    private static boolean detectIrisShaderPackInUse() {
        try {
            if (!FabricLoader.getInstance().isModLoaded("iris")) {
                return false;
            }
            Class<?> irisApiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object irisApi = irisApiClass.getMethod("getInstance").invoke(null);
            Object value = irisApiClass.getMethod("isShaderPackInUse").invoke(irisApi);
            return value instanceof Boolean enabled && enabled;
        } catch (Throwable error) {
            if (!irisDetectionFailureLogged) {
                irisDetectionFailureLogged = true;
                lastError = "iris-detect-failed:" + error.getClass().getSimpleName();
                CopiMineClientLogger.warn("Iris shader-pack detection failed; runtime diagnostics may be degraded", error);
            }
            return false;
        }
    }
}
