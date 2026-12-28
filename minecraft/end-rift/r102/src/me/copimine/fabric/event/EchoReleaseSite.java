package me.copimine.fabric.event;

import net.minecraft.core.BlockPos;

/** Project a knocked-back Echo into the playable circle before the normal signed site search.
 * Preserve the stored corpse, owner, age and actor. The original validator alone may accept a spawn.
 */
public final class EchoReleaseSite {
    public static BlockPos seed(BlockPos corpse,RiftService service){
        return corpse==null?null:project(corpse,service.arena());
    }
    static BlockPos project(BlockPos p,ArenaConfig arena){
        double x=p.getX()+.5-arena.x(),z=p.getZ()+.5-arena.z(),r=Math.hypot(x,z);
        double margin=Math.max(1,arena.radius()-3.5);
        if(r<=margin&&Math.abs(p.getY()-arena.y())<=1)return p;
        double scale=r<=margin?1:margin/r;
        return BlockPos.containing(arena.x()+x*scale,arena.y(),arena.z()+z*scale);
    }
}
