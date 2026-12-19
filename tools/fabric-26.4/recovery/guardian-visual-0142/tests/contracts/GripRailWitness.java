import java.lang.reflect.*;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;
public final class GripRailWitness {
    public static void main(String[] args)throws Exception{
        var loader=new Knot(EnvType.CLIENT).init(args);
        var renderer=Class.forName("me.copimine.client.SealSceneGripRenderer",true,loader);
        var vec=Class.forName("net.minecraft.world.phys.Vec3",true,loader);
        var fcls=Class.forName("me.copimine.fabric.SealSceneFrame",true,loader);
        var ctor=fcls.getConstructor(long.class,long.class,long.class,int.class,long.class,int.class,boolean.class,
          double.class,double.class,double.class,double.class,double.class,int.class,double.class,double.class,double.class,
          double.class,double.class,double.class,double.class,boolean.class,int.class);
        Object f=ctor.newInstance(4L,421L,1000L,132,0x9dabf04135L,0,false,.5,68d,3.8,21d,85d,8,.5,68d,3.8,83d,.5,68d,3.8,false,0);
        var sample=renderer.getDeclaredMethod("sample",fcls,double.class);
        sample.setAccessible(true);
        var at=sample.invoke(null,f,132d);
        var ffeet=at.getClass().getDeclaredField("feet");ffeet.setAccessible(true);
        var fpose=at.getClass().getDeclaredField("pose");fpose.setAccessible(true);
        var rails=renderer.getDeclaredMethod("rails",fcls,double.class,vec,float.class,fpose.getType());rails.setAccessible(true);
        var list=(List<?>)rails.invoke(null,f,132d,ffeet.get(at),0f,fpose.get(at));
        if(list.size()!=6)throw new AssertionError("rails="+list.size());
        for(var item:list){
            var klass=item.getClass();
            Object[] q=new Object[6];
            for(int i=0;i<6;i++){
                var m=klass.getDeclaredMethod(List.of("root","handleA","handleB","end","width","phase").get(i));
                m.setAccessible(true);q[i]=m.invoke(item);
            }
            System.out.printf(java.util.Locale.ROOT,"RAIL|%s|%s|%s|%s|%.17g|%.17g%n",q);
        }
    }
}
