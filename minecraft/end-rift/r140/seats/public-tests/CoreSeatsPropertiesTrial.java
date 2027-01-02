package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.core.BlockPos;

/** No world, player, signed admissions or server connection required. */
public final class CoreSeatsPropertiesTrial {
    static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
    static Properties config(){
        var x=new Properties();
        x.setProperty("enabled","true");x.setProperty("players","2");
        x.setProperty("coreSeats.schema","1");x.setProperty("coreSeats.world","minecraft:overworld");
        x.setProperty("coreSeats.altar","0,64,0");x.setProperty("coreSeats.count","2");
        x.setProperty("coreSeats.0","-6,64,0");x.setProperty("coreSeats.1","6,64,0");
        x.setProperty("coreSeats.key","6abbc5c7-08fc-4cd7-96bb-b1739cc2d9e5");
        x.setProperty("coreSeats.used","false");return x;
    }
    static void rejects(String k,String v)throws Exception{
        var x=config();x.setProperty(k,v);
        boolean rejected=false;try{CoreSeats.decode(x);}catch(IllegalArgumentException|java.io.IOException e){rejected=true;}
        ok(rejected,"accepted "+k+"="+v);
    }
    public static void main(String[] args)throws Exception{
        var legacy=new Properties();legacy.setProperty("enabled","true");legacy.setProperty("players","64");
        ok(CoreSeats.decode(legacy)==null,"legacy overwritten");
        var p=config();var data=CoreSeats.decode(p);
        ok(data.seats().equals(List.of(new BlockPos(-6,64,0),new BlockPos(6,64,0)))&&!data.used(),"stable seat identity");
        p.setProperty("coreSeats.used","true");
        ok(CoreSeats.decode(p).used()&&CoreSeats.decode(p).setupKey().equals(data.setupKey()),"paid snapshot changed key");
        rejects("players","11");rejects("coreSeats.count","11");rejects("coreSeats.count","0");
        rejects("coreSeats.schema","2");rejects("coreSeats.key","wrong");rejects("coreSeats.used","wrong");
        rejects("coreSeats.0","6,64,0");rejects("coreSeats.0","5,64,0");
        rejects("coreSeats.0","9,64,0");rejects("coreSeats.0","-6,67,0");
        rejects("coreSeats.0","∞,64,0");
        System.out.println("CORE_SEATS_PROPERTIES_PASS legacy count identity paid malformed duplicates outside height");
    }
}
