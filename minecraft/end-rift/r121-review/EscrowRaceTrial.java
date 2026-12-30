package me.copimine.fabric.economy;
import java.util.*;import java.sql.*;import java.util.concurrent.*;
import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.item.*;import net.minecraft.core.component.DataComponents;import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import me.copimine.fabric.artifacts.Artifacts;
/** Isolated gameplay/real database test mod only. Never bundled in candidate JAR. */
public final class EscrowRaceTrial{
 static void yes(boolean value,String why){if(!value)throw new AssertionError(why);}
 static int stage;static long from;static ArNote first,second,third,finalNote;static String rejected,replayed;static ItemStack beforeReserve;
 static long n(Connection c,String sql)throws Exception{try(var q=c.createStatement();var rs=q.executeQuery(sql)){rs.next();return rs.getLong(1);}}
 static String acc(ServerPlayer p){return BankTransfers.account(p.getUUID());}
 static long bal(Connection c,ServerPlayer p)throws Exception{return n(c,"SELECT coalesce(sum(balance),0) FROM cmv4_bank_accounts WHERE account_id='"+acc(p)+"'");}
 static void owned(ServerPlayer p,int slot,ArNote n){yes(n.equals(ArNote.read(p.getInventory().getItem(slot))),"moved stack no longer genuine");}
 static boolean owns(ServerPlayer p,ArNote n){for(int i=0;i<p.getInventory().getContainerSize();i++)if(n.equals(ArNote.read(p.getInventory().getItem(i))))return true;return false;}
 static ArNote depositStack(ServerPlayer p,int slot,int amount){var n=new ArNote(UUID.randomUUID().toString(),amount);var stack=ArNote.create(n.serial(),n.amount());
  p.getInventory().setItem(slot,stack);return n;}
 static void transfer(ServerPlayer a,int from,ServerPlayer b,int to){var inv=a.getInventory();var st=inv.removeItemNoUpdate(from);b.getInventory().setItem(to,st);}
 static void hit(ServerPlayer a,ServerPlayer v,int want){ScytheBank.request(a,v,want);}
 public static boolean tick(ServerPlayer a,ServerPlayer v,ServerPlayer bystander,int tick)throws Exception{
  if(!EconomyModule.ready()){yes(tick<760,"lab economy never became ready");return false;}
  var cold=java.nio.file.Path.of("escrow-crash-fixture.txt");
  if("1".equals(System.getenv("SCYTHE_COLD_BOOT"))&&java.nio.file.Files.exists(cold)){
   var rows=java.nio.file.Files.readAllLines(cold);var unpaid=new ArNote(rows.get(0),2);var paid=new ArNote(rows.get(1),2);
   if(ScytheEscrow.data(v).hasAttached(ScytheEscrow.SLOT)||ScytheEscrow.data(bystander).hasAttached(ScytheEscrow.SLOT)){
    ScytheEscrow.reconcile(v);ScytheEscrow.reconcile(bystander);yes(tick<800,"cold claims pending");return false;}
   yes(owns(v,unpaid)&&!owns(bystander,paid),"cold recovery returned wrong currency");int cnt=0;for(int i=0;i<36;i++)if(unpaid.equals(ArNote.read(v.getInventory().getItem(i))))cnt++;
   try(var c=EconomyModule.INSTANCE.open()){yes(cnt==1&&bal(c,a)==5&&n(c,"SELECT COUNT(*) FROM cmv4_bank_transfers")==2,"cold quantity or ledger changed");}
   System.out.println("R121_SCYTHE_COLD_PASS hardJVMExit=true uncommittedReturnedOnce=true committedRemainsDebited=true balance=5");return true;
  }
  switch(stage){
   case 0->{
    a.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Artifacts.ITEMS.get("kosa_nalogovoy_inspekcii")));
    yes(me.copimine.fabric.artifacts.ScytheCombat.eligible(a,v),"ineligible fixture pair");
    first=depositStack(v,17,3);hit(a,v,3);transfer(v,17,bystander,17);owned(bystander,17,first);
    from=tick;stage=1;
   }
   case 1->{
    if(tick-from<25)return false;
    try(var c=EconomyModule.INSTANCE.open()){
     yes(bal(c,a)==0&&bal(c,v)==0&&n(c,"SELECT COUNT(*) FROM cmv4_bank_transfers")==0,"moved note caused a debit");
     yes(n(c,"SELECT COUNT(*) FROM cmv4_ar_notes WHERE serial='"+first.serial()+"' AND status='SPENT'")==0,"transferred note was spent");
     c.setAutoCommit(false);yes(ArLedger.redeem(c,first.serial(),bystander.getUUID().toString(),3,System.currentTimeMillis()),"bystander cannot redeem");c.rollback();
    }
    // Exercise a failed DB commit/rollback AFTER the strip/save handoff itself.
    second=depositStack(v,18,3);var st=v.getInventory().getItem(18);st.set(DataComponents.CUSTOM_NAME,Component.literal("Тестовая купюра"));
    beforeReserve=st.copy();yes(beforeReserve.has(DataComponents.CUSTOM_NAME),"fixture has no custom name before reserve");rejected=UUID.randomUUID().toString();
    yes(ScytheEscrow.reserve(v,a.getUUID(),rejected,List.of(second)),"durable reserve refused");
    yes(!owns(v,second)&&ScytheEscrow.data(v).hasAttached(ScytheEscrow.SLOT),"note still accessible after reserve");
    yes(!ScytheEscrow.reserve(v,a.getUUID(),rejected,List.of(second)),"duplicate reserve");
    transfer(v,18,bystander,18);yes(!owns(bystander,second),"held note was transferable");
    // Prove it rolls back to the same owner without a free slot or appearance changes.
    for(int i=0;i<36;i++)if(v.getInventory().getItem(i).isEmpty())v.getInventory().setItem(i,new ItemStack(Items.COBBLESTONE));
    yes(!ScytheEscrow.release(v,rejected,false),"full inventory lost the reserve");v.getInventory().setItem(18,ItemStack.EMPTY);
    ScytheEscrow.reconcile(v);from=tick;stage=2;
   }
   case 2->{
    if(ScytheEscrow.data(v).hasAttached(ScytheEscrow.SLOT)){yes(tick-from<140,"rollback pending");return false;}
    owned(v,18,second);var returned=v.getInventory().getItem(18);yes(ItemStack.isSameItemSameComponents(beforeReserve,returned),"returned different components: nameBefore="+beforeReserve.get(DataComponents.CUSTOM_NAME)+" nameAfter="+returned.get(DataComponents.CUSTOM_NAME));
    yes(ScytheEscrow.release(v,rejected,false),"repeat rollback marker");int count=0;
    for(int i=0;i<36;i++)if(second.equals(ArNote.read(v.getInventory().getItem(i))))count++;yes(count==1,"rollback duplicated physical note");
    // Genuine, fully integrated successful request with only physical money.
    hit(a,v,3);from=tick;stage=3;
   }
   case 3->{
    if(tick-from<20)return false;
    try(var c=EconomyModule.INSTANCE.open()){
     if(bal(c,a)!=3){yes(tick-from<130,"payment never committed");return false;}
     yes(!owns(v,second)&&!owns(bystander,second),"spent physical note still tradeable");
     owned(bystander,17,first);yes(n(c,"SELECT COUNT(*) FROM cmv4_bank_transfers")==1,"not exactly one credit");
     try(var s=c.prepareStatement("SELECT idempotency_key FROM cmv4_bank_transfers");var rs=s.executeQuery()){rs.next();replayed=rs.getString(1);}
     c.setAutoCommit(false);var replay=ScytheBank.settle(c,replayed,v.getUUID(),"Victim",a.getUUID(),"Attacker",3,List.of(second));c.commit();yes(replay.replay(),"receipt not idempotent");
     yes(bal(c,a)==3&&n(c,"SELECT COUNT(*) FROM cmv4_bank_transfers")==1,"repeat credited");
    }
    yes(!ScytheEscrow.data(v).hasAttached(ScytheEscrow.SLOT),"commit left attached reserve");
    System.out.println("R121_SCYTHE_RACE_PASS beforeAckTransfer=redeemableByThird afterReserveTransfer=empty rollback=originalNamedStack fullInventory=held duplicate=one bankCredit=3");
    if("1".equals(System.getenv("SCYTHE_COLD_BOOT"))){
     var u=depositStack(v,18,2);var paid=depositStack(bystander,20,2);String key1=UUID.randomUUID().toString(),key2=UUID.randomUUID().toString();
     yes(ScytheEscrow.reserve(v,a.getUUID(),key1,List.of(u)),"precrash unpaid reserve refused");
     try(var c=EconomyModule.INSTANCE.open()){c.setAutoCommit(false);
      var r=ScytheBank.settle(c,key2,bystander.getUUID(),"Bystander",a.getUUID(),"Attacker",2,List.of(paid));
      yes(r.spent().size()==1&&ScytheEscrow.reserve(bystander,a.getUUID(),key2,r.spent()),"precrash paid reserve refused");c.commit();}
     java.nio.file.Files.write(cold,List.of(u.serial(),paid.serial()));System.out.flush();Runtime.getRuntime().halt(91);
    }
    return true;
   }
  }return false;
 }
}
