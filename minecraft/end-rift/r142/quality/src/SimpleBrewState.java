package me.copimine.fabric.brew;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

final class SimpleBrewState {
    static final int MAX_VATS=25,MAX_GROUPS=2048,MAX_INGREDIENTS=150,MAX_FILE=32*1024*1024;
    static final int INPUT=0,COOKING=1,READY=2;
    static final Direction[] DIRECTIONS={Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    static final Comparator<BlockPos> ORDER=Comparator.comparingInt((BlockPos p)->p.getY()).thenComparingInt(p->p.getX()).thenComparingInt(p->p.getZ());
    record Cell(String dimension,BlockPos pos){}
    record Debit(BlockPos pos,int initial,int target){}
    static final class Group {
        UUID id,owner,golem;String world,recipe="";
        List<BlockPos> cells=List.of();List<ItemStack> inputs=List.of(),outputs=List.of();List<Debit> drain=List.of();
        int phase,elapsed,duration,stir,mask,tint=0x456fa1,water,credit;int qualityCeiling=100,waitOne,waitTwo,unstableTicks;boolean soul,drained;
        long stamp;
        Group copy(){
            Group g=new Group();g.id=id;g.owner=owner;g.golem=golem;g.world=world;g.recipe=recipe;
            g.cells=List.copyOf(cells);g.inputs=inputs.stream().map(ItemStack::copy).toList();g.outputs=outputs.stream().map(ItemStack::copy).toList();g.drain=List.copyOf(drain);
            g.phase=phase;g.qualityCeiling=qualityCeiling;g.waitOne=waitOne;g.waitTwo=waitTwo;g.unstableTicks=unstableTicks;g.elapsed=elapsed;g.duration=duration;g.stir=stir;g.mask=mask;g.tint=tint;g.water=water;g.credit=credit;g.soul=soul;g.drained=drained;g.stamp=stamp;return g;
        }
        BlockPos anchor(){return cells.getFirst();}
        int quality(){
            return Math.max(35,qualityCeiling-Math.min(20,Math.max(0,waitOne-60)/20)-Math.min(20,Math.max(0,waitTwo-60)/20)-Math.min(25,Math.max(0,unstableTicks-40)/40));
        }
        void waiting(){if((mask&2)==0)waitOne=Math.min(460,waitOne+1);else if((mask&4)==0)waitTwo=Math.min(460,waitTwo+1);}
        void unstable(){unstableTicks=Math.min(1040,unstableTicks+1);}
        boolean idle(){return phase==INPUT&&inputs.isEmpty()&&outputs.isEmpty();}
        boolean occupied(){return !idle();}
        boolean owns(UUID u){return owner.equals(u);}
        void reset(){phase=INPUT;elapsed=duration=stir=mask=credit=0;stamp=0;qualityCeiling=100;waitOne=waitTwo=unstableTicks=0;recipe="";inputs=outputs=List.of();drain=List.of();tint=0x456fa1;soul=false;drained=false;}
    }
    record Tx(UUID id,UUID player,List<UUID> before,List<Group> after){
        Tx{before=List.copyOf(before);after=after.stream().map(Group::copy).toList();}
    }
    static final class Store {
        final MinecraftServer server;
        final Path path;
        Map<UUID,Group> groups=new LinkedHashMap<>();
        Map<UUID,Tx> pending=new LinkedHashMap<>();
        final Set<Cell> legacy=new HashSet<>();
        final Map<Cell,Group> index=new HashMap<>();
        boolean invalid;
        Store(MinecraftServer s){server=s;path=s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-simple-brew-v1.json");}
        Group at(ServerLevel w,BlockPos p){return index.get(new Cell(dimension(w),p));}
        boolean frozen(ServerLevel w,BlockPos p){return invalid||legacy.contains(new Cell(dimension(w),p));}
        boolean reserved(String world,BlockPos p){
            for(var tx:pending.values()){
                for(var id:tx.before){var g=groups.get(id);if(g!=null&&g.world.equals(world)&&g.cells.contains(p))return true;}
                for(var g:tx.after)if(g.world.equals(world)&&g.cells.contains(p))return true;
            }return false;
        }
        boolean locked(Group g){return g.cells.stream().anyMatch(p->reserved(g.world,p));}
        void reindex(){
            index.clear();for(var g:groups.values())for(var p:g.cells){
                if(index.put(new Cell(g.world,p),g)!=null)throw new IllegalArgumentException("duplicate cauldron");
            }
        }
        void load()throws IOException {
            loadLegacy();
            if(!Files.exists(path,LinkOption.NOFOLLOW_LINKS))return;
            JsonObject data=read(path);
            if(num(data,"schema",1,1)!=1)throw new IOException("simple brew schema");
            var list=array(data,"groups",MAX_GROUPS);for(var e:list){Group g=decode(e.getAsJsonObject());if(groups.putIfAbsent(g.id,g)!=null)throw new IOException("duplicate group");}
            reindex();
            for(var e:array(data,"pending",256)){
                var o=e.getAsJsonObject();UUID id=uuid(o,"id"),player=uuid(o,"player");var before=new ArrayList<UUID>();var after=new ArrayList<Group>();
                for(var a:array(o,"before",MAX_VATS))before.add(UUID.fromString(a.getAsString()));
                for(var a:array(o,"after",MAX_VATS))after.add(decode(a.getAsJsonObject()));
                if(new HashSet<>(before).size()!=before.size()||before.stream().anyMatch(k->!groups.containsKey(k)))throw new IOException("pending group lost");
                if(pending.putIfAbsent(player,new Tx(id,player,before,after))!=null)throw new IOException("duplicate pending player");
            }
            // Validate hypothetical transactions for overlapping holdings, including independently pending merges.
            validatePending(groups,pending);
        }
        void loadLegacy()throws IOException {
            Path old=BrewCheckpoint.file(server);
            if(!Files.exists(old,LinkOption.NOFOLLOW_LINKS))return;
            JsonObject data=read(old);
            num(data,"schema",1,1);
            for(var e:array(data,"stills",8192)){
                var o=e.getAsJsonObject();String dim=o.get("dimension").getAsString();var anchor=BlockPos.of(o.get("anchor").getAsLong());
                legacy.add(new Cell(dim,anchor));
                var layout=o.getAsJsonObject("layout");if(layout==null)throw new IOException("old factory layout unavailable");
                for(String f:List.of("vats","beds","pipes","modules")){
                    var arr=array(layout,f,8192);
                    for(var pos:arr)if(!pos.isJsonNull())legacy.add(new Cell(dim,BlockPos.of(pos.getAsLong())));
                }
            }
            for(var e:array(data,"reserves",1024)){
                var o=e.getAsJsonObject();legacy.add(new Cell(o.get("dimension").getAsString(),BlockPos.of(o.get("anchor").getAsLong())));
            }
        }
        static JsonObject read(Path p)throws IOException{
            if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)>MAX_FILE)throw new IOException("invalid brew journal");
            return JsonParser.parseString(Files.readString(p)).getAsJsonObject();
        }
        void validateMap(Map<UUID,Group> map)throws IOException{
            if(map.size()>MAX_GROUPS)throw new IOException("too many simple cauldrons");
            var cells=new HashSet<Cell>();for(var g:map.values())for(var p:g.cells)if(!cells.add(new Cell(g.world,p)))throw new IOException("overlapping cauldrons");
        }
        void validatePending(Map<UUID,Group> before,Map<UUID,Tx> ops)throws IOException{
            var result=new LinkedHashMap<>(before);var held=new HashSet<UUID>();
            for(var t:ops.values()){
                for(var k:t.before)if(!held.add(k)||result.remove(k)==null)throw new IOException("overlapping transaction");
                for(var g:t.after)if(result.putIfAbsent(g.id,g)!=null)throw new IOException("duplicate transaction output");
            }
            validateMap(result);
        }
        static void forceDirectory(Path dir){
            try(var ch=java.nio.channels.FileChannel.open(dir,StandardOpenOption.READ)){ch.force(true);}
            catch(IOException|UnsupportedOperationException ignored){} // Some platforms do not expose directory fsync.
        }
        boolean write(Map<UUID,Group> next,Map<UUID,Tx> txs){
            if(invalid)return false;Path temp=null;
            try{
                validateMap(next);validatePending(next,txs);
                JsonObject data=new JsonObject();data.addProperty("schema",1);JsonArray list=new JsonArray(),ops=new JsonArray();
                for(var g:next.values())list.add(encode(g));
                for(var t:txs.values()){
                    JsonObject o=new JsonObject();o.addProperty("id",t.id.toString());o.addProperty("player",t.player.toString());
                    JsonArray before=new JsonArray(),after=new JsonArray();for(var id:t.before)before.add(id.toString());for(var g:t.after)after.add(encode(g));
                    o.add("before",before);o.add("after",after);ops.add(o);
                }data.add("groups",list);data.add("pending",ops);
                Files.createDirectories(path.getParent());temp=Files.createTempFile(path.getParent(),"simple-brew-",".tmp");
                Files.writeString(temp,data.toString());if(Files.size(temp)>MAX_FILE)throw new IOException("simple ledger limit");
                try(var ch=java.nio.channels.FileChannel.open(temp,StandardOpenOption.WRITE)){ch.force(true);}
                Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);forceDirectory(path.getParent());
                groups=new LinkedHashMap<>(next);pending=new LinkedHashMap<>(txs);reindex();return true;
            }catch(RuntimeException|IOException e){System.getLogger("CopiMine/SimpleBrew").log(System.Logger.Level.ERROR,"Simple cauldron persistence refused",e);return false;}
            finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
        }
        boolean prepare(Tx t){
            if(pending.containsKey(t.player)||pending.size()>=256)return false;
            for(var g:t.after)if(g.cells.stream().anyMatch(p->reserved(g.world,p)))return false;
            for(var id:t.before){var g=groups.get(id);if(g==null||locked(g))return false;}
            var trial=new LinkedHashMap<>(groups);for(var id:t.before)trial.remove(id);
            for(var g:t.after)if(trial.putIfAbsent(g.id,g)!=null)return false;
            try{validateMap(trial);}catch(IOException e){return false;}
            var ops=new LinkedHashMap<>(pending);ops.put(t.player,t);return write(groups,ops);
        }
        boolean resolve(Tx t,boolean committed){
            var active=pending.get(t.player);if(active==null||!active.id.equals(t.id))return false;
            var next=new LinkedHashMap<>(groups);
            if(committed){for(var id:t.before)next.remove(id);for(var g:t.after)next.put(g.id,g);}
            var txs=new LinkedHashMap<>(pending);txs.remove(t.player);return write(next,txs);
        }
        boolean replace(List<UUID> before,List<Group> after){
            var next=new LinkedHashMap<>(groups);
            for(var id:before){var g=next.get(id);if(g==null||locked(g))return false;next.remove(id);}
            for(var g:after){if(g.cells.stream().anyMatch(p->reserved(g.world,p))||next.putIfAbsent(g.id,g)!=null)return false;}
            return write(next,pending);
        }
        JsonArray stackList(List<ItemStack> stacks){
            var ctx=server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            JsonArray a=new JsonArray();for(var item:stacks)a.add(ItemStack.CODEC.encodeStart(ctx,item).getOrThrow());return a;
        }
        List<ItemStack> parseStacks(JsonObject o,String key,int max){
            var ctx=server.registryAccess().createSerializationContext(JsonOps.INSTANCE);var out=new ArrayList<ItemStack>();
            for(var p:array(o,key,max)){var s=ItemStack.CODEC.parse(ctx,p).getOrThrow();if(s.isEmpty()||s.getCount()>s.getMaxStackSize())throw new IllegalArgumentException("bad stack");out.add(s);}
            return List.copyOf(out);
        }
        JsonObject encode(Group g){
            JsonObject o=new JsonObject();o.addProperty("id",g.id.toString());o.addProperty("owner",g.owner.toString());o.addProperty("world",g.world);
            if(g.golem!=null)o.addProperty("golem",g.golem.toString());JsonArray a=new JsonArray();for(var p:g.cells)a.add(p.asLong());o.add("cells",a);
            o.add("inputs",stackList(g.inputs));o.add("outputs",stackList(g.outputs));
            o.addProperty("phase",g.phase);o.addProperty("qualityCeiling",g.qualityCeiling);o.addProperty("waitOne",g.waitOne);o.addProperty("waitTwo",g.waitTwo);o.addProperty("unstableTicks",g.unstableTicks);o.addProperty("recipe",g.recipe);o.addProperty("elapsed",g.elapsed);o.addProperty("duration",g.duration);o.addProperty("stir",g.stir);o.addProperty("mask",g.mask);
            o.addProperty("tint",g.tint);o.addProperty("water",g.water);o.addProperty("credit",g.credit);o.addProperty("soul",g.soul);o.addProperty("drained",g.drained);o.addProperty("stamp",g.stamp);
            JsonArray d=new JsonArray();for(var t:g.drain){JsonObject x=new JsonObject();x.addProperty("pos",t.pos.asLong());x.addProperty("initial",t.initial);x.addProperty("target",t.target);d.add(x);}o.add("drain",d);
            return o;
        }
        Group decode(JsonObject o)throws IOException{
            Group g=new Group();g.id=uuid(o,"id");g.owner=uuid(o,"owner");g.world=o.get("world").getAsString();
            if(!g.world.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))throw new IOException("bad world");
            if(o.has("golem"))g.golem=uuid(o,"golem");var cells=new ArrayList<BlockPos>();for(var v:array(o,"cells",MAX_VATS))cells.add(BlockPos.of(v.getAsLong()));
            g.cells=sorted(cells);if(g.cells.size()!=cells.size()||!validShape(g.cells))throw new IOException("bad merged cauldron");
            g.inputs=parseStacks(o,"inputs",MAX_INGREDIENTS);g.outputs=parseStacks(o,"outputs",MAX_VATS*6);
            if(g.inputs.stream().anyMatch(s->s.getCount()!=1||me.copimine.fabric.narcotics.BrewRecipeBridge.ingredientKey(s).isEmpty()))throw new IOException("invalid ingredient escrow");
            g.phase=num(o,"phase",0,2);g.qualityCeiling=o.has("qualityCeiling")?num(o,"qualityCeiling",95,100):((g.phase==COOKING||g.phase==READY)?95:100);
            g.waitOne=o.has("waitOne")?num(o,"waitOne",0,460):0;g.waitTwo=o.has("waitTwo")?num(o,"waitTwo",0,460):0;g.unstableTicks=o.has("unstableTicks")?num(o,"unstableTicks",0,1040):0;
            g.recipe=o.get("recipe").getAsString();g.elapsed=num(o,"elapsed",0,3600);g.duration=num(o,"duration",0,3600);
            g.stir=num(o,"stir",0,Integer.MAX_VALUE);g.mask=num(o,"mask",0,7);g.tint=num(o,"tint",0,0xffffff);g.water=num(o,"water",0,MAX_VATS*3);g.credit=num(o,"credit",0,MAX_VATS);g.soul=o.get("soul").getAsBoolean();g.drained=o.has("drained")&&o.get("drained").getAsBoolean();g.stamp=o.get("stamp").getAsLong();
            var drain=new ArrayList<Debit>();var seen=new HashSet<BlockPos>();for(var v:array(o,"drain",MAX_VATS)){var a=v.getAsJsonObject();var p=BlockPos.of(a.get("pos").getAsLong());
                int from=num(a,"initial",1,3),to=num(a,"target",0,2);
                if(!g.cells.contains(p)||!seen.add(p)||to>=from)throw new IOException("bad water debit");drain.add(new Debit(p,from,to));}
            g.drain=List.copyOf(drain);
            if(g.phase==INPUT&&(!g.outputs.isEmpty()||g.elapsed!=0||!g.recipe.isEmpty()||!g.drain.isEmpty()) ||
               g.phase==COOKING&&(g.inputs.isEmpty()||!g.outputs.isEmpty()||g.recipe.isEmpty()||g.duration<400||g.elapsed>g.duration||!g.drain.isEmpty()) ||
               g.phase==READY&&(!g.inputs.isEmpty()||g.outputs.isEmpty()||g.recipe.isEmpty()||g.credit<=0||g.drain.isEmpty()))
                throw new IOException("inconsistent brewing phase");
            return g;
        }
    }
    static UUID uuid(JsonObject o,String k){return UUID.fromString(o.get(k).getAsString());}
    static JsonArray array(JsonObject o,String k,int max){var a=o.getAsJsonArray(k);if(a==null||a.size()>max)throw new IllegalArgumentException("invalid "+k);return a;}
    static int num(JsonObject o,String k,int min,int max){int n=o.get(k).getAsBigDecimal().intValueExact();if(n<min||n>max)throw new IllegalArgumentException("invalid "+k);return n;}
    static String dimension(ServerLevel w){return w.dimension().identifier().toString();}
    static List<BlockPos> sorted(Collection<BlockPos> in){return in.stream().map(BlockPos::immutable).distinct().sorted(ORDER).toList();}
    static List<List<BlockPos>> components(Collection<BlockPos> cells){
        var remaining=new HashSet<>(cells);var out=new ArrayList<List<BlockPos>>();
        while(!remaining.isEmpty()){
            var seed=remaining.iterator().next();var q=new ArrayDeque<BlockPos>();var component=new ArrayList<BlockPos>();q.add(seed);remaining.remove(seed);
            while(!q.isEmpty()){var p=q.remove();component.add(p);for(var d:DIRECTIONS){var a=p.relative(d);if(remaining.remove(a))q.add(a);}}
            out.add(sorted(component));
        }out.sort(Comparator.comparing(l->l.getFirst(),ORDER));return out;
    }
    static boolean validShape(List<BlockPos> cells){
        if(cells.isEmpty()||cells.size()>MAX_VATS||new HashSet<>(cells).size()!=cells.size())return false;
        var a=cells.getFirst();for(var p:cells)if(p.getY()!=a.getY()||Math.abs(p.getX()-a.getX())>MAX_VATS||Math.abs(p.getZ()-a.getZ())>MAX_VATS)return false;
        return components(cells).size()==1;
    }
    static Group fresh(ServerLevel w,UUID owner,BlockPos pos){var g=new Group();g.id=UUID.randomUUID();g.owner=owner;g.world=dimension(w);g.cells=List.of(pos.immutable());return g;}
}
