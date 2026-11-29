package me.copimine.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class CopiMineClient implements ClientModInitializer {
    public static final String MOD_ID = "copimineclient";
    public static final String CLIENT_VERSION = FabricLoader.getInstance()
            .getModContainer(MOD_ID)
            .map(container -> container.getMetadata().getVersion().getFriendlyString())
            .orElse("unknown");

    private final ClientConfig config = ClientConfig.load();
    private static ClientConfig sharedConfig;

    /** Read-only access for the HUD renderers; never null after client init. */
    public static ClientConfig config() { return sharedConfig; }
    private final ClientVisualManager visualManager = new ClientVisualManager(config);
    private final ClientPostProcessController postProcessController = new ClientPostProcessController();
    private final ShaderpackRegistry shaderpackRegistry = new ShaderpackRegistry();
    private final ShaderpackExporter shaderpackExporter = new ShaderpackExporter(shaderpackRegistry);
    private final FallbackPostProcessRuntime fallbackRuntime = new FallbackPostProcessRuntime(postProcessController);
    private final IrisShaderpackRuntime irisShaderpackRuntime = new IrisShaderpackRuntime(config, shaderpackRegistry, shaderpackExporter);
    private final ShaderRuntimeManager shaderRuntimeManager = new ShaderRuntimeManager(
            shaderpackRegistry,
            shaderpackExporter,
            irisShaderpackRuntime,
            fallbackRuntime
    );

    @Override
    public void onInitializeClient() {
        CopiMineClientLogger.info("CopiMineClient bootstrap started");
        sharedConfig = config;
        SpellVisualRenderer.setQuality(config.spellVisualQuality());
        SpellVisualRenderer.setReducedMotion(config.reducedMotion());
        BossCameraShakeRuntime.configure(config);
        shaderRuntimeManager.initialize();
        visualManager.setShaderRuntimeManager(shaderRuntimeManager);
        ClientBridgeProtocol.registerNetworking(visualManager);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("copimineclient", "hud"),
                (drawContext, ignoredTickCounter) -> {
            visualManager.render(drawContext);
            ClientBridgeProtocol.endEventWorldVfx().renderHud(drawContext);
            EndEventPlayerVisualRenderer.render(drawContext);
            PrisonerHudRenderer.render(drawContext);
            // The Guardian bar is drawn by EndRiftBossBarHudMixin in the
            // vanilla boss-bar slot, so it stacks with other bars instead of
            // overlaying them from a fixed top anchor.
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            ClientBridgeProtocol.renderEndEventWorldVfx(context);
            ClientBridgeProtocol.renderEndEventTentacles(context);
            PrisonerTargetSelector.render(context);
            EndRiftGuardianShieldRenderer.render(context);
            RitualSphereRenderer.render(context);
            WaveTwoPhantomRenderer.render(context);
            BlackFogChamberRenderer.render(context);
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            visualManager.tick(ClientBridgeProtocol::sendVisualFinished);
            boolean dead = client.player != null && client.player.isDeadOrDying();
            if (dead && !observedLocalDeath) {
                if (visualManager.hasActiveVisuals()) {
                    visualManager.clearAll(ClientBridgeProtocol::sendVisualFinished, "death", true);
                }
                ClientBridgeProtocol.clearEndEventLocalPresentation();
            }
            observedLocalDeath = dead;
            ClientBridgeProtocol.tickNetwork(client);
            BlackFogSmokeRuntime.tick(client);
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            PrisonerTargetSelector.invalidatePreview();
            ClientBridgeProtocol.onJoin(client.player == null ? null : client.player.getUUID());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            PrisonerTargetSelector.invalidatePreview();
            observedLocalDeath = false;
            eventPresentationDimension = "";
            ClientBridgeProtocol.onDisconnect();
            BlackFogSmokeRuntime.clear();
            EndRiftBossBarHud.resetTrackingForTest();
            RiftRamBossBarHud.clearState();
            Wave7MinibossBossBarHud.clearState();
            visualManager.clearAll("disconnect", true);
        });
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> {
            PrisonerTargetSelector.invalidatePreview();
            visualManager.clearAll(ClientBridgeProtocol::sendVisualFinished, "world_change", true);
            String dimension = level == null ? "" : level.dimension().identifier().toString();
            if (dimension.isEmpty() || !dimension.equals(eventPresentationDimension)) {
                ClientBridgeProtocol.clearEndEventState();
            } else {
                ClientBridgeProtocol.clearEndEventLocalPresentation();
            }
            eventPresentationDimension = dimension;
            BlackFogSmokeRuntime.clear();
            EndRiftBossBarHud.resetTrackingForTest();
            RiftRamBossBarHud.clearState();
            Wave7MinibossBossBarHud.clearState();
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> registerCommands(dispatcher));
        CopiMineClientLogger.info("CopiMineClient bootstrap finished");
    }

    private boolean observedLocalDeath;
    private String eventPresentationDimension = "";

    private void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(
                ClientCommands.literal("copimineclient")
                        .then(ClientCommands.literal("camera-shake")
                                .then(ClientCommands.literal("off").executes(context -> {
                                    config.setBossCameraShakeStrength(0);
                                    context.getSource().sendFeedback(Component.literal("Тряска камеры босса выключена"));
                                    return 1;
                                }))
                                .then(ClientCommands.literal("on").executes(context -> {
                                    config.setBossCameraShakeStrength(0.65D);
                                    context.getSource().sendFeedback(Component.literal("Тряска камеры босса включена"));
                                    return 1;
                                })))
                        .then(ClientCommands.literal("spell-quality")
                                .then(ClientCommands.literal("full").executes(context -> {
                                    config.setSpellVisualQuality(SpellVisualGeometry.Quality.FULL);
                                    SpellVisualRenderer.setQuality(SpellVisualGeometry.Quality.FULL);
                                    context.getSource().sendFeedback(Component.literal("Плотность мешей заклинаний: FULL"));
                                    return 1;
                                }))
                                .then(ClientCommands.literal("balanced").executes(context -> {
                                    config.setSpellVisualQuality(SpellVisualGeometry.Quality.BALANCED);
                                    SpellVisualRenderer.setQuality(SpellVisualGeometry.Quality.BALANCED);
                                    context.getSource().sendFeedback(Component.literal("Плотность мешей заклинаний: BALANCED"));
                                    return 1;
                                }))
                                .then(ClientCommands.literal("reduced").executes(context -> {
                                    config.setSpellVisualQuality(SpellVisualGeometry.Quality.REDUCED);
                                    SpellVisualRenderer.setQuality(SpellVisualGeometry.Quality.REDUCED);
                                    context.getSource().sendFeedback(Component.literal("Плотность мешей заклинаний: REDUCED"));
                                    return 1;
                                })))
                        .then(ClientCommands.literal("reduced-motion")
                                .then(ClientCommands.literal("on").executes(context -> {
                                    config.setReducedMotion(true);
                                    SpellVisualRenderer.setReducedMotion(true);
                                    context.getSource().sendFeedback(Component.literal(
                                            "Reduced motion ON: spell pulses stilled, warning geometry unchanged"));
                                    return 1;
                                }))
                                .then(ClientCommands.literal("off").executes(context -> {
                                    config.setReducedMotion(false);
                                    SpellVisualRenderer.setReducedMotion(false);
                                    context.getSource().sendFeedback(Component.literal(
                                            "Reduced motion OFF: authored spell motion restored"));
                                    return 1;
                                })))
                        .then(ClientCommands.literal("status")
                                .executes(context -> {
                                    context.getSource().sendFeedback(Component.literal(visualManager.statusLine()));
                                    context.getSource().sendFeedback(Component.literal(ClientBridgeProtocol.handshakeStatusLine()));
                                    context.getSource().sendFeedback(Component.literal("active=" + visualManager.activeSummary()));
                                    context.getSource().sendFeedback(Component.literal("spellQuality=" + SpellVisualRenderer.quality()));
                                    context.getSource().sendFeedback(Component.literal(
                                            "reducedMotion=" + SpellVisualRenderer.reducedMotion()));
                                    EndEventClientState endEvent = ClientBridgeProtocol.endEventState();
                                    context.getSource().sendFeedback(Component.literal(
                                            "endEvent=" + (endEvent.eventId().isBlank() ? "-" : endEvent.eventId())
                                                    + ", generation=" + endEvent.generation()
                                                    + ", bossBound=" + endEvent.hasBossBinding()
                                                    + ", prisonerMode=" + ClientBridgeProtocol.isPrisonerModeActive()));
                                    return 1;
                                }))
                        .then(ClientCommands.literal("diagnose")
                                .executes(context -> {
                                    context.getSource().sendFeedback(Component.literal("CopiMineClient diagnose"));
                                    context.getSource().sendFeedback(Component.literal("Bridge: " + ClientBridgeProtocol.handshakeStatusLine()));
                                    for (String line : shaderRuntimeManager.diagnosticLines()) {
                                        context.getSource().sendFeedback(Component.literal(line));
                                    }
                                    return 1;
                                }))
                        .then(ClientCommands.literal("protocol")
                                .executes(context -> {
                                    context.getSource().sendFeedback(Component.literal(
                                            "protocol=" + ClientBridgeProtocol.PROTOCOL_VERSION
                                                    + ", channel=" + ClientBridgeProtocol.MOD_CHANNEL));
                                    return 1;
                                }))
                        .then(ClientCommands.literal("endrift")
                        .then(ClientCommands.literal("textures")
                                .executes(context -> {
                                    context.getSource().sendFeedback(Component.literal("End Rift textures:"));
                                    for (String line : EndEventTextureCatalog.diagnosticLines()) {
                                        context.getSource().sendFeedback(Component.literal(" - " + line));
                                    }
                                    return 1;
                                }))
                        .then(ClientCommands.literal("selection")
                                .executes(context -> {
                                    EndEventClientState endEvent = ClientBridgeProtocol.endEventState();
                                    var lines = endEvent.selectionDiagnosticLines();
                                    context.getSource().sendFeedback(Component.literal(
                                            "End Rift renderer selections: " + lines.size()));
                                    if (lines.isEmpty()) {
                                        context.getSource().sendFeedback(Component.literal(
                                                " - no server-bound event visuals in client state"));
                                    } else {
                                        for (String line : lines) {
                                            context.getSource().sendFeedback(Component.literal(" - " + line));
                                        }
                                    }
                                    return 1;
                                     }))
                         .then(ClientCommands.literal("health")
                                .executes(context -> {
                                    EndEventClientState endEvent = ClientBridgeProtocol.endEventState();
                                    EndEventClientState.BossBarState bar = endEvent.bossBar();
                                    if (bar == null || !endEvent.hasActiveBossBar()) {
                                        context.getSource().sendFeedback(Component.literal(
                                                "End Rift boss health: no active server snapshot; native values are unchanged"));
                                        return 1;
                                    }
                                    context.getSource().sendFeedback(Component.literal(
                                            "End Rift boss health: boss=" + bar.bossUuid()
                                                    + ", packet=" + bar.health() + "/" + bar.maxHealth()
                                                    + ", progress=" + bar.progress()
                                                    + ", projection=UUID-bound client maximum"));
                                    return 1;
                                 })))
                         .then(ClientCommands.literal("debug")
                                .then(ClientCommands.literal("on").executes(context -> {
                                    config.setDebugOverlay(true);
                                    context.getSource().sendFeedback(Component.literal("CopiMineClient: debug enabled"));
                                    return 1;
                                }))
                                .then(ClientCommands.literal("off").executes(context -> {
                                    config.setDebugOverlay(false);
                                    context.getSource().sendFeedback(Component.literal("CopiMineClient: debug disabled"));
                                    return 1;
                                })))
                        .then(ClientCommands.literal("reload")
                                .executes(context -> {
                                    config.reload();
                                    SpellVisualRenderer.setQuality(config.spellVisualQuality());
                                    shaderRuntimeManager.initialize();
                                    context.getSource().sendFeedback(Component.literal("CopiMineClient: config and shaderpacks reloaded"));
                                    return 1;
                                }))
                        .then(ClientCommands.literal("shader")
                                .then(ClientCommands.literal("status")
                                        .executes(context -> {
                                            context.getSource().sendFeedback(Component.literal(shaderRuntimeManager.statusLine()));
                                            for (String line : shaderRuntimeManager.exporterSummaryLines()) {
                                                context.getSource().sendFeedback(Component.literal(" - " + line));
                                            }
                                            return 1;
                                        }))
                                .then(ClientCommands.literal("diagnose")
                                        .executes(context -> {
                                            for (String line : shaderRuntimeManager.diagnosticLines()) {
                                                context.getSource().sendFeedback(Component.literal(line));
                                            }
                                            return 1;
                                        }))
                                .then(ClientCommands.literal("list")
                                        .executes(context -> {
                                            for (ShaderpackRegistry.ShaderpackProfile profile : shaderRuntimeManager.registry().profiles()) {
                                                context.getSource().sendFeedback(Component.literal(
                                                        profile.id()
                                                                + " -> file=" + profile.zipName()
                                                                + ", runtime=" + profile.runtimeKind().name()
                                                                + ", fallback=" + profile.normalizedFallbackEffectId()
                                                                + ", original=" + profile.originalName()
                                                                + ", note=" + profile.note()
                                                ));
                                            }
                                            return 1;
                                        }))
                                .then(ClientCommands.literal("validate")
                                        .executes(context -> {
                                            shaderRuntimeManager.initialize();
                                            context.getSource().sendFeedback(Component.literal("Shader registry revalidated"));
                                            for (String line : shaderRuntimeManager.exporterSummaryLines()) {
                                                context.getSource().sendFeedback(Component.literal(" - " + line));
                                            }
                                            return 1;
                                        }))
                                .then(ClientCommands.literal("runtime")
                                        .executes(context -> {
                                            context.getSource().sendFeedback(Component.literal(shaderRuntimeManager.statusLine()));
                                            for (String line : shaderRuntimeManager.runtimeLines()) {
                                                context.getSource().sendFeedback(Component.literal(" - " + line));
                                            }
                                            return 1;
                                        }))
                                .then(ClientCommands.literal("test")
                                        .then(ClientCommands.argument("shaderId", StringArgumentType.word())
                                                .executes(context -> {
                                                    String shaderId = StringArgumentType.getString(context, "shaderId");
                                                    boolean applied = visualManager.startLocalShaderTest(shaderId, 30);
                                                    context.getSource().sendFeedback(Component.literal(applied
                                                            ? "Local shader test started: " + shaderId + " / route=" + visualManager.activeRuntimeRouteName() + " / " + visualManager.runtimeStatus()
                                                            : "Local shader test failed: " + shaderId + " / " + shaderRuntimeManager.lastError().name() + " / " + visualManager.lastFailureReason()));
                                                    return applied ? 1 : 0;
                                                })
                                                .then(ClientCommands.argument("seconds", IntegerArgumentType.integer(1, 600))
                                                        .executes(context -> {
                                                            String shaderId = StringArgumentType.getString(context, "shaderId");
                                                            int seconds = IntegerArgumentType.getInteger(context, "seconds");
                                                            boolean applied = visualManager.startLocalShaderTest(shaderId, seconds);
                                                            context.getSource().sendFeedback(Component.literal(applied
                                                                    ? "Local shader test started: " + shaderId + " / " + seconds + "s / route=" + visualManager.activeRuntimeRouteName() + " / " + visualManager.runtimeStatus()
                                                                    : "Local shader test failed: " + shaderId + " / " + shaderRuntimeManager.lastError().name() + " / " + visualManager.lastFailureReason()));
                                                            return applied ? 1 : 0;
                                                        }))))
                                .then(ClientCommands.literal("selftest")
                                        .executes(context -> {
                                            int passed = 0;
                                            int failed = 0;
                                            int skipped = 0;
                                            for (ShaderpackRegistry.ShaderpackProfile profile : shaderRuntimeManager.registry().profiles()) {
                                                boolean applied = visualManager.startLocalShaderTest(profile.id(), 2);
                                                boolean unsupportedByDesign = !profile.irisCompatible();
                                                String line = profile.id()
                                                        + " -> "
                                                        + (applied ? "OK" : (unsupportedByDesign ? "SKIP_UNSUPPORTED" : "FAIL"))
                                                        + " / route=" + visualManager.activeRuntimeRouteName()
                                                        + " / status=" + visualManager.runtimeStatus()
                                                        + " / lastFailure=" + visualManager.lastFailureReason();
                                                context.getSource().sendFeedback(Component.literal(line));
                                                CopiMineClientLogger.info("shader selftest: " + line);
                                                visualManager.clearAll(ClientBridgeProtocol::sendVisualFinished, "shader-selftest");
                                                if (applied) {
                                                    passed++;
                                                } else if (unsupportedByDesign) {
                                                    skipped++;
                                                } else {
                                                    failed++;
                                                }
                                            }
                                            context.getSource().sendFeedback(Component.literal("Selftest summary: passed=" + passed + ", skipped=" + skipped + ", failed=" + failed));
                                            return failed == 0 ? 1 : 0;
                                        }))
                                .then(ClientCommands.literal("restore")
                                        .executes(context -> {
                                            visualManager.clearAll(ClientBridgeProtocol::sendVisualFinished, "manual-restore");
                                            context.getSource().sendFeedback(Component.literal("CopiMineClient: shader runtime restored"));
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("visual")
                                .then(ClientCommands.literal("test")
                                        .then(ClientCommands.argument("effectId", StringArgumentType.word())
                                                .executes(context -> {
                                                    String effectId = StringArgumentType.getString(context, "effectId");
                                                    visualManager.startLocalTest(effectId, 30, 1.0F);
                                                    context.getSource().sendFeedback(Component.literal("Local visual test started: " + effectId));
                                                    return 1;
                                                })
                                                .then(ClientCommands.argument("seconds", IntegerArgumentType.integer(1, 600))
                                                        .executes(context -> {
                                                            String effectId = StringArgumentType.getString(context, "effectId");
                                                            int seconds = IntegerArgumentType.getInteger(context, "seconds");
                                                            visualManager.startLocalTest(effectId, seconds, 1.0F);
                                                            context.getSource().sendFeedback(Component.literal("Local visual test started: " + effectId + " / " + seconds + "s"));
                                                            return 1;
                                                        })
                                                        .then(ClientCommands.argument("intensity", FloatArgumentType.floatArg(0.0F, 1.0F))
                                                                .executes(context -> {
                                                                    String effectId = StringArgumentType.getString(context, "effectId");
                                                                    int seconds = IntegerArgumentType.getInteger(context, "seconds");
                                                                    float intensity = FloatArgumentType.getFloat(context, "intensity");
                                                                    visualManager.startLocalTest(effectId, seconds, intensity);
                                                                    context.getSource().sendFeedback(Component.literal(
                                                                            "Local visual test started: " + effectId + " / " + seconds + "s / intensity=" + intensity));
                                                                    return 1;
                                                                })))))
                                .then(ClientCommands.literal("stop")
                                        .then(ClientCommands.argument("effectId", StringArgumentType.word())
                                                .executes(context -> {
                                                    String effectId = StringArgumentType.getString(context, "effectId");
                                                    visualManager.stop(effectId);
                                                    context.getSource().sendFeedback(Component.literal("Stopped: " + effectId));
                                                    return 1;
                                                })))
                                .then(ClientCommands.literal("clear")
                                        .executes(context -> {
                                            visualManager.clearAll(ClientBridgeProtocol::sendVisualFinished, "manual");
                                            context.getSource().sendFeedback(Component.literal("Visuals cleared"));
                                            return 1;
                                        })))
        );
    }
}
