package me.copimine.fabric.brew;
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

/** Server-thread only. Save at the world-save barrier, never in player inventories, never replay old generations. */
final class BrewCheckpoint {
    static final int SCHEMA=1, MAX=8192, LIMIT=32*1024*1024;
    record Key(String dimension,long anchor) {}
    final LinkedHashMap<Key,JsonObject> pending=new LinkedHashMap<>();
    final Set<Key> warned=new HashSet<>();
    boolean online,invalid;
    static Path file(MinecraftServer s){return s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-factory-v1.json");}
    static long whole(JsonObject o,String n){return o.get(n).getAsBigDecimal().longValueExact();}
    static int integer(JsonObject o,String n){return Math.toIntExact(whole(o,n));}
    static byte small(JsonObject o,String n){int v=integer(o,n);if(v < -128||v>127)throw new IllegalArgumentException(n);return (byte)v;}
    static float decimal(JsonObject o,String n){float f=o.get(n).getAsFloat();if(!Float.isFinite(f))throw new IllegalArgumentException(n);return f;}
    static boolean flag(JsonObject o,String n){var v=o.getAsJsonPrimitive(n);if(!v.isBoolean())throw new IllegalArgumentException(n);return v.getAsBoolean();}
    static String label(JsonObject o,String n){var v=o.get(n).getAsString();if(v.length()>256)throw new IllegalArgumentException(n);return v;}
    static Key key(ServerLevel w,BlockPos a){return new Key(w.dimension().identifier().toString(),a.asLong());}
    static Key key(JsonObject v){return new Key(label(v,"dimension"),whole(v,"anchor"));}
    static JsonArray positions(Collection<BlockPos> source){JsonArray a=new JsonArray();source.stream().distinct().mapToLong(BlockPos::asLong).sorted().forEach(x->a.add(x));return a;}
    static JsonObject layout(BrewGraph.Topology t){
        JsonObject o=new JsonObject();o.add("vats",positions(t.vats()));o.add("beds",positions(t.heatBeds()));o.add("pipes",positions(t.pipes()));
        BlockPos[] parts={t.valvePos(),t.tapPos(),t.barrelPos(),t.powderPos(),t.rackPos(),t.pressPos()};JsonArray modules=new JsonArray();for(var v:parts)if(v==null)modules.add(JsonNull.INSTANCE);else modules.add(v.asLong());o.add("modules",modules);return o;
    }
    static JsonObject capture(BrewLabModule.Still s){
        JsonObject o=new JsonObject();o.addProperty("dimension",s.level.dimension().identifier().toString());o.addProperty("anchor",s.anchor().asLong());o.add("layout",layout(s.topo));
        var ops=s.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        o.addProperty("legacyPaidRoute",s.legacyPaidRoute);o.addProperty("legacyLongBank",s.legacyLongBank);o.addProperty("portions",s.portions);o.addProperty("pendingUnits",s.pendingUnits);o.addProperty("mixTint",s.mixTint);
        o.addProperty("targetTint",s.targetTint);o.addProperty("fuelTicks",s.fuelTicks);o.addProperty("maxFuelTicks",s.maxFuelTicks);
        o.addProperty("yieldCap",s.yieldCap);o.addProperty("warnCooldown",s.warnCooldown);o.addProperty("boilTimer",s.boilTimer);
        o.addProperty("waterBoilTicks",s.waterBoilTicks);o.addProperty("autoStirDelay",s.autoStirDelay);o.addProperty("fuelSaveAccum",s.fuelSaveAccum);
        o.addProperty("noHeatTicks",s.noHeatTicks);o.addProperty("stirNonce",s.stirNonce);o.addProperty("accents",s.accents);
        o.addProperty("finishedTicks",s.finishedTicks);o.addProperty("ventPulse",s.ventPulse);o.addProperty("barrelAgingTicks",s.barrelAgingTicks);
        o.addProperty("barrelTint",s.barrelTint);o.addProperty("powderTint",s.powderTint);o.addProperty("rackReady",s.rackReady);
        o.addProperty("rackHerbs",s.rackHerbs);o.addProperty("rackTint",s.rackTint);o.addProperty("pressHits",s.pressHits);
        o.addProperty("pressTint",s.pressTint);
        o.addProperty("lastStirTick",s.lastStirTick);o.addProperty("lastCooling",s.lastCooling);o.addProperty("batchTimestamp",s.batchTimestamp);
        o.addProperty("barrelStamp",s.barrelStamp);o.addProperty("powderStamp",s.powderStamp);o.addProperty("rackStamp",s.rackStamp);
        o.addProperty("pressStamp",s.pressStamp);o.addProperty("lastPress",s.lastPress);
        o.addProperty("temperature",s.temperature);o.addProperty("pressure",s.pressure);o.addProperty("overstoke",s.overstoke);
        o.addProperty("progress",s.progress);o.addProperty("cookSeconds",s.cookSeconds);o.addProperty("quality",s.quality);
        o.addProperty("heatCharge",s.heatCharge);o.addProperty("barrelQuality",s.barrelQuality);o.addProperty("powderQuality",s.powderQuality);
        o.addProperty("pressQuality",s.pressQuality);o.addProperty("rackQuality",s.rackQuality);o.addProperty("barrelFill",s.barrelFill);
        o.addProperty("powderFill",s.powderFill);o.addProperty("rackInfuse",s.rackInfuse);
        o.addProperty("autoValveOwned",s.autoValveOwned);o.addProperty("autoValveNext",s.autoValveNext);
        o.addProperty("valveOpen",s.valveOpen);o.addProperty("active",s.active);o.addProperty("commissioned",s.commissioned);
        o.addProperty("ruined",s.ruined);o.addProperty("wrongHeatWarned",s.wrongHeatWarned);o.addProperty("recipeSoul",s.recipeSoul);
        o.addProperty("pressLoaded",s.pressLoaded);
        o.addProperty("heatKind",s.heatKind);o.addProperty("barrelAgingTier",s.barrelAgingTier);
        o.addProperty("recipeId",s.recipeId);o.addProperty("rackRecipe",s.rackRecipe);o.addProperty("barrelRecipeId",s.barrelRecipeId);
        o.addProperty("powderRecipeId",s.powderRecipeId);o.addProperty("pressRecipeId",s.pressRecipeId);
        var ingredients=new JsonArray();s.ingredientKeys.forEach(ingredients::add);o.add("ingredients",ingredients);
        var samples=new JsonArray();for(var item:s.samples)samples.add(ItemStack.CODEC.encodeStart(ops,item).getOrThrow());o.add("samples",samples);
        if(s.commissionedLeverState!=null&&s.commissionedLeverPos!=null){o.addProperty("originalValveAt",s.commissionedLeverPos.asLong());o.add("originalValve",BlockState.CODEC.encodeStart(ops,s.commissionedLeverState).getOrThrow());}
        s.branch.save(o);InlineTaps.save(s,o);return o;
    }
    static BrewLabModule.Still decode(ServerLevel w,BrewGraph.Topology t,JsonObject o){
        var s=new BrewLabModule.Still(w,t);var ops=w.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        s.legacyLongBank=legacyLine(t,o);if(s.legacyLongBank)s.legacyVats=Set.copyOf(t.vats());s.portions=integer(o,"portions");s.pendingUnits=integer(o,"pendingUnits");s.mixTint=integer(o,"mixTint");
        s.targetTint=integer(o,"targetTint");s.fuelTicks=integer(o,"fuelTicks");s.maxFuelTicks=integer(o,"maxFuelTicks");
        s.yieldCap=integer(o,"yieldCap");s.warnCooldown=integer(o,"warnCooldown");s.boilTimer=integer(o,"boilTimer");
        s.waterBoilTicks=integer(o,"waterBoilTicks");s.autoStirDelay=integer(o,"autoStirDelay");s.fuelSaveAccum=integer(o,"fuelSaveAccum");
        s.noHeatTicks=integer(o,"noHeatTicks");s.stirNonce=integer(o,"stirNonce");s.accents=integer(o,"accents");
        s.finishedTicks=integer(o,"finishedTicks");s.ventPulse=integer(o,"ventPulse");s.barrelAgingTicks=integer(o,"barrelAgingTicks");
        s.barrelTint=integer(o,"barrelTint");s.powderTint=integer(o,"powderTint");s.rackReady=integer(o,"rackReady");
        s.rackHerbs=integer(o,"rackHerbs");s.rackTint=integer(o,"rackTint");s.pressHits=integer(o,"pressHits");
        s.pressTint=integer(o,"pressTint");
        s.lastStirTick=whole(o,"lastStirTick");s.lastCooling=whole(o,"lastCooling");s.batchTimestamp=whole(o,"batchTimestamp");
        s.barrelStamp=whole(o,"barrelStamp");s.powderStamp=whole(o,"powderStamp");s.rackStamp=whole(o,"rackStamp");
        s.pressStamp=whole(o,"pressStamp");s.lastPress=whole(o,"lastPress");
        s.temperature=decimal(o,"temperature");s.pressure=decimal(o,"pressure");s.overstoke=decimal(o,"overstoke");
        s.progress=decimal(o,"progress");s.cookSeconds=decimal(o,"cookSeconds");s.quality=decimal(o,"quality");
        s.heatCharge=decimal(o,"heatCharge");s.barrelQuality=decimal(o,"barrelQuality");s.powderQuality=decimal(o,"powderQuality");
        s.pressQuality=decimal(o,"pressQuality");s.rackQuality=decimal(o,"rackQuality");s.barrelFill=decimal(o,"barrelFill");
        s.powderFill=decimal(o,"powderFill");s.rackInfuse=decimal(o,"rackInfuse");
        s.autoValveOwned=o.has("autoValveOwned")&&flag(o,"autoValveOwned");s.autoValveNext=o.has("autoValveNext")?whole(o,"autoValveNext"):0;
        s.valveOpen=flag(o,"valveOpen");s.active=flag(o,"active");s.legacyPaidRoute=o.has("legacyPaidRoute")?flag(o,"legacyPaidRoute"):s.active||integer(o,"pendingUnits")>0;s.commissioned=flag(o,"commissioned");
        s.ruined=flag(o,"ruined");s.wrongHeatWarned=flag(o,"wrongHeatWarned");s.recipeSoul=flag(o,"recipeSoul");
        s.pressLoaded=flag(o,"pressLoaded");
        s.heatKind=small(o,"heatKind");s.barrelAgingTier=small(o,"barrelAgingTier");
        s.recipeId=label(o,"recipeId");s.rackRecipe=label(o,"rackRecipe");s.barrelRecipeId=label(o,"barrelRecipeId");
        s.powderRecipeId=label(o,"powderRecipeId");s.pressRecipeId=label(o,"pressRecipeId");
        var ks=o.getAsJsonArray("ingredients");var items=o.getAsJsonArray("samples");if(ks.size()>6||items.size()!=ks.size())throw new IllegalArgumentException("inputs");
        for(var e:ks){String id=e.getAsString();if(id.length()>128)throw new IllegalArgumentException("ingredient");s.ingredientKeys.add(id);}
        for(var e:items){var stack=ItemStack.CODEC.parse(ops,e).getOrThrow();if(stack.isEmpty()||stack.getCount()!=1)throw new IllegalArgumentException("sample");s.samples.add(stack);}
        if(s.portions<1||s.portions>BrewGraph.MAX_VATS||s.progress<0||s.progress>1.001||s.fuelTicks<0||s.pressHits<0||s.pressHits>3||s.barrelFill<0||s.barrelFill>1.001||s.powderFill<0||s.powderFill>1.001)throw new IllegalArgumentException("factory limits");
        if(o.has("originalValve")){s.commissionedLeverPos=BlockPos.of(whole(o,"originalValveAt"));s.commissionedLeverState=BlockState.CODEC.parse(ops,o.get("originalValve")).getOrThrow();if(!s.commissionedLeverState.is(Blocks.LEVER))throw new IllegalArgumentException("valve type");}
        s.branch.load(o);InlineTaps.load(s,o);s.manifold(t);if(!s.branch.valid(t))throw new IllegalArgumentException("missing paid branch");s.lastTopologyTick=w.getGameTime();return s;
    }
    void open(MinecraftServer server,Map<BrewLabModule.Site,BrewLabModule.Reserve> reserves){
        online=true;invalid=false;pending.clear();warned.clear();Path file=file(server);if(!Files.exists(file))return;
        try{
            if(Files.size(file)>LIMIT)throw new IllegalArgumentException("file size");
            JsonObject root=JsonParser.parseString(Files.readString(file)).getAsJsonObject();if(integer(root,"schema")!=SCHEMA)throw new IllegalArgumentException("schema");
            JsonArray records=root.getAsJsonArray("stills"), fuel=root.getAsJsonArray("reserves");if(records.size()>MAX||fuel.size()>1024)throw new IllegalArgumentException("capacity");
            for(var e:records){var v=e.getAsJsonObject();if(pending.putIfAbsent(key(v),v)!=null)throw new IllegalArgumentException("duplicate anchor");}
            for(var e:fuel){var v=e.getAsJsonObject();Key k=key(v);ServerLevel w=world(server,k);if(w==null)throw new IllegalArgumentException("reserve dimension");float charge=decimal(v,"charge");int ticks=integer(v,"ticks");if(charge<0||charge>1.01||ticks<0)throw new IllegalArgumentException("invalid reserve");var site=new BrewLabModule.Site(w,BlockPos.of(k.anchor));if(reserves.putIfAbsent(site,new BrewLabModule.Reserve(small(v,"kind"),charge,ticks))!=null)throw new IllegalArgumentException("duplicate reserve");}
            System.out.printf("COPIMINE_FACTORY_READ stills=%d reserves=%d%n",records.size(),fuel.size());
        }catch(Exception ex){invalid=true;pending.clear();reserves.clear();System.err.println("COPIMINE_FACTORY_RECOVERY_REQUIRED: checkpoint retained; new commissioning disabled: "+ex.getClass().getSimpleName());}
    }
    void save(MinecraftServer srv,Collection<BrewLabModule.Still> current,Map<BrewLabModule.Site,BrewLabModule.Reserve> reserves){
        if(!online||invalid)return;Path path=file(srv);
        try{
            var records=new LinkedHashMap<>(pending);for(var s:current){Key k=key(s.level,s.anchor());if(records.putIfAbsent(k,capture(s))!=null)throw new IllegalStateException("duplicate live anchor");}
            JsonObject root=new JsonObject();root.addProperty("schema",SCHEMA);JsonArray all=new JsonArray(),heat=new JsonArray();records.values().forEach(all::add);root.add("stills",all);
            for(var entry:reserves.entrySet()){var v=new JsonObject();var site=entry.getKey();var r=entry.getValue();v.addProperty("dimension",site.level().dimension().identifier().toString());v.addProperty("anchor",site.pos().asLong());v.addProperty("kind",r.kind());v.addProperty("charge",r.charge());v.addProperty("ticks",r.fuel());heat.add(v);}root.add("reserves",heat);
            byte[] data=root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);if(data.length>LIMIT||records.size()>MAX)throw new IllegalStateException("too many stills");Files.createDirectories(path.getParent());Path tmp=path.resolveSibling("copimine-factory-v1.pending");
            try(FileChannel ch=FileChannel.open(tmp,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE)){var buf=java.nio.ByteBuffer.wrap(data);while(buf.hasRemaining())ch.write(buf);ch.force(true);}
            Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        }catch(Exception ex){System.err.println("COPIMINE_FACTORY_SAVE_FAILED "+ex.getClass().getSimpleName());throw new IllegalStateException("Factory checkpoint not committed; previous file retained",ex);}
    }
    static ServerLevel world(MinecraftServer s,Key k){for(var w:s.getAllLevels())if(k.dimension.equals(w.dimension().identifier().toString()))return w;return null;}
    boolean reserved(ServerLevel w,BlockPos pos){
        if(invalid)return true;Key q=key(w,pos);if(pending.containsKey(q))return true;
        for(var entry:pending.entrySet())if(q.dimension.equals(entry.getKey().dimension))for(var v:entry.getValue().getAsJsonObject("layout").getAsJsonArray("vats"))if(v.getAsLong()==q.anchor)return true;return false;
    }
    boolean isAreaReady(ServerLevel w,JsonObject o){var l=o.getAsJsonObject("layout");for(String name:new String[]{"vats","beds","pipes","modules"})for(var el:l.getAsJsonArray(name))if(!el.isJsonNull()&&!w.hasChunkAt(BlockPos.of(el.getAsLong())))return false;return true;}
    static boolean legacyLine(BrewGraph.Topology t,JsonObject record){
        if(t==null||t.vatCount()>9||(record.has("legacyLongBank")&&!flag(record,"legacyLongBank")))return false;
        int rangeX=t.vats().stream().mapToInt(BlockPos::getX).max().orElse(0)-t.vats().stream().mapToInt(BlockPos::getX).min().orElse(0);
        int rangeZ=t.vats().stream().mapToInt(BlockPos::getZ).max().orElse(0)-t.vats().stream().mapToInt(BlockPos::getZ).min().orElse(0);
        return (rangeX>=5||rangeZ>=5)&&layout(t).get("vats").equals(record.getAsJsonObject("layout").get("vats"));
    }
    private static boolean sameHardware(ServerLevel w,BlockPos anchor,BrewGraph.Topology t,JsonObject record){
        if(BrewGraph.limitReason(w,t,legacyLine(t,record))!=null)return false;
        if(layout(t).equals(record.get("layout")))return true;
        // Exact old topology must match a real signature, not just a nearby anchor or count.
        var old=BrewGraph.legacyScan(w,anchor);return old!=null && layout(old).equals(record.get("layout"));
    }
    void restore(MinecraftServer srv,BrewLabModule lab){
        if(invalid||pending.isEmpty())return;
        // Limit scans per tick. Unloaded chunks are rotated to the back so they cannot starve the rest.
        int limit=Math.min(pending.size(),6);
        for(int i=0;i<limit;i++){var it=pending.entrySet().iterator();var entry=it.next();Key k=entry.getKey();var o=entry.getValue();it.remove();
            try{var w=world(srv,k);var anchor=BlockPos.of(k.anchor);if(w!=null&&w.hasChunkAt(anchor)&&isAreaReady(w,o)){
                var t=BrewGraph.scan(w,anchor);if(t!=null&&t.anchor().equals(anchor)&&sameHardware(w,anchor,t,o)){
                    var restored=decode(w,t,o);if(lab.installCheckpoint(restored)){warned.remove(k);continue;}
                }
                if(warned.add(k))System.err.println("COPIMINE_FACTORY_RETAINED dimension="+k.dimension+" anchor="+k.anchor+" (layout changed or occupied)");
            }}catch(RuntimeException ex){if(warned.add(k))System.err.println("COPIMINE_FACTORY_RETAINED unreadable station anchor="+k.anchor+" reason="+ex.getClass().getSimpleName());}
            pending.put(k,o);
        }
    }
}
