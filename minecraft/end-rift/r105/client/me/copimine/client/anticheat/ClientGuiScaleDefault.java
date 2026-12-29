package me.copimine.client.anticheat;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Sets Minecraft's GUI scale to 2 once on first launch when it is still 0 (Auto).
 * Writes config/copimine/client-defaults.properties so any subsequent user change is preserved forever.
 */
public final class ClientGuiScaleDefault {
    private static final String KEY = "guiScaleDefaultApplied";
    private static final AtomicBoolean TICK_DONE = new AtomicBoolean();

    private ClientGuiScaleDefault() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(ClientGuiScaleDefault::onTick);
    }

    private static void onTick(Minecraft mc) {
        if (TICK_DONE.get() || mc == null || mc.options == null) return;
        if (!TICK_DONE.compareAndSet(false, true)) return;
        try {
            Path gameDir = FabricLoader.getInstance().getGameDir();
            applyIfNeeded(
                gameDir,
                () -> mc.options.guiScale().get(),
                v -> mc.options.guiScale().set(v),
                mc.options::save
            );
        } catch (Throwable ignored) {
        }
    }

    public static boolean applyIfNeeded(Path gameDir, IntSupplier getter, IntConsumer setter, Runnable saver) {
        if (gameDir == null) return false;
        Path marker = gameDir.resolve("config").resolve("copimine").resolve("client-defaults.properties");
        Properties props = new Properties();
        if (Files.isRegularFile(marker)) {
            try (Reader r = Files.newBufferedReader(marker, StandardCharsets.UTF_8)) {
                props.load(r);
            } catch (IOException ignored) {
            }
            if ("true".equalsIgnoreCase(props.getProperty(KEY, ""))) {
                return false;
            }
        }
        boolean changed = false;
        if (getter.getAsInt() == 0) {
            setter.accept(2);
            saver.run();
            changed = true;
        }
        props.setProperty(KEY, "true");
        writeAtomic(marker, props);
        return changed;
    }

    private static void writeAtomic(Path path, Properties props) {
        try {
            Path parent = path.getParent();
            if (parent != null) Files.createDirectories(parent);
            Path tmp = path.resolveSibling(path.getFileName().toString() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                props.store(w, "CopiMine client one-time defaults");
            }
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException ex) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
        }
    }
}
