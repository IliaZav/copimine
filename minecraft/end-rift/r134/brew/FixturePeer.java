package me.copimine.fabric.anticheat;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import java.nio.file.*;
// Dedicated lab only. Use the same signed loopback contract as AntiCheatTrial106.
public final class FixturePeer {
    public static void join(ServerPlayer p, EmbeddedChannel ch) throws Exception {
        var s=p.level().getServer();
        if (!"127.0.0.1".equals(s.getLocalIp()) || !Files.exists(Path.of("loopback-fixture.marker"))
            || !Boolean.getBoolean("copimine.ac.testMode") || !"fixture.bin".equals(System.getProperty("copimine.play.path"))) throw new AssertionError();
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,List.of(AntiCheatWire.Challenge.ID.id()))));
        ServerAntiCheat.onJoin(s,p);
        AntiCheatWire.Challenge challenge=null;
        for(Object pkt:ch.outboundMessages()) if(pkt instanceof ClientboundCustomPayloadPacket cp && cp.payload() instanceof AntiCheatWire.Challenge c)challenge=c;
        if(challenge==null)throw new AssertionError("no loopback challenge");
        var ticket=java.time.Instant.now().getEpochSecond()+"."+UUID.randomUUID().toString().replace("-","");
        var prefix=LaunchAccess.core.substring(0,16);
        var key=HexFormat.of().parseHex(LaunchAccess.derive(Files.readAllBytes(Path.of("fixture.bin")),p.getGameProfile().name(),LaunchAccess.core,ticket));
        var mods=List.of("copimine_rift@0.15.2");
        int flags=AntiCheatWire.FLAG_FROM_LAUNCHER;
        var signature=AntiCheatWire.sign(key,challenge.nonce(),p.getUUID(),flags,LaunchAccess.VERSION,prefix,List.of(),mods);
        ServerAntiCheat.handleAttest(s,p,new AntiCheatWire.Attest(challenge.nonce(),flags,LaunchAccess.VERSION,prefix,ticket+"."+signature,List.of(),mods));
        if(!ServerAntiCheat.admitted(true,p))throw new AssertionError("lab attestation");
    }
}
