import java.lang.reflect.*;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;

/** Initializes Fabric's real CLIENT transform, does not call GameProvider.launch nor open a Minecraft window. */
public final class ArenaRiftWireCheck {
    public static void main(String[] args)throws Exception {
        var knot=new Knot(EnvType.CLIENT);
        var loader=knot.init(args);
        Class<?> renderer=Class.forName("me.copimine.client.SealSceneRenderer",false,loader);
        var redirected=Arrays.stream(renderer.getDeclaredMethods()).filter(m->m.getName().contains("ceilingRift")).toList();
        if(redirected.size()!=1)throw new AssertionError("Expected exactly one transformed ceiling call, got: "+redirected);
        var injected=redirected.getFirst();injected.setAccessible(true);
        var sinkType=Class.forName("me.copimine.client.SealSceneMesh$Sink",false,loader);
        AtomicInteger faces=new AtomicInteger();
        Object sink=Proxy.newProxyInstance(loader,new Class<?>[]{sinkType},(p,m,a)->{faces.incrementAndGet();return null;});
        injected.invoke(null,sink,0x77ddacbL,0d,0d,84d,32d,18d,21d,false,0,0d,2);
        if(faces.get()<10)throw new AssertionError("The game-transformed shoot returned no textured forewarning seam: "+faces.get());
        System.out.println("ARENA_IV_FABRIC_CLIENT_REDIRECT_PASS exactRedirect=1 earlyFaces="+faces.get()+" noGpu=true");
    }
}
