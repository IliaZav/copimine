package me.copimine.r140qa.util;
import net.minecraft.server.level.ServerPlayer;
import me.copimine.fabric.event.RiftService;
import ac.grim.grimac.utils.data.VelocityData;
public class Observe {
 public static boolean lab(){return Boolean.getBoolean("copimine.test.r137");}
 public static Object field(Object o,String n){try{var f=(o instanceof Class<?> c?c:o.getClass()).getDeclaredField(n);f.setAccessible(true);return f.get(o instanceof Class?null:o);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
 public static void force(String src,ServerPlayer p,Object cast){if(lab()&&p!=null)System.out.println("QA_FORCE src="+src+" epoch="+System.currentTimeMillis()+" tick="+RiftService.get().bossTick()+" vec="+p.getDeltaMovement()+" pos="+p.position()+" nativeUse="+p.isUsingItem()+" held="+(cast==null?"?":field(cast,"held")));}
 public static String kb(VelocityData v){return v==null?"none":v.transaction+":"+v.vector;}
}
