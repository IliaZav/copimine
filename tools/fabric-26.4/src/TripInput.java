package me.copimine.fabric;
import net.minecraft.client.Minecraft;

public final class TripInput {
    private static long end;
    private static Object owner;
    public static void reset(){end=0;owner=null;}
    public static void start(String type){
        reset();
        if(!type.equals("INVERT") && !type.equals("CHAOS") && !type.equals("MIRROR"))return;
        owner=Minecraft.getInstance().player;
        end=System.nanoTime()+(type.equals("MIRROR")?3_000_000_000L:6_000_000_000L);
    }
    public static boolean active(){
        var game=Minecraft.getInstance();
        if(owner==null)return false;
        if(owner!=game.player || !game.player.isAlive() || System.nanoTime()>=end){reset();return false;}
        return game.gui.screen()==null && !game.player.isPassenger() && !game.player.isSpectator();
    }
}
