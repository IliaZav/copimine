package me.copimine.fabric.event;
import java.lang.invoke.*;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.*;

final class CoreOffering {
 static final String[] NAMES={"Алмазы","Око Эндера","Осколки аметиста","Стержни ифрита"};
 static final Item[] ITEMS={Items.DIAMOND,Items.ENDER_EYE,Items.AMETHYST_SHARD,Items.BLAZE_ROD};
 static final System.Logger LOG=System.getLogger("CopiMine/CoreOffering");
 static final VarHandle STORAGE;
 static {try{STORAGE=MethodHandles.privateLookupIn(PlayerList.class,MethodHandles.lookup()).findVarHandle(PlayerList.class,"playerIo",PlayerDataStorage.class);}catch(ReflectiveOperationException e){throw new ExceptionInInitializerError(e);}}
 static MinecraftServer host; static OfferingJournal book; static String key; static int age,lastWarning=Integer.MIN_VALUE,lastTick=Integer.MIN_VALUE;
 static OfferingJournal current(ServerLevel w)throws IOException{
  String next=CoreSeats.setupKey();
  if(host!=w.getServer()||!Objects.equals(next,key)||book==null){
   OfferingView.clear();host=w.getServer();key=next;book=null;age=0;lastTick=Integer.MIN_VALUE;
   if(next!=null)book=new OfferingJournal(RiftService.get().dir().resolve("core-offerings"),UUID.fromString(next));
  }
  return book;
 }
 static void warn(MinecraftServer s,Exception e){if(lastWarning==Integer.MIN_VALUE||s.getTickCount()-lastWarning>=200||lastWarning>s.getTickCount()){lastWarning=s.getTickCount();LOG.log(System.Logger.Level.WARNING,"Core offerings temporarily locked: "+e.getClass().getSimpleName()+": "+e.getMessage());}}
 static void msg(ServerPlayer p,String s){p.sendOverlayMessage(Component.literal(s));}
 static boolean ready(ServerLevel w){
  if(!CoreSeats.dynamic())return true;
  if(CoreSeats.setupUsed()||!DungeonRiftEntry.mapped(w)||!DungeonRiftEntry.before())return false;
  try{var b=current(w);return b!=null&&b.phase==2&&b.pending==null;}catch(IOException|RuntimeException e){warn(w.getServer(),e);return false;}
 }
 // A configured resource-paid core no longer requires individual dungeon clearance or shards.
 // Legacy, non-configured routes retain their original per-player pledge check.
 static boolean pledgeSatisfied(ServerPlayer p){
  return CoreSeats.selection()!=null||DungeonRiftEntry.stages.getOrDefault(p.getUUID(),0)==3;
 }
 static boolean allow(ServerLevel w){
  if(ready(w))return true;
  DungeonRiftEntry.charge=0;DungeonRiftEntry.held=Set.of();CoreSeats.lastOrder=List.of();return false;
 }
 static int item(ItemStack stack){for(int i=0;i<ITEMS.length;i++)if(stack.is(ITEMS[i]))return i;return -1;}
 static Path playerFile(MinecraftServer s,UUID id){return s.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id+".dat");}
 static int marker(MinecraftServer s,OfferingJournal.Pending tx)throws IOException{
  Path path=playerFile(s,tx.player());
  if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>16L*1024*1024)throw new IOException("player save unavailable");
  var tags=NbtIo.readCompressed(path,NbtAccounter.create(32L*1024*1024)).getListOrEmpty("Tags");
  boolean old=false,paid=false;
  for(int i=0;i<tags.size();i++){String v=tags.getStringOr(i,"");old|=tx.marker(false).equals(v);paid|=tx.marker(true).equals(v);}
  return old==paid?-1:paid?1:0;
 }
 static void save(MinecraftServer s,ServerPlayer p)throws IOException{
  ((PlayerDataStorage)STORAGE.get(s.getPlayerList())).save(p);
  try(var c=FileChannel.open(playerFile(s,p.getUUID()),StandardOpenOption.WRITE)){c.force(true);}
 }
 static void recover(MinecraftServer s,OfferingJournal b)throws IOException{
  var tx=b.pending;if(tx==null)return;
  var live=s.getPlayerList().getPlayer(tx.player());
  // If disk was temporarily unavailable after an in-memory debit, finish that same debit.
  if(live!=null&&live.entityTags().contains(tx.marker(true)))save(s,live);
  int m=marker(s,tx);if(m<0)throw new IOException("pending player receipt unverifiable");
  if(live!=null&&live.entityTags().contains(tx.marker(true))&&m!=1)throw new IOException("player receipt save not confirmed");
  b.finish(m==1);if(live!=null){live.removeTag(tx.marker(false));live.removeTag(tx.marker(true));}
 }
 // Installed AFTER native main hand / alive / auth / genuine altar / before-start checks.
 static InteractionResult interact(ServerLevel w,ServerPlayer p){
  var sel=CoreSeats.selection();if(sel==null)return null; // legacy signed Crypt Echo shard callback unchanged
  if(CoreSeats.setupUsed())return InteractionResult.FAIL;
  var stack=p.getMainHandItem();int k=item(stack);if(k<0)return InteractionResult.FAIL; // no per-player shard debit for configured cores
  if(p.level()!=w||!DungeonRiftEntry.mapped(w)||!DungeonRiftEntry.before()||
    !sel.altar().equals(DungeonRiftEntry.plan.altar())||!w.getBlockState(sel.altar()).is(Blocks.LODESTONE)||
    p.distanceToSqr(sel.altar().getX()+.5,sel.altar().getY()+.5,sel.altar().getZ()+.5)>36||
    !DungeonRiftEntry.eligible(p))return InteractionResult.FAIL;
  if(!stack.getComponentsPatch().isEmpty()){msg(p,"Ядро принимает обычные материалы, без особых свойств.");return InteractionResult.FAIL;}
  if(!DungeonRiftEntry.compatible(p)){msg(p,"Обновите CopiMine через лаунчер.");return InteractionResult.FAIL;}
  if(!CoreSeats.canMark(w)||!DungeonRiftEntry.readyForPledge(RiftService.get(),p)){
    msg(p,"Арена ещё не готова. Материалы остались у вас.");return InteractionResult.FAIL;
  }
  try{
   var b=current(w);if(b==null)return InteractionResult.FAIL;recover(w.getServer(),b);
   int n=b.take(k,stack.getCount());if(n==0){msg(p,b.phase>0?"Материалы уже собраны.":"Этот материал уже собран.");return InteractionResult.FAIL;}
   transfer(w,p,stack,b,k,n);
   if(b.phase==1){age=0;OfferingView.hideText();}
   msg(p,b.phase==1?"Ядро пробуждается…":NAMES[k]+": "+b.got[k]+" / "+OfferingJournal.COST[k]);
   return InteractionResult.SUCCESS;
  }catch(IOException|RuntimeException e){warn(w.getServer(),e);msg(p,"Не удалось подтвердить вклад. Проверьте счётчик ядра.");return InteractionResult.FAIL;}
 }
 static void transfer(ServerLevel w,ServerPlayer p,ItemStack stack,OfferingJournal b,int k,int n)throws IOException{
  if(stack!=p.getMainHandItem()||item(stack)!=k||!stack.getComponentsPatch().isEmpty()||n<1||n>stack.getCount()||b.take(k,n)!=n)throw new IOException("offering changed");
  var s=w.getServer();var tx=new OfferingJournal.Pending(p.getUUID(),UUID.randomUUID(),k,n);
  if(!p.addTag(tx.marker(false)))throw new IOException("player receipt unavailable");
  try{
   save(s,p);if(marker(s,tx)!=0)throw new IOException("player preparation not confirmed");
   b.prepare(tx);
  }catch(IOException|RuntimeException e){p.removeTag(tx.marker(false));throw e;}
  p.removeTag(tx.marker(false));if(!p.addTag(tx.marker(true))){b.finish(false);throw new IOException("player receipt could not be marked");}
  stack.shrink(n);p.containerMenu.broadcastChanges();
  // Never refund/credit based only on an exception: reread the durable tag coupled to the native inventory.
  save(s,p);if(marker(s,tx)!=1)throw new IOException("debit not yet durable");
  b.finish(true);p.removeTag(tx.marker(true));
 }
 static void tick(MinecraftServer server){
  ServerLevel w=server.overworld();var sel=CoreSeats.selection();
  if(sel==null||CoreSeats.setupUsed()||!DungeonRiftEntry.mapped(w)||!DungeonRiftEntry.before()||
    !w.hasChunkAt(sel.altar())||!w.getBlockState(sel.altar()).is(Blocks.LODESTONE)){
   OfferingView.clear();return;
  }
  try{
   var b=current(w);if(b==null)return;
   if(b.pending!=null&&server.getTickCount()%20==0)recover(server,b);
   if(lastTick==server.getTickCount())return;lastTick=server.getTickCount();
   if(b.phase==1){
    OfferingView.hideText();OfferingView.animate(w,sel.altar(),age);
    if(++age>=OfferingJournal.TICKS){b.activate();OfferingView.pulse(w,sel.altar(),sel.seats());}
   }
   if(server.getTickCount()%10==0||b.phase==2&&age==OfferingJournal.TICKS)OfferingView.show(w,sel.altar(),b);
   if(b.phase==2)age=0;
  }catch(IOException|RuntimeException e){warn(server,e);OfferingView.clear();}
 }
}
