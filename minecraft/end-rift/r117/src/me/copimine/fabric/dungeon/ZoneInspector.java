package me.copimine.fabric.dungeon;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
/** Server-authorized, bounded read-only overview of loaded cells. Never force-loads or reads container inventory. */
final class ZoneInspector {
 static StudioFrame.Inspect snapshot(ServerLevel w,DungeonLayout.Area a,DungeonProgression p)throws java.io.IOException{
    if((PolygonZones.reserved(a)&&!PolygonZones.valid(a))||!a.dimension().equals(DungeonProgression.dim(w)))DungeonPlanStore.bad("Сохранённый контур в другом мире или устарел");
    var binding=PolygonZones.binding(a.key());var b=a.box();
    // The following shape is a temporary inspection mesh, never persisted as a polygon.
    var shape=PolygonZones.reserved(a)?binding.shape():rectangularPreview(a);long volume=(long)b.sizeX()*(b.sizeY()+1)*b.sizeZ();
    int step=volume<=16000?1:Math.max(2,(int)Math.ceil(Math.cbrt(volume/3600.0)));
    var blocks=new ArrayList<StudioFrame.InspectBlock>();boolean truncated=step>1;
    search:for(int y=b.minY()-1;y<=b.maxY();y+=step)for(int x=b.minX();x<=b.maxX();x+=step)for(int z=b.minZ();z<=b.maxZ();z+=step){
      var pos=new BlockPos(x,y,z);if(!PolygonZones.contains(a,pos)&&!PolygonZones.contains(a,pos.above()))continue;
      if(!w.isInWorldBounds(pos)||!w.hasChunkAt(pos)){truncated=true;continue;}var state=w.getBlockState(pos);if(state.isAir())continue;
      if(step==1){boolean exposed=false;for(var d:Direction.values()){var near=pos.relative(d);if(!PolygonZones.contains(a,near)||w.hasChunkAt(near)&&w.getBlockState(near).getCollisionShape(w,near).isEmpty()){exposed=true;break;}}if(!exposed)continue;}
      blocks.add(new StudioFrame.InspectBlock(x,y,z,Block.getId(state),state.getMapColor(w,pos).col));if(blocks.size()>=1024){truncated=true;break search;}
    }
    var markers=new LinkedHashMap<String,StudioFrame.InspectMark>();int loaded=0,total=0;
    for(int cx=b.minX()>>4;cx<=b.maxX()>>4;cx++)for(int cz=b.minZ()>>4;cz<=b.maxZ()>>4;cz++){
       total++;var c=w.getChunkSource().getChunkNow(cx,cz);if(c==null)continue;loaded++;
       for(var e:c.getBlockEntities().entrySet())if(PolygonZones.contains(a,e.getKey())&&(e.getValue() instanceof ChestBlockEntity||e.getValue() instanceof BarrelBlockEntity)){
         var pos=e.getKey();String icon=e.getValue() instanceof BarrelBlockEntity?"minecraft:barrel":"minecraft:chest";put(markers,new StudioFrame.InspectMark("CHEST",icon.endsWith("barrel")?"Бочка":"Сундук",pos.getX(),pos.getY(),pos.getZ(),icon));}
    }
    var layout=DungeonProgression.editor.copimineProgressionLayout();
    for(var q:layout.all()){
       if(!q.dimension().equals(a.dimension())||q.key().equals(a.key())||!q.box().intersects(b)||!Set.of(DungeonLayout.Kind.GATE,DungeonLayout.Kind.SPAWN,DungeonLayout.Kind.TRIGGER,DungeonLayout.Kind.EXIT).contains(q.kind()))continue;
       if(q.box().volume()>16384)continue;BlockPos at=null;
       for(var pos:DungeonProgression.grid(q.box()))if(PolygonZones.contains(a,pos)&&PolygonZones.contains(q,pos)){at=pos.immutable();break;}
       if(at==null)continue;String kind=q.kind().name(),icon=switch(q.kind()){case GATE->"minecraft:iron_bars";case SPAWN->"minecraft:spawner";case TRIGGER->"minecraft:light_weighted_pressure_plate";default->"minecraft:oak_door";};
       put(markers,new StudioFrame.InspectMark(kind,q.name(),at.getX(),at.getY(),at.getZ(),icon));
    }
    for(var plan:p.drafts.values()){
       var room=layout.find(DungeonLayout.Kind.ROOM,plan.room());if(room==null||!room.dimension().equals(a.dimension())||!room.box().intersects(b))continue;
       if(plan.reward()!=null){var r=plan.reward();var pos=new BlockPos(r.x(),r.y(),r.z());if(PolygonZones.contains(a,pos))put(markers,new StudioFrame.InspectMark("REWARD",plan.id(),r.x(),r.y(),r.z(),"minecraft:golden_apple"));}
       // Only the native configured spawn points of related rooms. Does not spawn entities or roll loot.
       for(var mark:p.studioMarks(plan,layout,w)){var pos=new BlockPos(mark.x(),mark.y(),mark.z());if(PolygonZones.contains(a,pos))put(markers,new StudioFrame.InspectMark("MOB",mark.mob(),mark.x(),mark.y(),mark.z(),"minecraft:zombie_head"));}
    }
    return new StudioFrame.Inspect(a.key(),shape,List.copyOf(blocks),List.copyOf(markers.values()),step,truncated||loaded!=total||markers.size()>=128,loaded,total);
 }
 static PolygonZones.Group rectangularPreview(DungeonLayout.Area a){
    var b=a.box();int x=b.minX(),z=b.minZ(),X=b.maxX()+1,Z=b.maxZ()+1,y=b.minY();
    var corners=List.of(new PolygonZones.Flag(x,y,z,"UP"),new PolygonZones.Flag(X,y,z,"UP"),new PolygonZones.Flag(X,y,Z,"UP"),new PolygonZones.Flag(x,y,Z,"UP"));
    return new PolygonZones.Group("preview_rect",a.dimension(),List.of(new PolygonZones.Layer(corners,b.minY(),b.maxY())),"JADE");
 }
 private static void put(Map<String,StudioFrame.InspectMark> result,StudioFrame.InspectMark m){
   if(result.size()<128)result.putIfAbsent(m.kind()+":"+m.x()+":"+m.y()+":"+m.z()+":"+m.label(),m);
 }
}
