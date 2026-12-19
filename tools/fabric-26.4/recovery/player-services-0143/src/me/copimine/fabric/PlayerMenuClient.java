package me.copimine.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.server.permissions.Permissions;

/** Grants are consumed by exactly the next matching screen on the same connection. */
public final class PlayerMenuClient implements ClientModInitializer {
    private static PlayerMenu.Grant pending;
    private static long received;
    public static PlayerMenu.Grant take(PlayerMenu.Page page){
        var grant=pending;pending=null;
        return grant!=null&&page==grant.page()&&System.nanoTime()-received<2_000_000_000L?grant:null;
    }
    public static boolean send(PlayerMenu.Grant grant,PlayerMenu.Action action,PlayerMenu.Args args){
        if(grant==null||!PlayerMenu.permitted(grant.page().service,grant.page(),action)||
            !ClientPlayNetworking.canSend(PlayerMenu.Request.ID))return false;
        try{ClientPlayNetworking.send(new PlayerMenu.Request(grant.nonce(),action,args));}
        catch(IllegalArgumentException ex){return false;}
        return true;
    }
    public static boolean staff(){
        var player=Minecraft.getInstance().player;
        return player!=null&&player.permissions().hasPermission(Permissions.COMMANDS_ADMIN);
    }
    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(PlayerMenu.Grant.ID,(grant,ctx)->{
            pending=grant;received=System.nanoTime();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,game)->pending=null);
        ClientPlayConnectionEvents.JOIN.register((handler,sender,game)->pending=null);
    }
}
