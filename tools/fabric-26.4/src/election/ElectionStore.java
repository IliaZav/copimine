package me.copimine.fabric.election;

import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

final class ElectionStore {
    private ElectionStore(){}

    static Properties read(Path file)throws IOException{
        var state=new Properties();
        try(var in=Files.newInputStream(file)){
            state.load(in);
        }catch(NoSuchFileException missing){
            // A fresh server has no election state yet.
        }
        return state;
    }

    static void write(Path file,Properties state)throws IOException{
        Files.createDirectories(file.getParent());
        var temp=Files.createTempFile(file.getParent(),"election-",".tmp");
        try{
            try(var channel=FileChannel.open(temp,StandardOpenOption.WRITE)){
                state.store(Channels.newOutputStream(channel),"CopiMine election");
                channel.force(true);
            }
            Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException|RuntimeException failure){
            try{Files.deleteIfExists(temp);}
            catch(IOException cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
    }
}
