package me.copimine.fabric.economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;import java.util.concurrent.*;import java.sql.*;
import net.fabricmc.fabric.api.attachment.v1.*;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.item.ItemStack;
import me.copimine.fabric.packmixin.EscrowStoreAccess;
/**
 * Physical ownership is confirmed *after* the bank has picked the exact serials
 * but *before* the DB transaction may commit. The stacks are escrowed in the
 * player's own persistent attachment, saved atomically with the now-empty slots.
 * The database worker never reads or writes a game inventory.
 */
public final class ScytheEscrow {
 private ScytheEscrow(){}
 record Claim(String key,String owner,String to,List<ItemStack> stacks){
  static final Codec<Claim> CODEC=RecordCodecBuilder.create(i->i.group(Codec.STRING.fieldOf("key").forGetter(Claim::key),Codec.STRING.fieldOf("owner").forGetter(Claim::owner),
   Codec.STRING.fieldOf("to").forGetter(Claim::to),ItemStack.CODEC.listOf(1,3).fieldOf("stacks").forGetter(Claim::stacks)).apply(i,Claim::new));
 }
 static final String ID="copimine:scythe_escrow_v1";
 static final AttachmentType<Claim> SLOT=AttachmentRegistry.<Claim>create(Identifier.parse(ID),b->b.persistent(Claim.CODEC).copyOnDeath());
 static final Set<String> resolving=ConcurrentHashMap.newKeySet();
 static AttachmentTarget data(ServerPlayer p){return (AttachmentTarget)(Object)p;}
 public static void init(){ServerTickEvents.END_SERVER_TICK.register(s->{if(s.getTickCount()%40!=0||!EconomyModule.ready())return;
   for(var p:s.getPlayerList().getPlayers())if(data(p).hasAttached(SLOT))reconcile(p);});}
 static boolean save(ServerPlayer p,String expected){
  var store=((EscrowStoreAccess)(Object)p.level().getServer().getPlayerList()).copimine$escrowPlayerStore();
  store.save(p);
  // The vanilla save method returns void even on an IO failure: check the disk
  // snapshot before authorizing a debit or exposing a returned note for trade.
  var saved=store.load(p.nameAndId());
  if(saved.isEmpty())return false;
  return Objects.equals(expected,saved.get().getCompound("fabric:attachments").flatMap(t->t.getCompound(ID)).flatMap(t->t.getString("key")).orElse(null));
 }
 static boolean reserve(ServerPlayer p,UUID to,String key,List<ArNote> spent){
  var srv=p.level().getServer();
  if(!srv.isSameThread()||srv.getPlayerList().getPlayer(p.getUUID())!=p||!p.isAlive()||data(p).hasAttached(SLOT)||spent.isEmpty()||spent.size()>3)return false;
  var inv=p.getInventory();var slots=new ArrayList<Integer>();var stacks=new ArrayList<ItemStack>();var unique=new HashSet<String>();
  for(var n:spent){if(!unique.add(n.serial()))return false;int found=-1;for(int k=0;k<inv.getContainerSize();k++){
    var st=inv.getItem(k);if(st.getCount()==1&&n.equals(ArNote.read(st))){if(found!=-1)return false;found=k;}}
   if(found<0)return false;slots.add(found);stacks.add(inv.getItem(found).copy());}
  var q=new Claim(key,p.getUUID().toString(),to.toString(),List.copyOf(stacks));
  data(p).setAttached(SLOT,q);for(int k:slots)inv.setItem(k,ItemStack.EMPTY);inv.setChanged();p.containerMenu.broadcastChanges();
  // If verification fails the inventory is still held; reconciliation will see
  // the rolled-back receipt and return it, never handing it out twice.
  return save(p,key);
 }
 static boolean handoff(MinecraftServer server,UUID victim,UUID attacker,String key,List<ArNote> spent)throws Exception{
  if(spent.isEmpty())return true;long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
  var done=new CompletableFuture<Boolean>();server.execute(()->{
   try{var v=server.getPlayerList().getPlayer(victim);var a=server.getPlayerList().getPlayer(attacker);
    done.complete(System.nanoTime()<until && v!=null && a!=null && reserve(v,attacker,key,spent));}
   catch(Exception e){done.completeExceptionally(e);}
  });return done.get(5,TimeUnit.SECONDS);
 }
 // Only the main server thread; if inventory is full wait without dropping any
 // valuable item on the floor. Restore the *actual* stack including custom components.
 static boolean release(ServerPlayer p,String key,boolean committed){
  var s=p.level().getServer();if(!s.isSameThread()||s.getPlayerList().getPlayer(p.getUUID())!=p||!p.isAlive())return false;
  var q=data(p).getAttached(SLOT);if(q==null)return true;
  if(!key.equals(q.key())||!p.getUUID().toString().equals(q.owner()))return false;
  var inv=p.getInventory();var restored=new ArrayList<Integer>();var holes=new ArrayList<Integer>();
  if(!committed){for(int i=0;i<36;i++)if(inv.getItem(i).isEmpty())holes.add(i);if(holes.size()<q.stacks().size())return false;
   for(int i=0;i<q.stacks().size();i++){var slot=holes.get(i);inv.setItem(slot,q.stacks().get(i).copy());restored.add(slot);}}
  data(p).removeAttached(SLOT);boolean written=false;
  try{written=save(p,null);return written;}
  finally{if(!written){for(int slot:restored)inv.setItem(slot,ItemStack.EMPTY);data(p).setAttached(SLOT,q);}
   inv.setChanged();p.containerMenu.broadcastChanges();}
 }
 static boolean committed(Connection c,Claim q)throws SQLException{
  try(var st=c.createStatement()){st.execute("SET LOCAL lock_timeout='2s'");st.execute("SET LOCAL statement_timeout='5s'");}
  try(var st=c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,0))")){st.setString(1,q.key());st.executeQuery().close();}
  try(var st=c.prepareStatement("SELECT from_account_id,to_account_id,amount FROM cmv4_bank_transfers WHERE idempotency_key=?")){
   st.setString(1,q.key());try(var rs=st.executeQuery()){if(!rs.next())return false;
    if(!BankTransfers.account(UUID.fromString(q.owner())).equals(rs.getString(1))||!BankTransfers.account(UUID.fromString(q.to())).equals(rs.getString(2))||rs.getLong(3)<1||rs.getLong(3)>3)throw new SQLException("conflicting receipt");
    return true;}}
 }
 static void reconcile(ServerPlayer player){
  var q=data(player).getAttached(SLOT);if(q==null||!player.getUUID().toString().equals(q.owner())||!resolving.add(q.key()))return;
  var id=player.getUUID();var s=player.level().getServer();
  // No stack access on the worker; only the receipt/party strings are consulted.
  try{EconomyModule.submitScythe(()->{try{
   boolean paid;try(var c=EconomyModule.INSTANCE.open()){c.setAutoCommit(false);try{paid=committed(c,q);c.commit();}catch(Exception e){c.rollback();throw e;}}
   s.execute(()->{try{var p=s.getPlayerList().getPlayer(id);if(p!=null)release(p,q.key(),paid);}finally{resolving.remove(q.key());}});
  }catch(Exception e){resolving.remove(q.key());}});}catch(RuntimeException e){resolving.remove(q.key());}
 }
}
