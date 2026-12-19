package me.copimine.fabric.platform;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.economy.EconomyModule;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.platform.PlatformBlocks.Service;
import me.copimine.fabric.platform.ServiceLayoutPlan.Point;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;

/** No plan, no world writes. Admin provisioning is limited to a verified three-block bay. */
public final class ServiceLayoutModule implements DedicatedServerModInitializer {
    private record Slot(Service kind,BlockPos pos,Block block) {}
    private static final Path PATH=FabricLoader.getInstance().getConfigDir().resolve("copimine/service-layout.plan");
    private static final EnumSet<Service> visits=EnumSet.noneOf(Service.class);
    private static ServerLevel attached;
    private static List<Slot> managed=List.of();
    private static String layout="";
    private static String state="unconfigured";

    @Override public void onInitializeServer(){
        ServerLifecycleEvents.SERVER_STARTED.register(ServiceLayoutModule::attach);
        ServerLifecycleEvents.SERVER_STOPPED.register(server->{attached=null;managed=List.of();visits.clear();layout="";state="unconfigured";});
        PlayerBlockBreakEvents.BEFORE.register((world,player,pos,block,entity)->{
            if(!(player instanceof ServerPlayer p)||world!=attached||!managedBlock(pos,block.getBlock()))return true;
            if(p.level().getServer().getPlayerList().isOp(p.nameAndId()))return true;
            p.sendOverlayMessage(Component.literal("Сервисная точка защищена."));return false;
        });
    }
    private static boolean managedBlock(BlockPos pos,Block block){
        return managed.stream().anyMatch(slot->slot.pos.equals(pos)&&slot.block==block);
    }
    static void visit(ServerPlayer player,Service kind,BlockPos pos){
        if(kind!=Service.ELECTION&&!EconomyModule.ready())return;
        if(player.level()!=attached||player.connection==null||player.hasDisconnected()||!player.connection.hasClientLoaded()||!AuthModule.isAuthenticated(player)||
           player.level().getServer().getPlayerList().isOp(player.nameAndId()))return;
        for(var slot:managed) if(slot.kind==kind&&slot.pos.equals(pos)&&attached.getBlockState(pos).is(slot.block))visits.add(kind);
        // Flags only, never store the player name/UUID in the operational proof.
    }
    static Map<String,Object> snapshot(){
        if(attached==null||managed.isEmpty())return Map.of("state",state,"layout",layout,"present",0,"checkedByPlayers",0);
        int present=0,checked=0;boolean loaded=true;
        for(var slot:managed){
            if(!attached.hasChunkAt(slot.pos)){loaded=false;continue;}
            if(attached.getBlockState(slot.pos).is(slot.block)){present++;if(visits.contains(slot.kind))checked++;}
            else visits.remove(slot.kind);
        }
        return Map.of("state",loaded?(present==managed.size()?"placed":"changed"):"unloaded","layout",layout,
            "present",present,"checkedByPlayers",checked,"bankVisited",loaded&&visits.contains(Service.BANK),"shopVisited",loaded&&visits.contains(Service.SHOP));
    }
    private static void attach(MinecraftServer server){
        if(!Files.exists(PATH,LinkOption.NOFOLLOW_LINKS))return;
        try{
            if(!Files.isRegularFile(PATH,LinkOption.NOFOLLOW_LINKS)||Files.size(PATH)>2048)refuse("plan must be a small regular file");
            var plan=ServiceLayoutPlan.parse(Files.readString(PATH,StandardCharsets.UTF_8));layout=plan.id();
            var world=server.overworld();BlockPos spawn=server.getRespawnData().pos();
            int protection=server instanceof DedicatedServer dedicated?dedicated.spawnProtectionRadius():16;
            for(var p:plan.footprint())if(world.isOutsideBuildHeight(p.y()-1)||world.isOutsideBuildHeight(p.y()+1)||
                !world.getWorldBorder().isWithinBounds(at(p))||Math.max(Math.abs(p.x()-spawn.getX()),Math.abs(p.z()-spawn.getZ()))>96)
                refuse("bay must fit the current Overworld border and lie close to spawn");
            for(var p:plan.targets())if(Math.max(Math.abs(p.x()-spawn.getX()),Math.abs(p.z()-spawn.getZ()))<=protection)
                refuse("ordinary players need access outside spawn protection");
            var slots=List.of(new Slot(Service.BANK,at(plan.bank()),PlatformBlocks.BANK),new Slot(Service.SHOP,at(plan.shop()),PlatformBlocks.SHOP),
                new Slot(Service.ELECTION,at(plan.tribune()),PlatformBlocks.ELECTION));
            if(slots.stream().anyMatch(slot->slot.block==null))refuse("service registry unavailable");
            if(!storedChunk(server,plan.bank()))refuse("bay chunk does not already exist on disk");
            world.getChunk(plan.bank().chunkX(),plan.bank().chunkZ());
            for(var p:plan.approach())if(!clearWalk(world,at(p)))refuse("the northern approach is no longer clear and supported");
            Path mark=PATH.resolveSibling("service-layout-"+plan.id()+".done");
            boolean applied=Files.exists(mark,LinkOption.NOFOLLOW_LINKS);
            if(applied&&(!Files.isRegularFile(mark,LinkOption.NOFOLLOW_LINKS)||Files.size(mark)>512||!Files.readString(mark).equals(plan.marker())))
                refuse("receipt is not for this exact placement");
            int matching=0;
            for(var slot:slots){
                var pos=slot.pos;
                boolean exact=world.getBlockState(pos).is(slot.block);
                if(exact)matching++;
                else if(!world.getBlockState(pos).is(Blocks.AIR)||world.getBlockEntity(pos)!=null)
                    refuse("non-air target, nothing replaced");
                if(!clearBody(world,pos.above())||!supported(world,pos))refuse("target headroom or support changed");
                if(!exact&&!world.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK))refuse("empty site no longer has the expected grass floor");
            }
            if(matching==3){
                attached=world;managed=slots;state="placed";
                if(plan.mode()==ServiceLayoutPlan.Mode.APPLY&&!applied)receipt(mark,plan.marker());
                report("VERIFIED",plan.id(),0);return;
            }
            if(matching!=0)refuse("partial existing installation, no changes");
            if(applied)refuse("previously installed bay was removed; it will not be recreated");
            if(plan.mode()==ServiceLayoutPlan.Mode.CHECK){state="ready";report("READY",plan.id(),0);return;}
            if(!server.getPlayerList().getPlayers().isEmpty()||RiftService.get().active())refuse("installation needs an empty, inactive server");
            var wrote=new ArrayList<Slot>(3);
            try{
                for(var slot:slots){
                    if(!world.getBlockState(slot.pos).is(Blocks.AIR))refuse("target changed during native placement");
                    if(!world.setBlock(slot.pos,slot.block.defaultBlockState(),Block.UPDATE_ALL))refuse("native placement declined");
                    wrote.add(slot);
                    if(!world.getBlockState(slot.pos).is(slot.block))refuse("native placement did not persist");
                }
                world.save(null,true,false);
            }catch(RuntimeException failure){
                for(var slot:wrote)if(world.getBlockState(slot.pos).is(slot.block))world.setBlock(slot.pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
                world.save(null,true,false);throw failure;
            }
            attached=world;managed=slots;state="placed";
            receipt(mark,plan.marker());report("INSTALLED",plan.id(),3);
        }catch(IOException|RuntimeException failure){
            if(managed.isEmpty())state="refused";
            System.out.println("COPIMINE_SERVICE_LAYOUT_REFUSED state="+state+" reason="+(failure instanceof IOException?"file I/O":failure.getMessage()));
        }
    }
    private static void report(String result,String id,int writes){
        System.out.println("COPIMINE_SERVICE_LAYOUT_"+result+" id="+id+" writes="+writes+" approach=15 slots=3");
    }
    private static void refuse(String reason){throw new IllegalStateException(reason);}
    private static BlockPos at(Point p){return new BlockPos(p.x(),p.y(),p.z());}
    private static boolean supported(ServerLevel w,BlockPos p){
        var below=p.below();var state=w.getBlockState(below);
        return state.getFluidState().isEmpty()&&state.isFaceSturdy(w,below,Direction.UP);
    }
    private static boolean clearBody(ServerLevel w,BlockPos p){
        var s=w.getBlockState(p);
        return s.getFluidState().isEmpty()&&s.getCollisionShape(w,p).isEmpty();
    }
    private static boolean clearWalk(ServerLevel w,BlockPos p){return supported(w,p)&&clearBody(w,p)&&clearBody(w,p.above());}
    private static boolean storedChunk(MinecraftServer server,Point p) throws IOException {
        int cx=p.chunkX(),cz=p.chunkZ();
        var dir=server.getWorldPath(LevelResource.ROOT).resolve("dimensions/minecraft/overworld/region");
        var region=dir.resolve("r."+Math.floorDiv(cx,32)+"."+Math.floorDiv(cz,32)+".mca");
        if(!Files.isRegularFile(region,LinkOption.NOFOLLOW_LINKS))return false;
        try(var file=new RandomAccessFile(region.toFile(),"r")){
            int slot=Math.floorMod(cx,32)+32*Math.floorMod(cz,32);
            if(file.length()<8192)return false;
            file.seek(slot*4L);int location=file.readInt(),offset=location>>>8,count=location&255;
            long head=4096L*offset;
            if(offset<2||count==0||head+4096L*count>file.length())return false;
            file.seek(head);int length=file.readInt();int compression=file.readUnsignedByte();
            return length>1&&length<=4096L*count-4&&(compression&128)==0;
        }
    }
    private static void receipt(Path path,String marker)throws IOException{
        Path temp=Files.createTempFile(path.getParent(),".service-layout-",".tmp");
        try{
            Files.writeString(temp,marker,StandardCharsets.UTF_8);
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(temp);}
    }
}
