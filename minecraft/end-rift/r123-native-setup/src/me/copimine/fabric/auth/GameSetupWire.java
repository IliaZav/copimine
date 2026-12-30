package me.copimine.fabric.auth;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
public final class GameSetupWire implements ModInitializer {
 public record Prompt(boolean open,String salt,String message) implements CustomPacketPayload {
  public static final Type<Prompt> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","game_setup_prompt"));
  public static final StreamCodec<RegistryFriendlyByteBuf,Prompt> CODEC=StreamCodec.of((b,p)->{b.writeBoolean(p.open);b.writeUtf(p.salt,16);b.writeUtf(p.message,256);},b->new Prompt(b.readBoolean(),b.readUtf(16),b.readUtf(256)));
  public Type<? extends CustomPacketPayload> type(){return ID;}
 }
 public record Submit(String passwordHash,int length) implements CustomPacketPayload {
  public static final Type<Submit> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","game_setup_submit"));
  public static final StreamCodec<RegistryFriendlyByteBuf,Submit> CODEC=StreamCodec.of((b,p)->{b.writeUtf(p.passwordHash,86);b.writeVarInt(p.length);},b->new Submit(b.readUtf(86),b.readVarInt()));
  public Type<? extends CustomPacketPayload> type(){return ID;}
 }
 public void onInitialize(){PayloadTypeRegistry.clientboundPlay().register(Prompt.ID,Prompt.CODEC);PayloadTypeRegistry.serverboundPlay().register(Submit.ID,Submit.CODEC);}
}
