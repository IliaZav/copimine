package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/** Configured initial seats are entity positions, not permissions to mutate terrain.
 * The legacy signed dungeon plan is never changed by a seat-count setting. */
public final class CoreSeats {
    static final String SCHEMA="coreSeats.schema", TAG="copimine.cmend.initial_rune";
    static final int MAX=10;
    record Selection(String world, BlockPos altar, List<BlockPos> seats, String setupKey, boolean used){
        Selection{seats=List.copyOf(seats);}
    }
    static Selection pending,cached;
    static RiftService cachedHost;
    static boolean loaded,broken,usedWriteFailed;
    static List<UUID> lastOrder=List.of();
    static final System.Logger LOG=System.getLogger("CopiMine/CoreSeats");
    private CoreSeats(){}

    static void begin(){pending=null;}
    static void complete(){pending=null;loaded=false;cached=null;cachedHost=null;broken=false;lastOrder=List.of();}
    static void prepare(RiftService r,ServerLevel w,ArenaConfig a,int count)throws IOException{
        pending=null;
        if(count<1||count>MAX||r.active()||DungeonRiftEntry.plan==null)throw new IOException("invalid core seat setup");
        var old=DungeonRiftEntry.plan.seals();
        List<BlockPos> sites=layout(w,a,count,old);
        if(sites.size()!=count)throw new IOException("insufficient flat safe area for "+count+" runes");
        if(usedWriteFailed)throw new IOException("previous used core receipt was not saved; repair storage before reconfiguring");
        var prior=selection();
        String key=prior!=null&&!prior.used&&prior.world.equals(a.world())&&prior.altar.equals(a.core())?prior.setupKey:UUID.randomUUID().toString();
        pending=new Selection(a.world(),a.core(),sites,key,false);
    }
    static void store(Properties p){
        if(pending==null)return;
        p.setProperty(SCHEMA,"1");
        p.setProperty("coreSeats.world",pending.world);
        p.setProperty("coreSeats.altar",xyz(pending.altar));
        p.setProperty("coreSeats.count",Integer.toString(pending.seats.size()));
        p.setProperty("coreSeats.key",pending.setupKey);
        p.setProperty("coreSeats.used",Boolean.toString(pending.used));
        for(int i=0;i<pending.seats.size();i++)p.setProperty("coreSeats."+i,xyz(pending.seats.get(i)));
    }
    static String xyz(BlockPos p){return p.getX()+","+p.getY()+","+p.getZ();}
    static BlockPos xyz(String s)throws IOException{
        if(s==null||!s.matches("-?\\d{1,8},-?\\d{1,8},-?\\d{1,8}"))throw new IOException("invalid core seat coordinate");
        String[] x=s.split(",");return new BlockPos(Integer.parseInt(x[0]),Integer.parseInt(x[1]),Integer.parseInt(x[2]));
    }
    static Selection decode(Properties p)throws IOException{
        if(!p.containsKey(SCHEMA))return null;
        if(!p.getProperty(SCHEMA).equals("1")||!"true".equals(p.getProperty("enabled")))throw new IOException("bad seat schema");
        int count=Integer.parseInt(p.getProperty("coreSeats.count","-1"));
        if(count<1||count>MAX||count!=Integer.parseInt(p.getProperty("players","-1")))throw new IOException("bad core seat count");
        String world=p.getProperty("coreSeats.world","");
        var altar=xyz(p.getProperty("coreSeats.altar")); var seats=new ArrayList<BlockPos>();
        for(int i=0;i<count;i++)seats.add(xyz(p.getProperty("coreSeats."+i)));
        if(!validGeometry(altar,seats))throw new IOException("overlapping or displaced core seats");
        String key=p.getProperty("coreSeats.key","");
        if(!UUID.fromString(key).toString().equals(key))throw new IOException("invalid attempt key");
        String used=p.getProperty("coreSeats.used","");
        if(!used.equals("true")&&!used.equals("false"))throw new IOException("invalid used receipt");
        return new Selection(world,altar,seats,key,Boolean.parseBoolean(used));
    }
    static Selection selection(){
        RiftService r=RiftService.get();if(r==null||r.arena()==null)return null;
        if(cachedHost!=r||!loaded){
            if(cachedHost!=null&&cachedHost!=r)usedWriteFailed=false;
            cachedHost=r;cached=null;broken=false;loaded=true;
            try{
                Path p=r.dir().resolve("cmend-core.properties");if(!Files.exists(p,LinkOption.NOFOLLOW_LINKS))return null;
                if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)>16384)throw new IOException("invalid core options");
                Properties data=new Properties();try(var in=Files.newInputStream(p)){data.load(in);}
                cached=decode(data);
            }catch(RuntimeException|IOException e){broken=true;cached=null;LOG.log(System.Logger.Level.WARNING,"Invalid core seat settings; initial rune charge disabled.");}
        }
        if(cached!=null&&(!cached.world.equals(r.arena().world())||!cached.altar.equals(r.arena().core()))){broken=true;return null;}
        return cached;
    }
    static String setupKey(){var s=selection();return s==null?null:s.setupKey;}
    static boolean setupUsed(){var s=selection();return usedWriteFailed||s!=null&&s.used;}
    static void syncUsed(RiftService r){
        if(!usedWriteFailed&&r.active()&&r.state()!=null&&r.state().official)markUsed(r);
    }
    static void markUsed(RiftService r){
        var s=selection();if(s==null||s.used)return;
        // A successful original start checkpoint establishes that the setup is spent.
        // Keep all resource/account state separate; this is only an attempt binding.
        Path file=r.dir().resolve("cmend-core.properties");Path temp=null;
        try{
            Properties p=new Properties();try(var in=Files.newInputStream(file)){p.load(in);}
            if(!s.setupKey.equals(p.getProperty("coreSeats.key")))throw new IOException("core attempt changed unexpectedly");
            p.setProperty("coreSeats.used","true");
            temp=Files.createTempFile(file.getParent(),"core-used-",".tmp");
            try(var out=Files.newOutputStream(temp)){p.store(out,"CopiMine core setup");}
            try(var ch=java.nio.channels.FileChannel.open(temp,StandardOpenOption.WRITE)){ch.force(true);}
            Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            cached=new Selection(s.world,s.altar,s.seats,s.setupKey,true);
        }catch(IOException|RuntimeException e){usedWriteFailed=true;LOG.log(System.Logger.Level.ERROR,"Could not commit spent core setup; new setup refused until storage is repaired.",e);}
        finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
    }
    static List<BlockPos> effective(List<BlockPos> legacy){
        Selection s=selection();return broken?List.of():s==null?legacy:s.seats;
    }
    static List<BlockPos> effective(){
        return DungeonRiftEntry.plan==null?List.of():effective(DungeonRiftEntry.plan.seals());
    }
    static boolean dynamic(){return selection()!=null||broken;}
    static boolean validGeometry(BlockPos altar,List<BlockPos> sites){
        for(int i=0;i<sites.size();i++){var pos=sites.get(i);if(Math.abs(pos.getY()-altar.getY())>1)return false;
            double radius=pos.distSqr(altar);if(radius<16.0||radius>64.0)return false;
            for(int j=0;j<i;j++){int dx=pos.getX()-sites.get(j).getX(),dz=pos.getZ()-sites.get(j).getZ();if(dx*dx+dz*dz<10)return false;}
        }return true;
    }
    static boolean valid(ServerLevel w,ArenaConfig a,BlockPos p,List<BlockPos> legacy){
        if(!w.hasChunkAt(p)||!w.hasChunkAt(p.below())||a.distanceSqr(p.getX()+.5,p.getZ()+.5)>Math.pow(a.radius()-2.,2))return false;
        var floor=w.getBlockState(p.below());var body=w.getBlockState(p);
        if(!floor.isFaceSturdy(w,p.below(),Direction.UP)||floor.is(Blocks.MAGMA_BLOCK)||floor.is(Blocks.CAMPFIRE)||floor.is(Blocks.SOUL_CAMPFIRE)||!floor.getFluidState().isEmpty())return false;
        if(!(body.isAir()||legacy.contains(p)&&body.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE))||!body.getFluidState().isEmpty())return false;
        if(!w.getBlockState(p.above()).isAir()||!w.getBlockState(p.above(2)).isAir())return false;
        return true;
    }
    static List<BlockPos> layout(ServerLevel w,ArenaConfig a,int n,List<BlockPos> legacy){
        if(n==1){for(var pos:legacy)if(validGeometry(a.core(),List.of(pos))&&valid(w,a,pos,legacy))return List.of(pos);}
        for(double rad:new double[]{6.5,7.0,7.5,6.0,5.5,5.0})for(int rot=0;rot<48;rot++){
            var seats=new ArrayList<BlockPos>();double theta=rot*Math.PI/96;
            for(int i=0;i<n;i++){
                double ang=theta+i*Math.TAU/n;
                int x=a.core().getX()+(int)Math.round(rad*Math.cos(ang)),z=a.core().getZ()+(int)Math.round(rad*Math.sin(ang));
                BlockPos safe=null;
                for(int dy:new int[]{0,1,-1}){var q=new BlockPos(x,a.core().getY()+dy,z);if(valid(w,a,q,legacy)){safe=q;break;}}
                if(safe==null)break;seats.add(safe);
            }
            if(seats.size()==n&&validGeometry(a.core(),seats))return List.copyOf(seats);
        }
        return List.of();
    }
    static boolean canMark(ServerLevel w){
        var s=selection();
        if(broken)return false;
        if(s==null)return true;
        RiftService r=RiftService.get();if(r==null||DungeonRiftEntry.plan==null)return false;
        for(var p:s.seats)if(!valid(w,r.arena(),p,DungeonRiftEntry.plan.seals()))return false;
        return true;
    }
    static boolean signedPlate(ServerLevel w,BlockPos p){
        // No block write on newly generated seats. Actual original marker migration stays authorized.
        return DungeonRiftEntry.plan!=null&&DungeonRiftEntry.plan.seals().contains(p)&&w.getBlockState(p).is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE);
    }
    static boolean near(ServerPlayer p,BlockPos site){
        double dx=p.getX()-site.getX()-.5,dz=p.getZ()-site.getZ()-.5;
        return Math.abs(p.getY()-site.getY())<.65&&dx*dx+dz*dz<=2.25;
    }
    static List<UUID> assignment(List<BlockPos> seats,List<ServerPlayer> players){
        if(players.size()!=seats.size())return List.of();
        var result=new ArrayList<UUID>();var unique=new HashSet<UUID>();
        for(var site:seats){
            var matching=players.stream().filter(p->near(p,site)).toList();
            if(matching.size()!=1||!unique.add(matching.getFirst().getUUID()))return List.of();
            result.add(matching.getFirst().getUUID());
        }
        return List.copyOf(result);
    }
    static boolean qualifies(List<ServerPlayer> players,ServerLevel w){
        var s=selection();
        if(s==null&&!broken)return true;
        var order=s==null?List.<UUID>of():assignment(s.seats,players);
        if(order.isEmpty()||setupUsed()||!canMark(w)){
            if(DungeonRiftEntry.charge>0||w.getServer().getTickCount()%40==0)
                for(var p:players) DungeonRiftEntry.hint(p,w.getServer().getTickCount(),setupUsed()?"Этот запуск уже использован. Настройте ядро заново.":"Для запуска нужно "+(s==null?"настроить руны":s.seats.size()+" игроков: по одному на каждую руну."));
            DungeonRiftEntry.charge=0;DungeonRiftEntry.held=Set.of();lastOrder=List.of();return false;
        }
        if(!order.equals(lastOrder)){DungeonRiftEntry.charge=0;DungeonRiftEntry.held=Set.of();lastOrder=order;}
        return true;
    }
    static void report(CommandSourceStack src){
        var s=selection();
        if(s!=null)src.sendSuccess(()->Component.literal("Руны: "+s.seats.size()+" (1 игрок на руну)"+(setupUsed()?" • требуется новая настройка после запуска":"")),false);
        else if(broken)src.sendFailure(Component.literal("Руны: ошибка конфигурации. Повторите /cmend core set <1..10>."));
    }
}
