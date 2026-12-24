package me.copimine.fabric.dungeon;
import com.google.gson.JsonElement;import com.mojang.serialization.JsonOps;
import java.io.*;import java.nio.file.*;import java.util.*;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.Vec3;
/** Durable per-participant native loot roll, released only after the gate journal confirms an open exit.
 * Overflow stays pending; a crash during delivery never automatically duplicates a reward. */
final class DungeonLootAdapter implements DungeonProgression.CompletionPort {
 private enum State{PREPARED,READY,DELIVERING,DELIVERED}
 private record Prize(UUID attempt,UUID player,State state,List<JsonElement> items){
    Prize{Objects.requireNonNull(attempt);Objects.requireNonNull(player);Objects.requireNonNull(state);items=List.copyOf(items);if(items.size()>36)throw new IllegalArgumentException("Prize capacity");}
    Prize state(State s){return new Prize(attempt,player,s,s==State.DELIVERED?List.of():items);}
 }
 private final Map<String,Prize> rows=new LinkedHashMap<>();
 private Path path;private boolean ready;
 static void install(DungeonProgression p){var a=new DungeonLootAdapter();DungeonProgression.bindCompletionPort(a);
    ServerLifecycleEvents.SERVER_STARTED.register(a::load);ServerLifecycleEvents.SERVER_STOPPING.register(s->{a.ready=false;a.rows.clear();});
    ServerTickEvents.END_SERVER_TICK.register(s->{if(s.getTickCount()%20==0)a.tick(s);});
 }
 private void load(MinecraftServer s){try{path=s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-dungeon-progression/personal-loot.json");
    var data=DungeonPlanStore.load(path,Prize[].class,new Prize[0]);if(data.length>1000)throw new IOException("Too many receipts");
    for(var r:data)if(rows.putIfAbsent(key(r.attempt,r.player),r)!=null)throw new IOException("Duplicate prize");
    ready=true;
    long uncertain=rows.values().stream().filter(r->r.state==State.DELIVERING).count();
    if(uncertain>0)DungeonProgression.LOG.warn("Dungeon prize deliveries requiring manual review: {}",uncertain);
 }catch(IOException|RuntimeException e){ready=false;DungeonProgression.LOG.error("Dungeon loot disabled; receipts preserved",e);}}
 private static String key(UUID attempt,UUID user){return attempt+":"+user;}
 private void persist()throws IOException{var data=rows.values().toArray(Prize[]::new);if(DungeonPlanStore.JSON.toJson(data).getBytes(java.nio.charset.StandardCharsets.UTF_8).length>360000)throw new IOException("Prize storage capacity");DungeonPlanStore.write(path,data);}
 private void swap(Map<String,Prize> replacement)throws IOException{
    var backup=new LinkedHashMap<>(rows);rows.clear();rows.putAll(replacement);
    try{persist();}catch(IOException|RuntimeException e){rows.clear();rows.putAll(backup);throw e;}
 }
 private static LootTable table(ServerLevel w,String key){return w.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,Identifier.parse(key)));}
 public boolean validate(ServerLevel w,String k){if(!ready)return false;var t=table(w,k);return t!=LootTable.EMPTY&&t.getParamSet().equals(LootContextParamSets.CHEST);}
 public boolean prepare(ServerLevel w,DungeonProgression.RewardRequest req)throws IOException{
    if(!validate(w,req.rewardKey()))return false;var t=table(w,req.rewardKey());var next=new LinkedHashMap<>(rows);
    var at=new Vec3(req.x()+.5,req.y()+.5,req.z()+.5);var ops=RegistryOps.create(JsonOps.INSTANCE,w.registryAccess());
    for(var id:req.clear().eligible()){
       var k=key(req.clear().attemptId(),id);if(next.containsKey(k))continue;
       var params=new LootParams.Builder(w).withParameter(LootContextParams.ORIGIN,at).create(LootContextParamSets.CHEST);
       long seed=req.clear().attemptId().getLeastSignificantBits()^id.getMostSignificantBits()^id.getLeastSignificantBits();if(seed==0)seed=1;
       var loot=t.getRandomItems(params,seed);if(loot.size()>36)return false;
       var items=new ArrayList<JsonElement>();for(var stack:loot){if(stack.isEmpty())continue;var encoded=ItemStack.CODEC.encodeStart(ops,stack).result();if(encoded.isEmpty())return false;items.add(encoded.get());}
       next.put(k,new Prize(req.clear().attemptId(),id,State.PREPARED,items));
    }if(next.size()>1000)return false;swap(next);return true;
 }
 public boolean release(ServerLevel w,DungeonProgression.RewardRequest req)throws IOException{
    if(!ready)return false;var next=new LinkedHashMap<>(rows);
    for(var id:req.clear().eligible()){var k=key(req.clear().attemptId(),id);var r=next.get(k);if(r==null)return false;if(r.state==State.PREPARED)next.put(k,r.state(State.READY));}
    swap(next);tick(w.getServer());return true;
 }
 private void tick(MinecraftServer server){if(!ready)return;for(var r:List.copyOf(rows.values())){
    if(r.state!=State.READY)continue;var p=server.getPlayerList().getPlayer(r.player);if(p==null||!p.isAlive()||!AuthModule.isAuthenticated(p)
      ||!(p.gameMode()==GameType.SURVIVAL||p.gameMode()==GameType.ADVENTURE))continue;
    try{deliver(server,p,r);}catch(IOException|RuntimeException e){DungeonProgression.LOG.warn("Dungeon prize remains pending or under review",e);}
 }}
 private void deliver(MinecraftServer server,ServerPlayer p,Prize r)throws IOException{
    var inv=p.getInventory();var ops=RegistryOps.create(JsonOps.INSTANCE,p.registryAccess());
    List<ItemStack> finalSlots=new ArrayList<>();for(int i=0;i<36;i++)finalSlots.add(inv.getItem(i).copy());
    for(var j:r.items){var item=ItemStack.CODEC.parse(ops,j).result().orElseThrow(()->new IOException("Invalid prize item")).copy();
       for(int i=0;i<36&&!item.isEmpty();i++){var slot=finalSlots.get(i);if(slot.isEmpty()||!ItemStack.isSameItemSameComponents(slot,item))continue;
          int count=Math.min(item.getCount(),Math.max(0,slot.getMaxStackSize()-slot.getCount()));if(count>0){slot.grow(count);item.shrink(count);}}
       for(int i=0;i<36&&!item.isEmpty();i++)if(finalSlots.get(i).isEmpty()){int count=Math.min(item.getCount(),item.getMaxStackSize());finalSlots.set(i,item.copyWithCount(count));item.shrink(count);}
       if(!item.isEmpty())return; // do not reserve or partially deliver
    }
    var k=key(r.attempt,r.player);var next=new LinkedHashMap<>(rows);next.put(k,r.state(State.DELIVERING));swap(next);
    for(int i=0;i<36;i++)inv.setItem(i,finalSlots.get(i));inv.setChanged();p.containerMenu.broadcastChanges();p.inventoryMenu.broadcastChanges();
    // Player data is flushed before completion. If interrupted after reserve, fail closed for admin review.
    server.getPlayerList().saveAll();next=new LinkedHashMap<>(rows);next.put(k,r.state(State.DELIVERED));swap(next);
    p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Награда за данж получена."));
 }
}
