package me.copimine.fabric.anticheat.grimmixin;
import net.fabricmc.loader.api.FabricLoader;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.objectweb.asm.tree.ClassNode;
import java.util.List;
import java.util.Set;

/** Exact known integration only. Third-party updates require a new native conversion regression. */
public final class GrimNativeConversionPlugin implements IMixinConfigPlugin {
    private static boolean version(String id,String expected) {
        return FabricLoader.getInstance().getModContainer(id).map(m->m.getMetadata().getVersion().getFriendlyString().equals(expected)).orElse(false);
    }
    public void onLoad(String p) {}
    public String getRefMapperConfig() {return null;}
    public boolean shouldApplyMixin(String t,String m) {
        boolean enabled=version("minecraft","26.4") && version("grimac","2.3.76-6fa07ea") && version("packetevents","2.15.2+15c3cc2-SNAPSHOT");
        if(FabricLoader.getInstance().isModLoaded("grimac") && !enabled) System.err.println("COPIMINE_GRIM_NATIVE_REGISTRY_UNSUPPORTED_VERSION");
        return enabled;
    }
    public void acceptTargets(Set<String> mine,Set<String> other) {}
    public List<String> getMixins(){return null;}
    public void preApply(String t,ClassNode n,String m,IMixinInfo i){}
    public void postApply(String t,ClassNode n,String m,IMixinInfo i){}
}