import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;

public final class KnotLoadContract {
    public static void main(String[] args) throws Exception {
        var env = EnvType.valueOf(args[0]);
        ClassLoader target = new Knot(env).init(Arrays.copyOfRange(args, 1, args.length));
        if (env == EnvType.SERVER) {
            Class<?> type = Class.forName("me.copimine.fabric.event.WaveSevenWardenCombat",false,target);
            var fields= Arrays.stream(type.getDeclaredFields()).map(f->f.getName()).toList();
            check(fields.stream().anyMatch(it->it.contains("cm0149$frontId")), "native FRONT mixin fields not applied");
            check(fields.stream().anyMatch(it->it.contains("cm0149$contact")), "native FRONT contact guard not applied");
        } else {
            for (String id : new String[]{"WaveSevenTrialMesh","NativeRenderers$EchoRenderer","NativeRenderers$EchoRenderer$1"}) {
                Class<?> type = Class.forName("me.copimine.client."+id,false,target);
                var handlers = Arrays.stream(type.getDeclaredMethods()).map(m->m.getName()).filter(m->m.contains("cm0149")).toList();
                check(!handlers.isEmpty(), "client mixin not applied: "+id);
                System.out.println("W7_KNOT_CLIENT_TRANSFORM "+id+" "+handlers);
            }
            checkRealSample(target);
        }
        System.out.println("W7_KNOT_TRANSFORM PASS "+env);
    }
    private static void checkRealSample(ClassLoader target) throws Exception {
        Class<?> frameType = target.loadClass("me.copimine.fabric.WaveSevenCastFrame");
        Class<?> castType = target.loadClass(frameType.getName()+"$Cast");
        Class<?> traceType = target.loadClass(frameType.getName()+"$Trace");
        Object signed = traceType.getConstructor(double.class,double.class,double.class,double.class,double.class,double.class,
                float.class,float.class).newInstance(0d,64d,0d,10d,64d,0d,.4523f,.14f);
        Object cast = castType.getConstructor(long.class,int.class,byte.class,byte.class,int.class,int.class,List.class)
                .newInstance(1L,5,(byte)21,(byte)0,16,30,List.of(signed));
        Object frame = frameType.getConstructor(long.class,long.class,long.class,byte.class,byte.class,String.class,List.class,List.class)
                .newInstance(1L,1L,1L,(byte)0,(byte)1,"minecraft:overworld",List.of(cast),List.of());
        Class<?> mesh = target.loadClass("me.copimine.client.WaveSevenTrialMesh");
        Class<?> cameraType = target.loadClass(mesh.getName()+"$P");
        var cameraConstructor=cameraType.getDeclaredConstructor(double.class,double.class,double.class);
        cameraConstructor.setAccessible(true);
        var camera=cameraConstructor.newInstance(5d,65d,0d);
        var sample=mesh.getDeclaredMethod("sample",frameType,double.class,boolean.class,cameraType,IntFunction.class);
        sample.setAccessible(true);
        var faces=(List<?>)sample.invoke(null,frame,0d,true,camera,(IntFunction<Object>)id->null);
        check(faces.size()>3 && faces.size()<=950,"actual client mesh result empty/over budget");
        Class<?> face = target.loadClass(mesh.getName()+"$Face");
        var rgba = face.getMethod("rgba"); rgba.setAccessible(true);
        int color=rgba.getReturnType()==int.class ? (int)rgba.invoke(faces.getLast()) : 0;
        check((color & 0xFFFFFF)==0x75999D,"mesh did not finish in actual Warden boundary cue");
        System.out.println("W7_KNOT_CLIENT_SAMPLE PASS actualTransformedFaces="+faces.size());
    }

    private static void check(boolean passed,String why) { if(!passed) throw new AssertionError(why); }
}
