package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Exactly-once award ledger. A key is committed only after the award has been
 * inserted into the player's inventory by the caller. Replaying a generation
 * can never pay twice.
 */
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
        if(!paid.add(key)) return false;
        Files.createDirectories(file.getParent());
        var tmp=Files.createTempFile(file.getParent(),"rewards-",".tmp");
        try {
            Files.write(tmp,paid.stream().sorted().toList());
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
        return true;
    }
    public int size(){return paid.size();}
}