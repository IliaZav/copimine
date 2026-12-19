package me.copimine.fabric;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public record Panel(String page,List<String> lines) implements CustomPacketPayload {
    public static final Type<Panel> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","panel_v1"));
    public Panel {lines=List.copyOf(lines);if(lines.size()>24)throw new IllegalArgumentException();}
    Panel(RegistryFriendlyByteBuf b){this(b.readUtf(32),decode(b));}
    static List<String> decode(RegistryFriendlyByteBuf b){
        int n=b.readVarInt();if(n<0||n>24)throw new IllegalArgumentException();
        var out=new ArrayList<String>();while(n-->0)out.add(b.readUtf(1024));return out;
    }
    void write(RegistryFriendlyByteBuf b){b.writeUtf(page,32);b.writeVarInt(lines.size());lines.forEach(s->b.writeUtf(s,1024));}
    public Type<Panel> type(){return ID;}
    /** Additive capability; older 0.12.3 clients retain their original screens and text. */
    public record Menu(Panel panel) implements CustomPacketPayload {
        public static final Type<Menu> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","service_menu_v1"));
        Menu(RegistryFriendlyByteBuf b){this(new Panel(b));}
        void write(RegistryFriendlyByteBuf b){panel.write(b);}
        public Type<Menu> type(){return ID;}
    }
    public static boolean menu(ServerPlayer p,String page,String... lines){
        if(!ServerPlayNetworking.canSend(p,Menu.ID))return false;
        var panel=new Panel(page,List.of(lines));
        PlayerMenu.beforePanel(p,page,panel.lines());
        ServerPlayNetworking.send(p,new Menu(panel));
        return true;
    }
    public static void show(ServerPlayer p,String page,String... lines){
        switch(page){
            case "bank","bankTop","cash","confirm","issue","receipt","pickupReceipt" -> {
                if(menu(p,page,lines))return;
            }
        }
        if(ServerPlayNetworking.canSend(p,ID)){
            var panel=new Panel(page,List.of(lines));
            PlayerMenu.beforePanel(p,page,panel.lines());
            ServerPlayNetworking.send(p,panel);
        }
    }
}
