package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Durable reservation before delivery. A failed disk write must not consume the key. */
public final class RewardLedger {
    private final Path file;
    private final Set<String> paid=new LinkedHashSet<>();
    public RewardLedger(Path file) throws IOException {
        this.file=file;
        if(Files.exists(file)){
            for(String line:Files.readAllLines(file)){
                String key=line.strip();
                if(!key.isEmpty()) paid.add(key);
            }
        }
    }
    public boolean paid(String key){return paid.contains(key);}
    public boolean commit(String key) throws IOException {
        if(paid.contains(key))return false;
        Files.createDirectories(file.getParent());
        var tmp=Files.createTempFile(file.getParent(),"rewards-",".tmp");
        try {
            Files.write(tmp,java.util.stream.Stream.concat(paid.stream(),java.util.stream.Stream.of(key)).sorted().toList());
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
        paid.add(key);
        return true;
    }
    public int size(){return paid.size();}
}