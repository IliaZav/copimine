package qa.copimine.r104.upper;
import java.util.regex.*;import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.AABB;import net.minecraft.world.entity.LivingEntity;import net.minecraft.core.registries.BuiltInRegistries;import me.copimine.fabric.event.RiftService;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** QA only; reports genuine refusal and optional footprint. Does not cancel, substitute or change any action. */
@Mixin(RiftService.class)abstract class PracticeRecoveryTrace{
 @Inject(method="recovery",at=@At("HEAD"))private void r104i$diagnostic(String message,CallbackInfo cb){var r=(RiftService)(Object)this;
 var stack=StackWalker.getInstance().walk(x->x.map(s->s.getClassName()+"."+s.getMethodName()).filter(n->n.contains("copimine")).limit(10).reduce("",(a,b)->a+" | "+b));System.out.println("R104I_REAL_GUARD phase="+r.phase()+" message="+message+" stack="+stack);
 try{var mat=Pattern.compile("(-?20[0-9]{2})\\D{1,8}(-?[0-9]{1,3})\\D{1,8}(-?20[0-9]{2})").matcher(message);if(!mat.find()||r.bossWorld()==null)return;var w=r.bossWorld();var p=new BlockPos(Integer.parseInt(mat.group(1)),Integer.parseInt(mat.group(2)),Integer.parseInt(mat.group(3)));var hit=w.getEntitiesOfClass(LivingEntity.class,new AABB(p));System.out.println("R104I_REAL_GUARD_CELL at="+p+" actual="+w.getBlockState(p)+" residentTypes="+hit.stream().map(e->BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())+":activeBoss="+(e==r.bossMob())).toList());}catch(RuntimeException ignored){}
 }
}
