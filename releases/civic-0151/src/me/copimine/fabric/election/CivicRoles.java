package me.copimine.fabric.election;

import java.util.*;
import me.copimine.fabric.auth.AuthModule;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Visual projection of server-owned roles. No permissions are inferred from tab labels. */
public final class CivicRoles {
    private static ElectionModule module;
    private static final Map<UUID,Integer> ranks=new HashMap<>();
    private static UUID wearer;
    private static long term;
    private static Display.ItemDisplay crown;
    private static String lastFooter="";

    private CivicRoles(){}
    static void start(ElectionModule m){
        removeCrown();
        module=m;
        ranks.clear();
        wearer=null;
        lastFooter="";
    }

    public static boolean ready(ServerPlayer p){
        return module!=null && p.connection!=null;
    }

    static boolean president(ServerPlayer p){
        return p!=null && ready(p) && !p.hasDisconnected() && AuthModule.isAuthenticated(p)
                && module.activePresident(p.getUUID());
    }

    public static int rank(ServerPlayer p){
        return (ElectionMenus.operator(p)?2:0) | (president(p)?1:0);
    }

    public static Component name(ServerPlayer p){
        int role=rank(p);
        var title=Component.empty();
        if((role&2)!=0) title.append(Component.literal("Админ  ").withStyle(ChatFormatting.RED));
        if((role&1)!=0) title.append(Component.literal("Президент  ").withStyle(ChatFormatting.GOLD));
        if(role==0) title.append(Component.literal("Игрок  ").withStyle(ChatFormatting.GRAY));
        return title.append(Component.literal(p.getGameProfile().name()).withStyle(
            (role&1)!=0?ChatFormatting.GOLD:role==2?ChatFormatting.RED:ChatFormatting.WHITE));
    }

    static boolean enabled(ServerPlayer p){return p.getUUID().equals(wearer);}
    static void toggle(ServerPlayer p){
        if(!president(p))return;
        removeCrown();
        wearer=enabled(p)?null:p.getUUID();
        term=((Number)module.publicElection.get("termEnd")).longValue();
    }

    private static void removeCrown(){
        if(crown!=null){crown.discard();crown=null;}
    }

    private static void follow(MinecraftServer server){
        if(wearer==null)return;
        var player=server.getPlayerList().getPlayer(wearer);
        if(!module.activePresident(wearer)||term!=((Number)module.publicElection.get("termEnd")).longValue()){
            wearer=null;
            removeCrown();
            return;
        }
        if(!president(player)||!player.isAlive()||player.isSpectator()||player.isInvisible()){
            removeCrown();
            return;
        }
        var level=player.level();
        if(crown!=null && (crown.isRemoved()||crown.level()!=level))removeCrown();
        boolean create=crown==null;
        if(create){
            crown=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,level){
                @Override public boolean shouldBeSaved(){return false;}
            };
            var stack=new ItemStack(Items.GOLDEN_HELMET);
            stack.set(DataComponents.ITEM_MODEL,Identifier.fromNamespaceAndPath("copimine","civic_crown"));
            if(!crown.getSlot(0).set(stack)){removeCrown();return;}
            crown.setNoGravity(true);
        }
        double y=player.getY()+player.getBbHeight()+.28+.035*Math.sin(server.getTickCount()*.085);
        crown.snapTo(player.getX(),y,player.getZ(),player.getYHeadRot(),0);
        if(create&&!level.addFreshEntity(crown))removeCrown();
    }

    static void tick(MinecraftServer server){
        follow(server);
        if(server.getTickCount()%20!=0)return;
        var list=server.getPlayerList();
        var players=list.getPlayers();
        var changed=new ArrayList<ServerPlayer>();
        var online=new HashSet<UUID>();
        for(var player:players){
            online.add(player.getUUID());
            int role=rank(player);
            if(!Objects.equals(ranks.put(player.getUUID(),role),role))changed.add(player);
        }
        ranks.keySet().retainAll(online);
        if(!changed.isEmpty()) list.broadcastAll(new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(Action.UPDATE_DISPLAY_NAME,Action.UPDATE_LIST_ORDER),changed));
        String footer=players.size()+" в игре   •   "+module.publicElection.get("notice");
        if(!footer.equals(lastFooter)||!changed.isEmpty()||server.getTickCount()%200==0){
            lastFooter=footer;
            list.broadcastAll(new ClientboundTabListPacket(
                Component.literal("✦   CopiMine   ✦").withStyle(ChatFormatting.GOLD),
                Component.literal(footer).withStyle(ChatFormatting.GRAY)));
        }
    }
}
