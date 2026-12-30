package me.copimine.client.auth;
import me.copimine.fabric.auth.GameSetupWire;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

public final class NativeGameSetupClient implements ClientModInitializer {
 private static net.minecraft.client.multiplayer.ClientPacketListener owner;
 private static GameSetupWire.Prompt pending;
 public void onInitializeClient(){
  ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->mc.execute(()->clear(mc)));
  ClientPlayNetworking.registerGlobalReceiver(GameSetupWire.Prompt.ID,(payload,ctx)->ctx.client().execute(()->{Minecraft mc=ctx.client();if(!payload.open()){clear(mc);return;}if(!payload.salt().matches("[0-9a-f]{16}"))return;owner=mc.getConnection();pending=payload;if(mc.gui.screen() instanceof SetupScreen s){s.message=payload.message();s.busy=false;s.submit.active=true;}else present(mc);}));
  ClientTickEvents.END_CLIENT_TICK.register(NativeGameSetupClient::present);
 }
 private static void clear(Minecraft mc){pending=null;owner=null;if(mc.gui.screen() instanceof SetupScreen)mc.gui.setScreen(null);}
 private static void present(Minecraft mc){if(pending!=null&&owner!=null&&owner==mc.getConnection()&&mc.player!=null&&mc.level!=null&&mc.gui.overlay()==null&&mc.gui.screen()==null&&ClientPlayNetworking.canSend(GameSetupWire.Submit.ID))mc.gui.setScreen(new SetupScreen());}
 private static String hash(String pw,String salt)throws Exception{MessageDigest sha=MessageDigest.getInstance("SHA-256");String first=HexFormat.of().formatHex(sha.digest(pw.getBytes(StandardCharsets.UTF_8)));return "$SHA$"+salt+"$"+HexFormat.of().formatHex(sha.digest((first+salt).getBytes(StandardCharsets.UTF_8)));}
 private static final class SetupScreen extends Screen {
  EditBox password,repeat;Button submit;boolean busy;String message="";
  SetupScreen(){super(Component.literal("Игровой пароль CopiMine"));}
  @Override public boolean isPauseScreen(){return false;}
  @Override protected void setInitialFocus(){if(password!=null){setFocused(password);password.setFocused(true);}}
  @Override protected void init(){int w=Math.min(260,width-24),x=(width-w)/2,y=(height-210)/2;password=field(x,y+62,w,"Новый игровой пароль");repeat=field(x,y+101,w,"Повторите пароль");submit=Button.builder(Component.literal("Сохранить пароль"),b->send()).bounds((width-150)/2,y+166,150,22).build();addRenderableWidget(submit);setInitialFocus();}
  EditBox field(int x,int y,int w,String hint){EditBox i=new EditBox(font,x,y,w,20,Component.literal(hint));i.setMaxLength(64);i.setHint(Component.literal(hint));i.addFormatter((s,n)->FormattedCharSequence.forward("\u2022".repeat(s.length()),Style.EMPTY));addRenderableWidget(i);return i;}
  void send(){if(busy||pending==null||owner!=Minecraft.getInstance().getConnection()||!ClientPlayNetworking.canSend(GameSetupWire.Submit.ID))return;String a=password.getValue(),b=repeat.getValue();if(a.length()<10||a.length()>64){message="От 10 до 64 символов.";return;}if(!a.equals(b)){message="Пароли не совпадают.";return;}try{String encoded=hash(a,pending.salt());busy=true;submit.active=false;message="Сохраняем игровой пароль...";password.setValue("");repeat.setValue("");ClientPlayNetworking.send(new GameSetupWire.Submit(encoded,a.length()));}catch(Exception ignored){message="Не удалось отправить пароль.";busy=false;submit.active=true;}}
  @Override public boolean keyPressed(KeyEvent event){if(event.key()==257||event.key()==335){send();return true;}return super.keyPressed(event);}
  @Override public void onClose(){// Closing leaves gameplay unchanged; prompt can be reopened on the next tick until setup completes.
   password.setValue("");repeat.setValue("");super.onClose();
  }
  @Override public void extractRenderState(GuiGraphicsExtractor g){int w=Math.min(292,width-14),x=(width-w)/2,y=(height-210)/2;g.fill(x,y,x+w,y+210,0xe9121518);g.fill(x,y,x+w,y+2,0xff38aa5d);g.centeredText(font,"Задайте игровой пароль",width/2,y+12,0xfff0f0f0);g.centeredText(font,"Теперь можно завершить привязку автоматически.",width/2,y+31,0xffaaaaaa);g.text(font,Component.literal("Новый пароль"),x+16,y+50,0xffdddddd,false);g.text(font,Component.literal("Повторите пароль"),x+16,y+89,0xffdddddd,false);g.centeredText(font,"От 10 до 64 символов",width/2,y+128,0xffaaaaaa);if(!message.isEmpty())g.centeredText(font,message,width/2,y+146,0xfff0b857);super.extractRenderState(g);}
 }
}

