package me.copimine.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** State/layout for the seven plates. Cosmetic fracture clocks never advance armour or health. */
final class RamHudLayout {
    static final int PLATES=7, WIDTH=148, HEIGHT=42, ATLAS_WIDTH=256, ATLAS_HEIGHT=192;
    static final int PLATE_X=11, PLATE_Y=16, PLATE_W=18, PLATE_H=16;
    static final int HP_U=0, HP_V=85, HP_X=13, HP_Y=34, HP_W=122, HP_H=5;
    static final int SOCKET=92, INTACT=108, CRACK=124, SHED=140, DUST=156;
    static final int STATIC=-1;
    private static final long CRACK_NS=95_000_000L, SHED_NS=220_000_000L, DUST_NS=390_000_000L;

    enum Plate { SOCKET, INTACT, CRACK, SHED, DUST }
    record View(long generation,long serverTick,int broken,float health,List<Long> fractureStarts) {
        boolean exposed(){return broken==PLATES;}
        boolean hasHealth(){return exposed() && Float.isFinite(health);}
        int hpPixels(){return hasHealth()?Math.round(HP_W*health):0;}
        String hpText(){
            if(!hasHealth())return "—";
            if(health>0&&health<.01f)return "<1%";
            return (int)Math.floor(100*health)+"%";
        }
        Plate plate(int index,long now){
            if(index<0||index>=PLATES)throw new IndexOutOfBoundsException(index);
            if(index>=broken)return Plate.INTACT;
            long start=fractureStarts.get(index);
            if(start==STATIC)return Plate.SOCKET;
            long age=now-start;
            if(age<0||age>=DUST_NS)return Plate.SOCKET;
            if(age<CRACK_NS)return Plate.CRACK;
            return age<SHED_NS?Plate.SHED:Plate.DUST;
        }
    }

    /** Null denotes missing/inconsistent data; never guess seven plates or a full boss HP. */
    static View observe(View previous,long generation,long tick,int removed,int total,float hp,long now){
        if(generation==0 || total!=PLATES || removed<0 || removed>PLATES)return null;
        if(previous!=null && previous.generation()==generation && tick<previous.serverTick())return previous;
        float health=Float.isFinite(hp)?Math.clamp(hp,0,1):Float.NaN;
        var times=new ArrayList<>(Collections.nCopies(PLATES,(long)STATIC));
        if(previous!=null && previous.generation()==generation && removed>=previous.broken()){
            for(int i=0;i<previous.broken();i++)times.set(i,previous.fractureStarts().get(i));
            for(int i=previous.broken();i<removed;i++)times.set(i,now);
        }
        return new View(generation,tick,removed,health,List.copyOf(times));
    }
    static int centeredX(int screenWidth){return (screenWidth-WIDTH)/2;}
    private RamHudLayout(){}
}
