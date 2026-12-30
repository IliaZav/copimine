package me.copimine.fabric.artifacts;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
/** End only the temporary flight lease on its exact server tick, using native landing/cleanup. */
public final class SealClock{
 private SealClock(){}
 // Pre-review these two items had different ability groups/periods. They share
 // temporary flight implementation, NOT entitlement or cooldown identity.
 public static boolean shareCooldown(Artifacts.ArtifactItem source,Artifacts.ArtifactItem candidate){
  if(source!=candidate&&source.ability==Artifacts.Ability.WINGS&&candidate.ability==Artifacts.Ability.WINGS)return false;
  return source.ability==candidate.ability;
 }
 public static void expire(MinecraftServer server,Map<UUID,?> active){
  if(active.isEmpty())return;
  int now=server.getTickCount();ArrayList<UUID> due=null;
  for(var entry:active.entrySet())if(now>=ShopPowers.sealLeaseEnd(entry.getValue())){
   if(due==null)due=new ArrayList<>();due.add(entry.getKey());
  }
  if(due==null)return;
  for(var id:due){var player=server.getPlayerList().getPlayer(id);if(player!=null)ShopPowers.sealLeaseLand(player);}
 }
}
