package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;import java.io.*;
public final class OfferingJournalTest {
 static int n;
 static void ok(boolean b){if(!b)throw new AssertionError("case "+n);n++;}
 public static void main(String[] args)throws Exception{
  var root=Path.of(args[0]);Files.createDirectories(root);var random=new Random(137140);
  for(int seats=1;seats<=10;seats++){
   UUID key=UUID.randomUUID();var b=new OfferingJournal(root,key);
   int[] expected={0,0,0,0};
   for(int t=0;t<1100&&!b.full();t++){
    int k=random.nextInt(4),avail=random.nextInt(65);int want=Math.min(OfferingJournal.COST[k]-expected[k],avail);
    ok(b.take(k,avail)==want);ok(b.take(k,-2)==0);
    if(want==0)continue;
    var q=new OfferingJournal.Pending(UUID.randomUUID(),UUID.randomUUID(),k,want);b.prepare(q);
    var reload=new OfferingJournal(root,key);ok(reload.pending.equals(q));ok(reload.take(k,64)==0);
    boolean paid=t%5!=0;reload.finish(paid);if(paid)expected[k]+=want;reload.finish(true);b=new OfferingJournal(root,key);
    ok(Arrays.equals(expected,b.got));ok(b.pending==null);
   }
   ok(b.full()&&b.phase==1&&Arrays.equals(b.got,new int[]{64,16,100,32}));ok(b.take(0,64)==0);b.activate();b.activate();
   var next=new OfferingJournal(root,key);ok(next.phase==2&&next.full());ok(new OfferingJournal(root,UUID.randomUUID()).phase==0);
   Files.writeString(next.file,"schema=1\nkey="+key+"\nphase=2\ngot0=64\ngot1=16\ngot2=10\ngot3=32\n");
   try{new OfferingJournal(root,key);throw new AssertionError("corrupt charged record accepted");}catch(IOException good){ok(true);}
  }
  System.out.println("OFFER_JOURNAL_PASS checks="+n+" seats1to10 totalCostInvariant=true replay=true corruptRefused=true");
 }
}
