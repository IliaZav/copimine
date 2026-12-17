package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Write the full plan first. Recovery only removes an unchanged block of the recorded type. */
public final class BlockJournal {
    private static final Map<String,Block> ALLOWED=Map.of("magma",Blocks.MAGMA_BLOCK,
            "glass",Blocks.TINTED_GLASS,"obsidian",Blocks.CRYING_OBSIDIAN,
            "blackstone",Blocks.POLISHED_BLACKSTONE,"bricks",Blocks.POLISHED_BLACKSTONE_BRICKS,
            "ns",me.copimine.fabric.platform.PlatformBlocks.RIFT_NS,"ew",me.copimine.fabric.platform.PlatformBlocks.RIFT_EW,
            "rim",Blocks.OBSIDIAN,"rune",Blocks.AMETHYST_BLOCK);
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
    private final Map<BlockPos,String> plan=new LinkedHashMap<>();
    private final Path file;
    private ServerLevel level;

    public BlockJournal(Path file){this.file=file;}
    public boolean place(ServerLevel world,BlockPos pos,BlockState state){
        if(level!=null && world!=level)throw new IllegalArgumentException("mixed dimensions");
        if(!world.hasChunkAt(pos) || !world.getBlockState(pos).is(Blocks.AIR))return false;
        String id=ALLOWED.entrySet().stream().filter(e->e.getValue().defaultBlockState()==state)
                .findFirst().orElseThrow().getKey();
        level=world;
        return plan.putIfAbsent(pos.immutable(),id)==null;
    }
    public void save() throws IOException {
        if(plan.isEmpty())return;
        if(Files.exists(file))throw new IOException("Unresolved arena journal");
        Files.createDirectories(file.getParent());
        var lines=new ArrayList<String>();
        lines.add("V2 "+level.dimension().identifier());
        plan.forEach((p,id)->lines.add(p.getX()+" "+p.getY()+" "+p.getZ()+" "+id));
        var tmp=Files.createTempFile(file.getParent(),"arena-",".tmp");
        try{
            Files.write(tmp,lines);
            try(var channel=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)){channel.force(true);}
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(tmp);}
        for(var e:plan.entrySet()){
            var pos=e.getKey();
            if(!level.getBlockState(pos).is(Blocks.AIR)
                    || !level.setBlock(pos,ALLOWED.get(e.getValue()).defaultBlockState(),FLAGS))
                throw new IOException("Arena placement failed at "+pos);
        }
    }
    public boolean owns(ServerLevel world,BlockPos pos){return world==level && plan.containsKey(pos);}
    void peel(ServerLevel world,BlockPos pos){
        var id=plan.get(pos);
        if(level==world && id!=null && world.getBlockState(pos)==ALLOWED.get(id).defaultBlockState()
                && !world.setBlock(pos,Blocks.AIR.defaultBlockState(),FLAGS))
            throw new IllegalStateException("Rift arch removal failed");
    }
    public void restore(ServerLevel world) {
        if(level!=null && level!=world)throw new IllegalStateException("wrong journal dimension");
        recoverAir(world,file);
        plan.clear();
    }
    public static void recoverAir(ServerLevel world,Path file){
        if(Files.notExists(file))return;
        try {
            var lines=Files.readAllLines(file);
            if(!lines.isEmpty() && !lines.getFirst().equals("V2 "+world.dimension().identifier()))
                throw new IOException("Legacy or foreign journal: manual reconciliation required");
            if(lines.size()>4097)throw new IOException("Unbounded arena journal");
            var changes=new LinkedHashMap<BlockPos,Block>();
            for(int i=1;i<lines.size();i++){
                var a=lines.get(i).split(" ");
                if(a.length!=4 || !ALLOWED.containsKey(a[3]))throw new IOException("Unknown arena entry");
                var pos=new BlockPos(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]));
                if(!world.hasChunkAt(pos) || changes.putIfAbsent(pos,ALLOWED.get(a[3]))!=null)
                    throw new IOException("Unavailable or duplicate position "+pos);
            }
            for(var e:changes.entrySet()){
                if(world.getBlockState(e.getKey())!=e.getValue().defaultBlockState())continue;
                if(!world.setBlock(e.getKey(),Blocks.AIR.defaultBlockState(),FLAGS))
                    throw new IOException("Cannot restore "+e.getKey());
            }
            Files.delete(file);
        }catch(IOException|NumberFormatException e){
            throw new IllegalStateException("Preserved unresolved arena journal "+file,e);
        }
    }
}
