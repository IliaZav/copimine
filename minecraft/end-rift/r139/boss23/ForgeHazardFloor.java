package me.copimine.fabric.event;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
/** Published refuges remain authoritative. Never base a NEW escape path on a temporary kiln
 * block whose own subsystem will remove it, or let an old flood front cover a newer refuge. */
public final class ForgeHazardFloor {
 public static int stable(int sample,ServerLevel w,double x,double z){
  if(sample==Integer.MIN_VALUE||CalderaLakes.world!=w||CalderaLakes.owned.isEmpty())return sample;
  var foot=BlockPos.containing(x,sample/16.,z);
  for(int dy=-1;dy<=1;dy++)if(CalderaLakes.claimed(w,foot.offset(0,dy,0)))return Integer.MIN_VALUE;
  return sample;
 }
 public static BlockPos current(BlockPos desired){
  if(desired==null)return null;
  var p=CalderaDuel.plan; if(p==null)return null;
  var g=p.grid();int i=g.at(desired.getX(),desired.getZ());
  return i>=0&&p.legal().get(i)&&!p.safe().get(i)&&!g.underCore(i)&&g.floor()[i]==16*desired.getY()?desired:null;
 }
}