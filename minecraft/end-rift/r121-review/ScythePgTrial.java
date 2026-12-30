package me.copimine.fabric.economy;
import java.sql.*;import java.util.*;import java.util.concurrent.*;
public class ScythePgTrial {
 static Connection open()throws Exception{return DriverManager.getConnection(System.getenv("SCYTHE_TEST_JDBC"),"qa",System.getenv("SCYTHE_TEST_PASSWORD"));}
 static final UUID v=UUID.randomUUID(),a=UUID.randomUUID();
 static void ok(boolean b,String m){if(!b)throw new AssertionError(m);}
 static long n(Connection c,String sql)throws Exception{try(var s=c.createStatement();var r=s.executeQuery(sql)){r.next();return r.getLong(1);}}
 static void sql(Connection c,String q)throws Exception{try(var s=c.createStatement()){s.execute(q);}}
 static long bal(Connection c,UUID u)throws Exception{return n(c,"SELECT balance FROM cmv4_bank_accounts WHERE owner_uuid='"+u+"'");}
 static ScytheBank.Outcome hit(String key,int want,List<ArNote> notes)throws Exception{try(var c=open()){c.setAutoCommit(false);try{var r=ScytheBank.settle(c,key,v,"Victim",a,"Attacker",want,notes);c.commit();return r;}catch(Exception e){c.rollback();throw e;}}}
 public static void main(String[] args)throws Exception{
  String key=UUID.randomUUID().toString();var cash=new ArNote(UUID.randomUUID().toString(),10);
  try(var c=open()){
   sql(c,"CREATE TABLE cmv4_bank_accounts(account_id text primary key,owner_uuid text,owner_name text,account_type text,currency text,balance bigint CHECK(balance>=0),status text,version int,created_at bigint,updated_at bigint)");
   sql(c,"CREATE TABLE cmv4_bank_transfers(tx_id text primary key,from_account_id text,to_account_id text,amount bigint,currency text,status text,idempotency_key text unique,created_at bigint,actor text,details text)");
   sql(c,"CREATE TABLE cmv4_bank_ledger(tx_id text primary key,account_id text,counterparty_account_id text,player_uuid text,tx_type text,amount bigint,balance_after bigint,idempotency_key text unique,status text,created_at bigint,actor text,details text)");
   sql(c,"CREATE TABLE cmv4_ar_notes(serial text primary key,holder text,amount bigint,issued_at bigint,status text)");
   BankTransfers.ensurePlayerAccount(c,v,"Victim");BankTransfers.ensurePlayerAccount(c,a,"Attacker");BankTransfers.update(c,BankTransfers.account(v),1,0);
   var r=hit(key,3,List.of(cash));ok(r.amount()==3&&r.fromBank()==1&&r.spent().size()==1,"mixed");ok(bal(c,a)==3&&bal(c,v)==0,"balances");
   ok(n(c,"SELECT sum(amount) FROM cmv4_ar_notes WHERE status='READY'")==8,"durable physical change");
   ok(hit(key,3,List.of(cash)).replay(),"replay");ok(hit(UUID.randomUUID().toString(),3,List.of(cash,cash)).amount()==0,"double spend");
   var one=new ArNote(UUID.randomUUID().toString(),1);ok(hit(UUID.randomUUID().toString(),3,List.of(one)).amount()==1,"partial");
   BankTransfers.update(c,BankTransfers.account(v),5,0);
   var untouched=new ArNote(UUID.randomUUID().toString(),7);ok(hit(UUID.randomUUID().toString(),2,List.of(untouched)).spent().isEmpty(),"bank first");
   ok(bal(c,v)==3&&bal(c,a)==6,"bank-first balances");
   sql(c,"UPDATE cmv4_bank_accounts SET status='FROZEN' WHERE owner_uuid='"+a+"'");
   try{hit(UUID.randomUUID().toString(),2,List.of(untouched));throw new AssertionError("frozen account");}catch(SQLException expected){}
   ok(bal(c,v)==3&&bal(c,a)==6,"frozen rollback");
   sql(c,"UPDATE cmv4_bank_accounts SET status='ACTIVE' WHERE owner_uuid='"+a+"'");
   BankTransfers.update(c,BankTransfers.account(v),0,0);
   sql(c,"ALTER TABLE cmv4_bank_transfers ADD CONSTRAINT force_test_rollback CHECK(details NOT LIKE '%physical=2%') NOT VALID");
   try{hit(UUID.randomUUID().toString(),2,List.of(untouched));throw new AssertionError("post-redemption rollback");}catch(SQLException expected){}
   ok(n(c,"SELECT count(*) FROM cmv4_ar_notes WHERE serial='"+untouched.serial()+"'")==0&&bal(c,v)==0&&bal(c,a)==6,"post-redemption atomic");
   sql(c,"ALTER TABLE cmv4_bank_transfers DROP CONSTRAINT force_test_rollback");
   var e=Executors.newFixedThreadPool(2);
   try{var jobs=e.invokeAll(List.<Callable<Long>>of(()->hit(UUID.randomUUID().toString(),2,List.of(one,untouched)).amount(),()->hit(UUID.randomUUID().toString(),2,List.of(one,untouched)).amount()));
   ok(jobs.get(0).get()+jobs.get(1).get()==2,"concurrent double spend");}finally{e.shutdownNow();}
   ok(bal(c,a)==8&&bal(c,v)==0,"concurrent totals");
   System.out.println("SCYTHE_PG_PASS mixed=1+2 change=8 bankFirst=true partial=true replay=true spent=false frozenDenied=true rollback=true twoConcurrentOnePayout=true");
  }
 }
}
