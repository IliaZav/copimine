package me.copimine.fabric.event;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.StandardOpenOption.*;

/** One small journal per setup. A PREPARE is resolved only by a marker stored with the player's actual inventory. */
final class OfferingJournal {
 static final int[] COST={64,16,100,32};
 static final int TICKS=60;
 final Path file; final UUID key;
 final int[] got=new int[4];
 int phase; // 0=collecting, 1=animating, 2=charged
 Pending pending;
 record Pending(UUID player,UUID tx,int kind,int amount){
   String marker(boolean paid){return "copimine.offering."+(paid?"paid.":"pre.")+tx;}
 }
 OfferingJournal(Path dir,UUID key)throws IOException{
  this.key=key;Files.createDirectories(dir);file=dir.resolve(key+".properties");
  if(Files.exists(file,LinkOption.NOFOLLOW_LINKS))read();
 }
 private void read()throws IOException{
  if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>4096)throw new IOException("invalid offering journal");
  var p=new Properties();try(var in=Files.newInputStream(file)){p.load(in);}
  try{
   if(!key.toString().equals(p.getProperty("key"))||!"1".equals(p.getProperty("schema")))throw new IllegalArgumentException();
   phase=Integer.parseInt(p.getProperty("phase"));
   for(int i=0;i<4;i++){got[i]=Integer.parseInt(p.getProperty("got"+i));if(got[i]<0||got[i]>COST[i])throw new IllegalArgumentException();}
   if(phase<0||phase>2||(phase>0)!=full())throw new IllegalArgumentException();
   if(p.containsKey("tx")){
    pending=new Pending(UUID.fromString(p.getProperty("player")),UUID.fromString(p.getProperty("tx")),Integer.parseInt(p.getProperty("kind")),Integer.parseInt(p.getProperty("amount")));
    if(phase!=0||pending.amount<=0||pending.amount>free(pending.kind))throw new IllegalArgumentException();
   }
  }catch(RuntimeException e){throw new IOException("invalid offering values",e);}
 }
 boolean full(){return Arrays.equals(got,COST);}
 int free(int k){return k>=0&&k<4?COST[k]-got[k]:0;}
 int take(int k,int available){return pending==null&&phase==0?Math.max(0,Math.min(free(k),available)):0;}
 void prepare(Pending q)throws IOException{
  if(q.amount<=0||q.amount!=take(q.kind,q.amount))throw new IOException("invalid offering receipt");pending=q;
  try{store();}catch(IOException e){pending=null;throw e;}
 }
 void finish(boolean paid)throws IOException{
  Pending q=pending;if(q==null)return;
  int old=phase;if(paid){got[q.kind]+=q.amount;if(full())phase=1;}pending=null;
  try{store();}catch(IOException e){pending=q;phase=old;if(paid)got[q.kind]-=q.amount;throw e;}
 }
 void activate()throws IOException{if(phase!=1)return;phase=2;try{store();}catch(IOException e){phase=1;throw e;}}
 void store()throws IOException{
  Properties p=new Properties();p.setProperty("schema","1");p.setProperty("key",key.toString());p.setProperty("phase",""+phase);
  for(int i=0;i<4;i++)p.setProperty("got"+i,""+got[i]);
  if(pending!=null){p.setProperty("tx",pending.tx.toString());p.setProperty("player",pending.player.toString());p.setProperty("kind",""+pending.kind);p.setProperty("amount",""+pending.amount);}
  Path tmp=Files.createTempFile(file.getParent(),".offer-", ".tmp");
  try{try(var out=Files.newOutputStream(tmp)){p.store(out,null);}try(var c=FileChannel.open(tmp,WRITE)){c.force(true);}
   Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   // Directory fsync on Unix; Windows cannot open directories as FileChannels.
   try(var c=FileChannel.open(file.getParent(),READ)){c.force(true);}catch(IOException|UnsupportedOperationException ignored){}
  }finally{Files.deleteIfExists(tmp);}
 }
}
