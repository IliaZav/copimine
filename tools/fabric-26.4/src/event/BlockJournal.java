package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Write journal for arena construction. Only air may be replaced. The original
 * states are restored at the end of the encounter, after a failure and after a
 * restart through the persisted coordinate list (those positions were air by
 * contract). Player blocks are never overwritten.
 */
public final class BlockJournal {
    private final Map<BlockPos,BlockState> original=new LinkedHashMap<>();
    private final Path file;
    public BlockJournal(Path file){this.file=file;}
    public boolean place(ServerLevel world,BlockPos pos,BlockState state) {
        var old=world.getBlockState(pos);
        if(!old.isAir()) return false;
        if(!world.setBlock(pos,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE)) return false;
        original.putIfAbsent(pos.immutable(),old);
        return true;
    }
    public void mark(ServerLevel world,BlockPos pos){
        var old=world.getBlockState(pos);
        if(old.isAir()) original.putIfAbsent(pos.immutable(),old);
    }
    public int size(){return original.size();}
    public void save() throws IOException {
        Files.createDirectories(file.getParent());
        var lines=new ArrayList<String>();
        for(var p:original.keySet()) lines.add(p.getX()+" "+p.getY()+" "+p.getZ());
        var tmp=Files.createTempFile(file.getParent(),"journal-",".tmp");
        try {
            Files.write(tmp,lines);
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }
    public void restore(ServerLevel world) {
        var air=Blocks.AIR.defaultBlockState();
        for(var e:original.entrySet()) world.setBlock(e.getKey(),e.getValue()==null?air:e.getValue(),
                Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        original.clear();
        try{Files.deleteIfExists(file);}catch(IOException ignored){}
    }
    /** Recovery path: the journal only ever contains positions that were air. */
    public static void recoverAir(ServerLevel world,Path file){
        if(Files.notExists(file)) return;
        try {
            for(String line:Files.readAllLines(file)){
                var p=line.split(" ");
                if(p.length!=3) continue;
                var pos=new BlockPos(Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2]));
                world.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
            }
            Files.deleteIfExists(file);
        } catch(Exception ignored) {}
    }
}