package me.copimine.fabric.auth;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import static net.minecraft.commands.Commands.*;

/**
 * Fail-closed login gate for the copied AuthMe database.
 * R86: preserves 100% of BCrypt/SHA checks while adding a masked client login modal,
 * centered title/subtitle + actionbar countdown, and explicit denied-command feedback.
 */
public final class AuthModule implements DedicatedServerModInitializer {
    private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("copimine");
    private static final Path CONFIG = DIR.resolve("auth.properties");
    private static final Set<net.minecraft.server.network.ServerGamePacketListenerImpl> authenticated = ConcurrentHashMap.newKeySet();
    private static volatile boolean required;
    private final ExecutorService worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), r -> {
        var t = new Thread(r, "CopiMine-Auth");
        t.setDaemon(true);
        return t;
    });
    private String url = "", user = "", password = "", table = "authme";
    private final Map<net.minecraft.server.network.ServerGamePacketListenerImpl, Integer> deadlines = new HashMap<>();
    private final Map<UUID, Integer> nextAttempt = new HashMap<>();
    private volatile boolean ready;
    private boolean registration;
    private final Set<UUID> inFlight = new HashSet<>();

    private static volatile AuthModule INSTANCE;

    public static boolean required() { return required; }

    static void reprompt(net.minecraft.server.MinecraftServer server, net.minecraft.network.Connection link) {
        AuthModule m = INSTANCE;
        if (m == null || !required || !m.ready || link == null) return;
        server.execute(() -> {
            if (!(link.getPacketListener() instanceof net.minecraft.server.network.ServerGamePacketListenerImpl handler)) return;
            var p = handler.player;
            if (p == null || p.hasDisconnected() || isAuthenticated(p)) return;
            int deadline = m.deadlines.getOrDefault(handler, server.getTickCount() + 1200);
            int secsLeft = Math.max(1, (deadline - server.getTickCount() + 19) / 20);
            m.sendPromptPayload(p, true, "", secsLeft);
        });
    }

    public static boolean isAuthenticated(ServerPlayer p) {
        return !required || (p.connection != null && authenticated.contains(p.connection));
    }

    public static boolean allowsCommand(CommandSourceStack source, String command) {
        if (!required) return true;
        var entity = source.getEntity();
        if (!(entity instanceof ServerPlayer p)) return true;
        if (isAuthenticated(p)) return true;
        String line = command.startsWith("/") ? command.substring(1) : command;
        boolean allowed = line.startsWith("login ") || line.equals("login")
            || line.startsWith("register ") || line.equals("register")
            || line.equals("authstatus");
        if (!allowed) {
            p.sendSystemMessage(Component.literal("§cСначала войдите: §f/login <пароль> §7— после входа станут доступны команды и креатив."));
        }
        return allowed;
    }

    private void showTitlePrompt(ServerPlayer p, boolean firstJoin) {
        if (p.connection == null) return;
        p.connection.send(new ClientboundSetTitlesAnimationPacket(firstJoin ? 8 : 0, 110, 15));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("§aВход в аккаунт")));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(
            ready ? (registration ? "§fВведите /login <пароль> или /register" : "§fВведите /login <пароль>")
                : "§cСервис входа временно недоступен"
        )));
    }

    private void sendPromptPayload(ServerPlayer p, boolean open, String message, int secondsLeft) {
        if (p.connection == null) return;
        if (ServerPlayNetworking.canSend(p, AuthWire.Prompt.ID)) {
            ServerPlayNetworking.send(p, new AuthWire.Prompt(open, registration, message == null ? "" : message, secondsLeft));
        }
    }

    @Override
    public void onInitializeServer() {
        INSTANCE = this;
        load();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (server instanceof net.minecraft.server.dedicated.DedicatedServer dedicated
                && !dedicated.getProperties().onlineMode && (!required || !ready))
                throw new IllegalStateException("Offline mode requires verified CopiMine auth storage");
        });
        ServerPlayNetworking.registerGlobalReceiver(AuthWire.LoginSubmit.ID, (payload, ctx) -> {
            ServerPlayer p = ctx.player();
            if (p != null && payload.password() != null && !payload.password().isEmpty()) {
                login(p, payload.password());
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, packets, server) -> {
            if (!required) return;
            var p = handler.player;
            authenticated.remove(handler);
            deadlines.put(handler, server.getTickCount() + 1800);
            p.sendSystemMessage(Component.literal(ready
                ? (registration ? "§eВведите §f/login <пароль> §eили §f/register <пароль> <пароль>§e." : "§eВведите §f/login <пароль>§e, чтобы играть.")
                : "§cСервис входа временно недоступен. Сообщите администратору."));
            showTitlePrompt(p, true);
            p.sendSystemMessage(Component.literal("§eВойдите: §f/login <пароль> §7(осталось 90 с)"), true);
            if (ready) {
                sendPromptPayload(p, true, "", 90);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            authenticated.remove(handler);
            deadlines.remove(handler);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            PackDelivery.tick(server);
            if (!required || server.getTickCount() % 20 != 0) return;
            int nowTick = server.getTickCount();
            nextAttempt.values().removeIf(until -> until <= nowTick);
            for (var p : List.copyOf(server.getPlayerList().getPlayers())) {
                if (isAuthenticated(p)) continue;
                int deadline = deadlines.getOrDefault(p.connection, Integer.MAX_VALUE);
                if (nowTick >= deadline) {
                    p.connection.disconnect(Component.literal("Время для входа истекло."));
                    continue;
                }
                int secsLeft = Math.max(0, (deadline - nowTick + 19) / 20);
                p.sendSystemMessage(Component.literal("§eВойдите: §f/login <пароль> §7(осталось " + secsLeft + " с)"), true);
                // The joining resource reload can replace the initial login screen.
                if(ready&&(secsLeft>=85||secsLeft%4==0))sendPromptPayload(p,true,"",secsLeft);
                if (nowTick % 240 == 0) {
                    showTitlePrompt(p, false);
                }
            }
        });
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, player, type) -> !required || isAuthenticated(player));
        AttackBlockCallback.EVENT.register((p, w, h, pos, d) -> gate(p));
        UseBlockCallback.EVENT.register((p, w, h, hit) -> gate(p));
        AttackEntityCallback.EVENT.register((p, w, h, e, hit) -> gate(p));
        PlayerBlockBreakEvents.BEFORE.register((w, p, pos, state, block) -> !(p instanceof ServerPlayer sp) || isAuthenticated(sp));
        ServerPlayerEvents.ALLOW_DEATH.register((p, s, d) -> !required || isAuthenticated(p));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            dispatcher.register(literal("login").then(argument("password",
                net.minecraft.commands.arguments.StringArgument.greedyString())
                .executes(c -> login(c.getSource().getPlayerOrException(),
                    net.minecraft.commands.arguments.StringArgument.getString(c, "password")))));
            dispatcher.register(literal("register")
                .then(argument("password", net.minecraft.commands.arguments.StringArgument.word())
                    .then(argument("confirm", net.minecraft.commands.arguments.StringArgument.word())
                        .executes(c -> register(c.getSource().getPlayerOrException(),
                            net.minecraft.commands.arguments.StringArgument.getString(c, "password"),
                            net.minecraft.commands.arguments.StringArgument.getString(c, "confirm"))))));
            dispatcher.register(literal("authstatus").executes(c -> {
                var p = c.getSource().getPlayerOrException();
                c.getSource().sendSuccess(() -> Component.literal(!required ? "Auth отключён"
                    : (ready ? (isAuthenticated(p) ? "Авторизован" : "Не авторизован")
                    : "Auth недоступен")), false);
                return 1;
            }));
        });
    }

    private InteractionResult gate(net.minecraft.world.entity.player.Player p) {
        if (required && p instanceof ServerPlayer sp && !isAuthenticated(sp)) {
            sp.sendSystemMessage(Component.literal("§eСначала войдите: §f/login <пароль>"), true);
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    private void onAuthSuccess(ServerPlayer p, String chatText) {
        authenticated.add(p.connection);
        p.level().getServer().getCommands().sendCommands(p);
        me.copimine.fabric.event.RiftService.get().deliverPending(p);
        deadlines.remove(p.connection);
        if (p.connection != null) {
            p.connection.send(new ClientboundClearTitlesPacket(true));
        }
        sendPromptPayload(p, false, "", 0);
        p.sendSystemMessage(Component.literal("§a✓ " + chatText), true);
        p.sendSystemMessage(Component.literal("§a" + chatText));
    }

    private int login(ServerPlayer p, String plain) {
        if (!required) { p.sendSystemMessage(Component.literal("Авторизация не требуется")); return 0; }
        if (!ready) { p.sendSystemMessage(Component.literal("Сервис входа временно недоступен")); return 0; }
        if (isAuthenticated(p)) return 0;
        var server = p.level().getServer();
        var id = p.getUUID();
        String name = p.getGameProfile().name();
        if (isAuthenticated(p) || nextAttempt.containsKey(id) || !inFlight.add(id)) return 0;
        nextAttempt.put(id, server.getTickCount() + 40);
        try {
            worker.execute(() -> {
                try {
                    boolean ok = false;
                    try (var c = open(); var st = c.prepareStatement("SELECT "
                        + "password FROM " + quoted(table) + " WHERE lower(realname)=lower(?) OR lower(username)=lower(?) LIMIT 1")) {
                        st.setString(1, name);
                        st.setString(2, name);
                        try (var rs = st.executeQuery()) { ok = rs.next() && verify(rs.getString(1), plain); }
                    } catch (Exception e) { ok = false; }
                    boolean result = ok;
                    server.execute(() -> {
                        if (server.getPlayerList().getPlayer(id) != p || p.hasDisconnected()) return;
                        if (result) {
                            onAuthSuccess(p, "Вход выполнен.");
                            p.addEffect(new MobEffectInstance(MobEffects.SPEED, 100, 0, false, true));
                            p.level().playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                                net.minecraft.sounds.SoundSource.PLAYERS, 1, 1.4f);
                        } else {
                            int deadline = deadlines.getOrDefault(p.connection, server.getTickCount() + 600);
                            int secsLeft = Math.max(0, (deadline - server.getTickCount() + 19) / 20);
                            p.sendSystemMessage(Component.literal("§cНеверный логин или пароль."));
                            sendPromptPayload(p, true, "Неверный пароль. Попробуйте ещё раз.", secsLeft);
                        }
                    });
                } finally { server.execute(() -> inFlight.remove(id)); }
            });
        } catch (RejectedExecutionException full) {
            inFlight.remove(id);
            p.sendSystemMessage(Component.literal("Сервис входа занят"));
            return 0;
        }
        return 1;
    }

    private int register(ServerPlayer p, String plain, String confirm) {
        if (!required) { p.sendSystemMessage(Component.literal("Авторизация не требуется")); return 0; }
        if (!ready) { p.sendSystemMessage(Component.literal("Сервис входа временно недоступен")); return 0; }
        if (!registration) { p.sendSystemMessage(Component.literal("Регистрация закрыта.")); return 0; }
        if (!plain.equals(confirm) || plain.length() < 12 || plain.length() > 30) {
            p.sendSystemMessage(Component.literal("Пароль 12..30 символов; подтверждение не совпадает."));
            return 0;
        }
        var server = p.level().getServer();
        var id = p.getUUID();
        String name = p.getGameProfile().name();
        if (isAuthenticated(p) || nextAttempt.containsKey(id) || !inFlight.add(id)) return 0;
        nextAttempt.put(id, server.getTickCount() + 40);
        try {
            worker.execute(() -> {
                try {
                    boolean ok = false;
                    try (var c = open()) {
                        try (var check = c.prepareStatement("SELECT 1 FROM " + quoted(table)
                            + " WHERE lower(realname)=lower(?) OR lower(username)=lower(?) LIMIT 1")) {
                            check.setString(1, name);
                            check.setString(2, name);
                            try (var rs = check.executeQuery()) {
                                if (rs.next()) {
                                    server.execute(() -> p.sendSystemMessage(Component.literal("Аккаунт уже существует.")));
                                    return;
                                }
                            }
                        }
                        var hash = bcrypt(plain);
                        try (var st = c.prepareStatement("INSERT INTO " + quoted(table)
                            + "(username,realname,password,isLogged,hasSession) VALUES(?,?,?,0,0)")) {
                            st.setString(1, name.toLowerCase(Locale.ROOT));
                            st.setString(2, name);
                            st.setString(3, hash);
                            st.executeUpdate();
                            ok = true;
                        }
                    } catch (Exception e) { ok = false; }
                    boolean result = ok;
                    server.execute(() -> {
                        if (server.getPlayerList().getPlayer(id) != p || p.hasDisconnected()) return;
                        if (result) {
                            onAuthSuccess(p, "Регистрация завершена.");
                        } else {
                            p.sendSystemMessage(Component.literal("Регистрация не подтверждена. Обратитесь к администратору."));
                        }
                    });
                } finally { server.execute(() -> inFlight.remove(id)); }
            });
        } catch (RejectedExecutionException full) {
            inFlight.remove(id);
            p.sendSystemMessage(Component.literal("Сервис входа занят"));
            return 0;
        }
        return 1;
    }

    private static boolean verify(String stored, String plain) throws Exception {
        if (stored == null || stored.isEmpty()) return false;
        if (stored.startsWith("$2")) return bcryptCheck(stored.startsWith("$2b$") || stored.startsWith("$2y$") ? "$2a$" + stored.substring(4) : stored, plain);
        if (stored.startsWith("$SHA$")) return AuthMeSha.verify(stored, plain);
        if (stored.matches("[0-9a-fA-F]{64}")) {
            var bytes = MessageDigest.getInstance("SHA-256").digest(plain.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(bytes, hexToBytes(stored));
        }
        return false;
    }

    private static byte[] hexToBytes(String value) {
        var out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    private static String bcrypt(String plain) throws Exception {
        var cl = load("jbcrypt-0.4.jar");
        var type = Class.forName("org.mindrot.jbcrypt.BCrypt", true, cl);
        return (String) type.getMethod("hashpw", String.class, String.class)
            .invoke(null, plain, type.getMethod("gensalt", int.class).invoke(null, 12));
    }

    private static boolean bcryptCheck(String stored, String plain) throws Exception {
        var cl = load("jbcrypt-0.4.jar");
        var type = Class.forName("org.mindrot.jbcrypt.BCrypt", true, cl);
        return (Boolean) type.getMethod("checkpw", String.class, String.class).invoke(null, plain, stored);
    }

    private static URLClassLoader load(String name) throws Exception {
        Path lib = DIR.resolve("libs/" + name);
        if (Files.notExists(lib)) {
            try (var in = AuthModule.class.getResourceAsStream("/META-INF/copimine-libs/" + name)) {
                if (in == null) throw new IOException(name);
                Files.createDirectories(lib.getParent());
                Files.copy(in, lib, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        return new URLClassLoader(new URL[]{lib.toUri().toURL()}, AuthModule.class.getClassLoader());
    }

    private Connection open() throws SQLException {
        if (!ready) throw new SQLException("auth disabled");
        try { Class.forName("org.sqlite.JDBC"); } catch (ClassNotFoundException ignored) {}
        return DriverManager.getConnection(url, user, password);
    }

    private static String quoted(String table) {
        if (!table.matches("[A-Za-z0-9_]{1,32}")) throw new IllegalArgumentException("invalid table");
        return table;
    }

    private void load() {
        try {
            if (Files.notExists(CONFIG)) {
                Files.createDirectories(DIR);
                var p = new Properties();
                p.setProperty("enabled", "false");
                p.setProperty("jdbcUrl", "jdbc:sqlite:plugins/AuthMe/authme.db");
                p.setProperty("user", "");
                p.setProperty("password", "");
                p.setProperty("table", "authme");
                try (var out = Files.newOutputStream(CONFIG)) { p.store(out, "CopiMine Auth - disabled until copied DB verification"); }
            }
            var p = new Properties();
            try (var in = Files.newInputStream(CONFIG)) { p.load(in); }
            ready = Boolean.parseBoolean(p.getProperty("enabled", "false"));
            required = ready;
            registration = Boolean.parseBoolean(p.getProperty("allowRegistration", "false"));
            url = p.getProperty("jdbcUrl", "");
            user = p.getProperty("user", "");
            password = p.getProperty("password", "");
            table = p.getProperty("table", "authme");
            if (ready) {
                ensureDrivers();
                try (var c = open(); var st = c.createStatement();
                     var rows = st.executeQuery("SELECT count(*),count(distinct lower(username)),count(password) FROM " + quoted(table))) {
                    if (!rows.next() || rows.getInt(1) != rows.getInt(2) || rows.getInt(1) != rows.getInt(3))
                        throw new IOException("Invalid auth records");
                    System.out.println("COPIMINE_AUTH_READY rows=" + rows.getInt(1));
                }
            }
        } catch (Exception e) {
            required = true;
            ready = false;
            throw new IllegalStateException("Auth storage unavailable", e);
        }
    }

    private static void ensureDrivers() throws IOException {
        try { Class.forName("org.sqlite.JDBC"); } catch (ClassNotFoundException e) {
            register("sqlite-jdbc-3.46.1.0.jar", "org.sqlite.JDBC");
        }
        try { Class.forName("org.postgresql.Driver"); } catch (ClassNotFoundException e) {
            register("postgresql.jar", "org.postgresql.Driver");
        }
    }

    private static void register(String jar, String className) throws IOException {
        try {
            var cl = load(jar);
            var driver = (Driver) Class.forName(className, true, cl).getDeclaredConstructor().newInstance();
            DriverManager.registerDriver(new DriverShim(driver));
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("Cannot load " + className, e); }
    }

    private static final class DriverShim implements Driver {
        private final Driver delegate;
        DriverShim(Driver delegate) { this.delegate = delegate; }
        public Connection connect(String url, Properties info) throws SQLException { return delegate.connect(url, info); }
        public boolean acceptsURL(String url) throws SQLException { return delegate.acceptsURL(url); }
        public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) throws SQLException { return delegate.getPropertyInfo(url, info); }
        public int getMajorVersion() { return delegate.getMajorVersion(); }
        public int getMinorVersion() { return delegate.getMinorVersion(); }
        public boolean jdbcCompliant() { return delegate.jdbcCompliant(); }
        public Logger getParentLogger() throws SQLFeatureNotSupportedException { return delegate.getParentLogger(); }
    }
}
