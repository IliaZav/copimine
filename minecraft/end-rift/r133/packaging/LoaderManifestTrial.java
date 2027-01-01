import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.metadata.*;

/** Offline check against the actual 0.20.1 parser. Never launches Minecraft. */
public class LoaderManifestTrial {
    static final Set<String> MERGED = Set.of("copimine_bone_hud","copimine_iv_audio","copimine_echo_cover","copimine_wave_echo_eyes","copimine_dungeon_progression");
    static final VersionOverrides versions = new VersionOverrides();
    static final DependencyOverrides deps = new DependencyOverrides(Path.of("empty-test-config"));
    static LoaderModMetadata parse(InputStream in,String name) throws Exception {
        return ModMetadataParser.parseMetadata(in,name,List.of(),versions,deps,false);
    }
    static void same(Object a,Object b,String label) {
        if(!Objects.equals(a,b)) throw new AssertionError(label+": "+a+" != "+b);
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=2) throw new IllegalArgumentException("source.jar candidate.jar");
        try(ZipFile src=new ZipFile(args[0]);ZipFile dest=new ZipFile(args[1])) {
            LoaderModMetadata before=parse(src.getInputStream(src.getEntry("fabric.mod.json")),args[0]);
            LoaderModMetadata after=parse(dest.getInputStream(dest.getEntry("fabric.mod.json")),args[1]);
            ArrayList<LoaderModMetadata> all=new ArrayList<>(List.of(before));
            for(var item:before.getJars()) {
                try(ZipInputStream zip=new ZipInputStream(src.getInputStream(src.getEntry(item.getFile())))) {
                    for(ZipEntry e;(e=zip.getNextEntry())!=null;) if(e.getName().equals("fabric.mod.json")){
                        var m=parse(new ByteArrayInputStream(zip.readAllBytes()),item.getFile());
                        if(MERGED.contains(m.getId())) all.add(m);
                        break;
                    }
                }
            }
            same(all.size(),6,"source modules");
            same(after.getId(),before.getId(),"primary id");
            same(after.getAuthors().stream().map(p->p.getName()).toList(),List.of("Copimine Studio"),"display author");
            same(after.getIconPath(128).isPresent(),true,"declared icon");
            same(dest.getEntry(after.getIconPath(128).get())!=null,true,"icon file");
            same(new HashSet<>(after.getProvides()).containsAll(Set.of("copimine_echo_cover","copimine_dungeon_progression")),true,"server-side aliases");
            for(EnvType env:EnvType.values()) {
                Set<String> mix=new HashSet<>();
                Map<String,List<String>> ep=new TreeMap<>();
                for(var m:all) if(m.loadsInEnvironment(env)) {
                    mix.addAll(m.getMixinConfigs(env));
                    for(var key:m.getEntrypointKeys()) if(!key.equals(env==EnvType.CLIENT?"server":"client")){
                        var entries=ep.computeIfAbsent(key,k->new ArrayList<>());
                        m.getEntrypoints(key).forEach(v->entries.add(v.getAdapter()+":"+v.getValue()));
                    }
                }
                same(new HashSet<>(after.getMixinConfigs(env)),mix,env+" mixin set");
                for(var x:ep.entrySet()) same(after.getEntrypoints(x.getKey()).stream().map(v->v.getAdapter()+":"+v.getValue()).toList(),x.getValue(),env+" entrypoints "+x.getKey());
                System.out.println("PASS "+env+" mixins="+mix.size()+" entrypoints="+ep.values().stream().mapToInt(List::size).sum());
            }
            System.out.println("FABRIC_LOADER_0201_MANIFEST_PASS");
        }
    }
}
