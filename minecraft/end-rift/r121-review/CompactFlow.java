package me.copimine.fabric.event;

/** Owner-selected December compact route. Never remap/pretend a VI completion or award. */
public final class CompactFlow {
 private CompactFlow(){}
 // Final room is an authored exit beyond the walls, NOT an arena. Both manifests must
 // describe this exact small/large pair. Receipts, block mask and victory checks stay native.
 static ArenaConfig checkedArena, correspondingOuter;static long checkedGeneration=Long.MIN_VALUE;
 public static ArenaConfig mappedExit(ArenaConfig arena){
    if(arena==null||RiftService.get().state()==null)return null;long g=RiftService.get().state().generation;
    if(g!=checkedGeneration||!arena.equals(checkedArena)){
      checkedGeneration=g;checkedArena=arena;correspondingOuter=null;
      try{if(CompactArena41.exact(arena)){correspondingOuter=CompactArena41.exit(RiftService.get().dir(),arena);return correspondingOuter;}var p=ArenaPhaseBridge.load(RiftService.get().dir().resolve("arena-phase-bridge"),arena);
        if(p!=null&&arena.equals(p.inner()))correspondingOuter=p.outer();
      }catch(java.io.IOException|RuntimeException bad){return null;}
    }
    return correspondingOuter;
 }
 public static int next(int current){return current==5?7:current+1;}
 public static boolean allowed(LastSealController.Family f){return f==LastSealController.Family.GRAB_THROW || f==LastSealController.Family.RING_WAVES;}
 public static boolean closedVI(RiftService s){return s.state()!=null && s.state().wave==6;}
}
