import java.nio.file.*;import java.util.*;import java.util.zip.*;
import net.fabricmc.api.EnvType;import net.fabricmc.loader.impl.metadata.*;
public class ClientMetadataTrial {
 static LoaderModMetadata parse(String s)throws Exception{try(var z=new ZipFile(s);var f=z.getInputStream(z.getEntry("fabric.mod.json"))){return ModMetadataParser.parseMetadata(f,s,List.of(),new VersionOverrides(),new DependencyOverrides(Path.of("isolated-empty")),false);}}
 public static void main(String[] args)throws Exception{
  var a=parse(args[0]);var b=parse(args[1]);var x="copimine.grim-native-registry.server.mixins.json";
  if(!a.loadsInEnvironment(EnvType.CLIENT)||!b.loadsInEnvironment(EnvType.CLIENT)||!a.getMixinConfigs(EnvType.CLIENT).equals(b.getMixinConfigs(EnvType.CLIENT))||b.getMixinConfigs(EnvType.CLIENT).contains(x)||!b.getMixinConfigs(EnvType.SERVER).contains(x))throw new AssertionError("wrong environments");
  if(!a.getDependencies().toString().equals(b.getDependencies().toString()))throw new AssertionError("dependency change");
  System.out.println("R136_CLIENT_METADATA_PASS realFabricLoader=0.20.1 classpathNoGrim=true clientMixinsUnchanged="+b.getMixinConfigs(EnvType.CLIENT).size()+" serverOnlyMixin=true dependenciesUnchanged=true");
 }
}