package me.copimine.fabric.economy;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
/** A hit receipt previews possible notes; actual ownership is rechecked and the original
 * stacks durably reserved in a main-thread turn before commit. No inventory access on the DB executor.
 * The account transfer, serial redemptions and durable change ticket commit together. */
public final class ScytheBank {
 private ScytheBank(){}
 record Outcome(long amount,long fromBank,List<ArNote> spent,String change,boolean replay){}
 private static final String boot=UUID.randomUUID().toString();
 private static final Set<String> busy=ConcurrentHashMap.newKeySet();
 public static void request(ServerPlayer a,ServerPlayer v,int wanted){
    if(wanted<1||wanted>3||!EconomyModule.ready()||!me.copimine.fabric.artifacts.ScytheCombat.eligible(a,v))return;
    var server=a.level().getServer();var attacker=a.getUUID();var victim=v.getUUID();
    String an=a.getGameProfile().name(),vn=v.getGameProfile().name();
    // At most one outstanding money operation per pair; fail closed under DB backlog.
    String pair=attacker+":"+victim;if(busy.size()>=256||!busy.add(pair))return;
    String receipt=UUID.nameUUIDFromBytes((boot+":"+pair+":"+a.level().getGameTime()).getBytes(StandardCharsets.UTF_8)).toString();
    var notes=new ArrayList<ArNote>();
    for(int i=0;i<v.getInventory().getContainerSize();i++){var n=ArNote.read(v.getInventory().getItem(i));if(n!=null)notes.add(n);}
    try { EconomyModule.submitScythe(()->{
      try{
        Outcome r;
        try(var c=EconomyModule.INSTANCE.open()){
          c.setAutoCommit(false);
          try{r=settle(c,receipt,victim,vn,attacker,an,wanted,notes);
           if(!r.replay()&&!ScytheEscrow.handoff(server,victim,attacker,receipt,r.spent())){c.rollback();return;}
           c.commit();}
          catch(Exception x){c.rollback();throw x;}
        }
        if(r.replay()||r.amount()==0)return;
        try{EconomyModule.publishScythe();}catch(RuntimeException ignored){System.err.println("[CopiMine] Scythe committed, balance refresh deferred.");}
        server.execute(()->{
          var target=server.getPlayerList().getPlayer(victim);var owner=server.getPlayerList().getPlayer(attacker);
          if(target!=null){
            if(!r.spent().isEmpty())ScytheEscrow.release(target,receipt,true);
            if(r.change()!=null && target.getInventory().getFreeSlot()>=0 && target.isAlive())
              EconomyModule.collectScytheChange(target,r.change());
            target.sendSystemMessage(Component.literal("Коса: потеряно "+r.amount()+" АР ("+r.fromBank()+" со счёта, "+(r.amount()-r.fromBank())+" наличными)."));
          }
          if(owner!=null)owner.sendSystemMessage(Component.literal("Коса: на счёт поступило "+r.amount()+" АР."));
        });
      }catch(Exception e){System.err.println("[CopiMine] Scythe transfer unconfirmed: "+e.getClass().getSimpleName());}
      finally{busy.remove(pair);}
    });}catch(RuntimeException e){busy.remove(pair);}
 }
 static Outcome settle(Connection c,String key,UUID v,String vn,UUID a,String an,int want,List<ArNote> notes)throws SQLException{
   if(c.getAutoCommit()||a.equals(v)||want<1||want>3)throw new IllegalArgumentException("Invalid scythe transaction");
   // Short, bounded waits on a dedicated DB worker, never on a server tick.
   try(var st=c.createStatement()){st.execute("SET LOCAL lock_timeout='2s'");st.execute("SET LOCAL statement_timeout='5s'");}
   try(var st=c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,0))")){st.setString(1,key);st.executeQuery().close();}
   String va=BankTransfers.account(v),aa=BankTransfers.account(a);
   try(var st=c.prepareStatement("SELECT from_account_id,to_account_id,amount FROM cmv4_bank_transfers WHERE idempotency_key=?")){
     st.setString(1,key);try(var rs=st.executeQuery()){if(rs.next()){
       if(!rs.getString(1).equals(va)||!rs.getString(2).equals(aa))throw new SQLException("Receipt conflict");
       return new Outcome(rs.getLong(3),0,List.of(),null,true);
     }}
   }
   boolean ordered=va.compareTo(aa)<0;
   BankTransfers.ensurePlayerAccount(c,ordered?v:a,ordered?vn:an);
   BankTransfers.ensurePlayerAccount(c,ordered?a:v,ordered?an:vn);
   long first=BankTransfers.lock(c,ordered?va:aa),second=BankTransfers.lock(c,ordered?aa:va);
   long balance=ordered?first:second;if(balance<0)throw new SQLException("Invalid available balance");
   long fromBank=Math.min(want,balance),needs=want-fromBank,paid=0,now=System.currentTimeMillis();
   var spent=new ArrayList<ArNote>();String change=null;
   // The server already checked each note through the native certified-item reader.
   // Even if duplicate copies are present or a concurrent deposit wins, its serial pays once.
   var seen=new HashSet<String>();
   for(var n:notes.stream().filter(Objects::nonNull).sorted(Comparator.comparingLong(ArNote::amount).thenComparing(ArNote::serial)).toList()){
     if(paid>=needs)break;
     if(n.amount()<=0||!seen.add(n.serial())||!ArLedger.redeem(c,n.serial(),v.toString(),n.amount(),now))continue;
     spent.add(n);
     balance=Math.addExact(balance,n.amount());
     BankTransfers.update(c,va,balance,now);
     String dep=key+":d"+spent.size();
     BankTransfers.insertLedger(c,dep,va,"",v.toString(),"DEPOSIT",n.amount(),balance,dep,vn,"scythe cash",now);
     long take=Math.min(needs-paid,n.amount());paid+=take;
     long left=n.amount()-take;
     if(left>0){
       change=UUID.nameUUIDFromBytes(("change:"+key).getBytes(StandardCharsets.UTF_8)).toString();
       // READY is the existing durable, owner-bound bank pickup queue; do not mint
       // in memory here. The normal delivery protocol persists and verifies the serial.
       try(var st=c.prepareStatement("INSERT INTO cmv4_ar_notes(serial,holder,amount,issued_at,status) VALUES(?,?,?,?,'READY')")){
          st.setString(1,change);st.setString(2,v.toString());st.setLong(3,left);st.setLong(4,now);st.executeUpdate();
       }
       balance-=left;BankTransfers.update(c,va,balance,now);
       String out=key+":change";BankTransfers.insertLedger(c,out,va,"",v.toString(),"WITHDRAW",left,balance,out,vn,"scythe change",now);
     }
   }
   long net=fromBank+paid;if(net>0)BankTransfers.execute(c,v,vn,a,an,net,key,"SCYTHE_HIT;bank="+fromBank+";physical="+paid);
   return new Outcome(net,fromBank,List.copyOf(spent),change,false);
 }
}
