package me.copimine.fabric.platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * First-party replacement for EssentialsXChat formatting. Uses the official
 * Fabric chat decorator so signed chat still works and private data is never
 * exposed to placeholders.
 */
public final class ChatModule implements DedicatedServerModInitializer {
    private static final String DEFAULT_FORMAT =
            "§8[§bCopiMine§8] §f{player} §8» §f{message}";
    private volatile boolean enabled = true;
    private volatile String format = DEFAULT_FORMAT;

    @Override public void onInitializeServer(){
        load();
        ServerMessageDecoratorEvent.EVENT.register((sender, message) -> {
            if(!enabled || sender == null) return message;
            String player = sender.getName().getString();
            String display = sender.getDisplayName().getString();
            var server = sender.level().getServer();
            String online = server == null ? "0" : Integer.toString(server.getPlayerList().getPlayerCount());
            String world = sender.level().dimension().identifier().toString();
            String wave = Integer.toString(RiftService.get().wave());
            String text = format
                    .replace("{player}", player)
                    .replace("{display}", display)
                    .replace("{online}", online)
                    .replace("{world}", world)
                    .replace("{wave}", wave);
            if(text.contains("{message}")){
                int index = text.indexOf("{message}");
                MutableComponent result = Component.literal(text.substring(0, index));
                result.append(message);
                String suffix = text.substring(index + "{message}".length());
                if(!suffix.isEmpty()) result.append(suffix);
                return result;
            }
            return Component.literal(text).append(" ").append(message);
        });
    }

    private void load(){
        Path file = FabricLoader.getInstance().getConfigDir().resolve("copimine").resolve("chat.properties");
        try{
            Files.createDirectories(file.getParent());
            if(Files.exists(file)){
                var properties = new Properties();
                try(var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)){
                    properties.load(reader);
                }
                enabled = Boolean.parseBoolean(properties.getProperty("enabled", "true"));
                String value = properties.getProperty("format", DEFAULT_FORMAT);
                if(value.isBlank()) value = DEFAULT_FORMAT;
                format = value;
            } else {
                Files.writeString(file, "enabled=true\nformat=" + DEFAULT_FORMAT + "\n", StandardCharsets.UTF_8);
            }
        }catch(IOException failure){
            enabled = false;
            failure.printStackTrace();
        }
    }
}
