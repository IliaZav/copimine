package me.copimine.fabric.event;
import java.io.*;import java.util.*;
/** Reservation ledger for COPIES only. An unfinished use across a hard stop can never refund itself twice. */
final class EchoPouch {
 static final int WIDTH=37; // 36 real inventory slots + off-hand (selected main hand is already in the 36)
 final int[] spent=new int[WIDTH];final Map<String,Long> cooldowns=new HashMap<>();
 long nextUse,restAt;int restHearts;
 boolean reserve(int i,int quantity){if(i<0||i>=WIDTH||quantity<=0||spent[i]>=127||spent[i]>=quantity)return false;spent[i]++;return true;}
 void release(int i){if(i>=0&&i<WIDTH&&spent[i]>0)spent[i]--;}
 void write(DataOutputStream out)throws IOException{
  for(int n:spent){if(n<0||n>127)throw new IOException("invalid virtual use");out.writeByte(n);}
  out.writeLong(nextUse);out.writeLong(restAt);out.writeByte(restHearts);
  if(cooldowns.size()>64)throw new IOException("too many duel cooldowns");out.writeByte(cooldowns.size());
  for(var k:new TreeSet<>(cooldowns.keySet())){if(!k.matches("[a-z0-9_]{1,72}"))throw new IOException("invalid duel key");out.writeUTF(k);out.writeLong(cooldowns.get(k));}
 }
 static EchoPouch read(DataInputStream in)throws IOException{var v=new EchoPouch();
  for(int i=0;i<WIDTH;i++)if((v.spent[i]=in.readUnsignedByte())>127)throw new IOException("invalid use count");
  v.nextUse=in.readLong();v.restAt=in.readLong();v.restHearts=in.readUnsignedByte();if(v.nextUse<0||v.restAt<0||v.restHearts>8)throw new IOException("invalid duel state");
  int n=in.readUnsignedByte();if(n>64)throw new IOException("too many cooldowns");for(int i=0;i<n;i++){String k=in.readUTF();long until=in.readLong();if(!k.matches("[a-z0-9_]{1,72}")||until<0||v.cooldowns.put(k,until)!=null)throw new IOException("invalid cooldown");}return v;}
}
