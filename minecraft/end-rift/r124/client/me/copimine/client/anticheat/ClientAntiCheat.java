package me.copimine.client.anticheat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import me.copimine.fabric.anticheat.AntiCheatWire;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * R124 Client-side live anti-cheat controller:
 *  - Applies first-launch default GUI scale = 2 (via ClientGuiScaleDefault).
 *  - Responds to server AntiCheatWire.Challenge (both join & periodic 3-min/on-demand live re-attestation)
 *    with HMAC-signed deep scan attestation (off-thread for mid-session rechecks so FPS never hitches!).
 *  - Re-scans if selected resource packs change (every 5s), mods/resourcepacks/shaderpacks directory
 *    mtime changes, or lightweight 30s in-JVM runtime probe detects post-join injection.
 */
public final class ClientAntiCheat {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static final ExecutorService SCAN_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "copimine-ac-scan");
        t.setDaemon(true);
        return t;
    });
    private static volatile long lastNonce;
    private static volatile String activeProof;
    private static volatile Set<String> lastSelectedPacks = Set.of();
    private static volatile long lastDirStamp;
    private static int tickCounter;

    private ClientAntiCheat() {}

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        ClientGuiScaleDefault.register();

        ClientPlayNetworking.registerGlobalReceiver(AntiCheatWire.Challenge.ID, (payload, ctx) -> {
            long nonce = payload.nonce();
            // R124: Server can initiate periodic & on-demand mid-session live re-attestation challenges!
            // Keep initial join proof bound for the session while signing every fresh challenge nonce.
            boolean liveRecheck = (lastNonce != 0L && activeProof != null);
            lastNonce = nonce;
            if (!liveRecheck || activeProof == null) {
                activeProof = requestProof(ctx.client());
            }
            Minecraft mc = ctx.client();
            Set<String> packs = selectedPacks(mc);
            lastSelectedPacks = packs;
            UUID playerId = ctx.player() == null ? new UUID(0L, 0L) : ctx.player().getUUID();
            if (liveRecheck) {
                // Offload deep JAR/hash/directory scan so combat & boss fights never stutter
                SCAN_EXEC.execute(() -> {
                    try {
                        lastDirStamp = dirStamp(gameDir());
                        AntiCheatWire.Attest packet = buildAttest(nonce, playerId, packs, true);
                        mc.execute(() -> {
                            if (mc.getConnection() != null && lastNonce == nonce) {
                                ClientPlayNetworking.send(packet);
                            }
                        });
                    } catch (Throwable ignored) {
                    }
                });
            } else {
                lastDirStamp = dirStamp(gameDir());
                AntiCheatWire.Attest packet = buildAttest(nonce, playerId, packs, false);
                ctx.responseSender().sendPacket(packet);
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            lastNonce = 0L;
            activeProof = null;
            lastSelectedPacks = Set.of();
            lastDirStamp = 0L;
            tickCounter = 0;
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            long nonce = lastNonce;
            if (nonce == 0L || mc == null || mc.getConnection() == null || mc.player == null) return;
            tickCounter++;
            // R124: Every 5s check selected resource packs (fast X-Ray hot-swap catch)
            if (tickCounter % 100 == 0) {
                Set<String> current = selectedPacks(mc);
                if (!current.equals(lastSelectedPacks)) {
                    lastSelectedPacks = current;
                    sendRecheckAsync(mc, nonce, mc.player.getUUID(), current);
                    return;
                }
            }
            // R124: Every 30s run fast (<1ms) runtime anomaly & directory mtime check (catches post-join injection)
            if (tickCounter % 600 == 0) {
                UUID pid = mc.player.getUUID();
                Set<String> current = selectedPacks(mc);
                SCAN_EXEC.execute(() -> {
                    try {
                        long stamp = dirStamp(gameDir());
                        boolean dirChanged = stamp != 0L && stamp != lastDirStamp;
                        if (dirChanged || ClientModScanner.hasLiveRuntimeAnomaly()) {
                            lastDirStamp = stamp;
                            AntiCheatWire.Attest packet = buildAttest(nonce, pid, current, true);
                            mc.execute(() -> {
                                if (mc.getConnection() != null && lastNonce == nonce) {
                                    ClientPlayNetworking.send(packet);
                                }
                            });
                        }
                    } catch (Throwable ignored) {
                    }
                });
            }
        });
    }

    /** New proof only from the current official launcher process, never site tokens in the game. */
    private static String requestProof(Minecraft mc) {
        try {
            String expected=System.getenv("COPIMINE_PLAY_SERVER");
            String cap=System.getenv("COPIMINE_PLAY_BROKER_CAP");
            String portRaw=System.getenv("COPIMINE_PLAY_BROKER_PORT");
            if(expected==null||cap==null||portRaw==null||!cap.matches("[0-9a-f]{64}")||mc==null||mc.getCurrentServer()==null)return null;
            if(!canonicalAddr(expected).equals(canonicalAddr(mc.getCurrentServer().ip)))return null;
            int port=Integer.parseInt(portRaw);if(port<1||port>65535)return null;
            try(java.net.Socket socket=new java.net.Socket()) {
                socket.connect(new java.net.InetSocketAddress("127.0.0.1",port),800);
                socket.setSoTimeout(11000);
                socket.getOutputStream().write(("CMPLAY1 "+cap+"\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));socket.getOutputStream().flush();
                StringBuilder line=new StringBuilder();
                for(int i=0;i<120;i++){int b=socket.getInputStream().read();if(b==-1||b=='\n')break;if(b<32||b>126)return null;line.append((char)b);}
                String raw=line.toString();if(!raw.matches("OK [0-9]{10}\\.[0-9a-f]{32}\\.[0-9a-f]{64}"))return null;
                return raw.substring(3);
            }
        }catch(Exception e){return null;}
    }
    private static String canonicalAddr(String address) {
        String s=address.trim().toLowerCase(java.util.Locale.ROOT);
        return s.endsWith(":25565")?s.substring(0,s.length()-6):s;
    }

    private static void sendRecheckAsync(Minecraft mc, long nonce, UUID playerId, Set<String> packs) {
        SCAN_EXEC.execute(() -> {
            try {
                AntiCheatWire.Attest packet = buildAttest(nonce, playerId, packs, true);
                mc.execute(() -> {
                    if (mc.getConnection() != null && lastNonce == nonce) {
                        ClientPlayNetworking.send(packet);
                    }
                });
            } catch (Throwable ignored) {
            }
        });
    }

    private static Path gameDir() {
        try {
            return FabricLoader.getInstance().getGameDir();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long dirStamp(Path dir) {
        if (dir == null) return 0L;
        long h = 1L;
        for (String sub : new String[]{"mods", "resourcepacks", "shaderpacks"}) {
            try {
                Path p = dir.resolve(sub);
                if (Files.isDirectory(p)) {
                    h = h * 31L + Files.getLastModifiedTime(p).toMillis();
                }
            } catch (Throwable ignored) {
            }
        }
        return h;
    }

    private static Set<String> selectedPacks(Minecraft mc) {
        if (mc == null) return Set.of();
        try {
            Collection<String> ids = mc.getResourcePackRepository().getSelectedIds();
            return ids == null ? Set.of() : new LinkedHashSet<>(ids);
        } catch (Throwable ignored) {
            return Set.of();
        }
    }

    private static AntiCheatWire.Attest buildAttest(long nonce, UUID playerId, Set<String> packs, boolean recheck) {
        ClientModScanner.ScanReport report = ClientModScanner.scan(gameDir(), packs);
        int flags = report.flags() | (recheck ? AntiCheatWire.FLAG_RECHECK : 0);
        String ticket = activeProof;
        String hmac = "";
        if (ticket != null && ticket.matches("[0-9]{10}\\.[0-9a-f]{32}\\.[0-9a-f]{64}")) {
            hmac = ticket.substring(0, 44) + AntiCheatWire.sign(
                java.util.HexFormat.of().parseHex(ticket.substring(44)),
                nonce, playerId, flags, report.launcherVersion(), report.coreShaPrefix(),
                report.findings(), report.modSummary());
        }
        return new AntiCheatWire.Attest(
            nonce, flags, report.launcherVersion(), report.coreShaPrefix(), hmac,
            report.findings(), List.copyOf(report.modSummary()));
    }
}
