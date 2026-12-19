import com.mojang.blaze3d.pipeline.GlslCompiler;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.device.*;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import java.io.UncheckedIOException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipFile;

/** Original 26.4 GlslCompiler -> genuine SPIR-V, including Vulkan input attachments. */
public class MojangPortalOitCompile {
    static String read(ZipFile jar, String key) {
        try(var stream=jar.getInputStream(Objects.requireNonNull(jar.getEntry(key),key))){
            return new String(stream.readAllBytes(),StandardCharsets.UTF_8);
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    public static void main(String[] args) throws Exception {
        try(var mod=new ZipFile(args[0]); var game=new ZipFile(args[1])) {
            ShaderSource source=new ShaderSource(){
                final Map<Identifier,CachedIncludeSource> includes=new HashMap<>();
                public String getShader(Identifier id, ShaderType type){
                    return read(mod,"assets/"+id.getNamespace()+"/shaders/"+id.getPath()+type.getExtension());
                }
                public CachedIncludeSource getInclude(Identifier id){
                    return includes.computeIfAbsent(id,k->CachedIncludeSource.create(k,read(game,
                        "assets/"+k.getNamespace()+"/shaders/include/"+k.getPath())));
                }
                public void close(){includes.values().forEach(CachedIncludeSource::close);}
            };
            var id=Identifier.fromNamespaceAndPath("copimineclient","core/wave3_portal");
            var device=new DeviceInfo("local-test","Mesa","shader-only",true,"Vulkan",1,null,
                 new DeviceFeatures(false,false,true,false,false,false,false,false,false),Set.of(),
                 new HintsAndWorkarounds(false,false,false,false),DeviceType.CPU);
            try(source;var compiler=new GlslCompiler()){
                for(var phase:List.of("direct","depth_bounds","transmittance","accumulate")){
                    var flags=switch(phase){
                        case "direct" -> Set.<String>of();
                        case "depth_bounds" -> Set.of("OIT","OIT_ALPHA_ONLY","OIT_DEPTH_BOUNDS");
                        case "transmittance" -> Set.of("OIT","OIT_ALPHA_ONLY","OIT_TRANSMITTANCE");
                        default -> Set.of("OIT","OIT_ACCUMULATE");
                    };
                    var values=phase.equals("direct")?Map.<String,String>of():Map.of(
                            "OIT_NUMBER_OF_DEPTH_BINS","8","OIT_TRANSMITTANCE_TARGET_COUNT","2");
                    for(var stage:ShaderType.values()){
                        var module=compiler.compileToSpv(id.toString(),source.getShader(id,stage),stage,
                                new ShaderDefines(values,flags),source,device);
                        if(module.remaining()<64)throw new AssertionError("SPIR-V truncated");
                        System.out.printf("WAVE3_MOJANG_SPIRV_PASS %s %s bytes=%d%n",phase,stage,module.remaining());
                        org.lwjgl.system.MemoryUtil.memFree(module);
                    }
                }
            }
        }
    }
}
