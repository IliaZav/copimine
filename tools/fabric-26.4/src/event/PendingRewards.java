package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Durable queue for rewards earned by registered participants, online or offline.
 * Entries are keyed by the same idempotency key as the reward ledger, so a
 * duplicate award attempt cannot add a second copy to the queue.
 */
public final class PendingRewards {
    public record Stack(String material, int count) {}
    public record Entry(UUID player, String key, List<Stack> stacks) {}

    private final Path file;
    private final Set<String> delivering=new HashSet<>();
    // A crash between granting the items and saving the inventory needs reconciliation, not automatic replay.
    public boolean reserve(String key)throws IOException{
        if(!pending.containsKey(key) || !delivering.add(key))return false;
        try{save();return true;}catch(IOException failure){delivering.remove(key);throw failure;}
    }
    public boolean needsReview(String key){return delivering.contains(key);}
    private final LinkedHashMap<String, Entry> pending = new LinkedHashMap<>();

    public PendingRewards(Path file) throws IOException {
        this.file = file;
        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String trimmed = line.strip();
                if (trimmed.isEmpty()) continue;
                String[] parts = trimmed.split("\t", -1);
                if (parts.length != 3 && !(parts.length==4 && parts[3].equals("DELIVERING"))) throw new IOException("Invalid pending reward row");
                String key = parts[0];
                if(parts.length==4)delivering.add(key);
                UUID player;
                try { player = UUID.fromString(parts[1]); }
                catch (IllegalArgumentException e) { throw new IOException("Invalid pending reward player", e); }
                List<Stack> stacks = new ArrayList<>();
                if (!parts[2].isEmpty()) {
                    for (String token : parts[2].split(",")) {
                        String[] item = token.split(":", 2);
                        if (item.length != 2) throw new IOException("Invalid pending reward stack");
                        int count;
                        try { count = Integer.parseInt(item[1]); }
                        catch (NumberFormatException e) { throw new IOException("Invalid pending reward count", e); }
                        if (count <= 0) throw new IOException("Invalid pending reward amount");
                        stacks.add(new Stack(item[0], count));
                    }
                }
                pending.put(key, new Entry(player, key, List.copyOf(stacks)));
            }
        }
    }

    public boolean contains(String key) { return pending.containsKey(key); }
    public int size() { return pending.size(); }

    public void queue(UUID player, String key, List<Stack> stacks) throws IOException {
        if (pending.containsKey(key)) return;
        if (stacks.isEmpty()) return;
        pending.put(key, new Entry(player, key, List.copyOf(stacks)));
        try { save(); }
        catch (IOException failure) { pending.remove(key); throw failure; }
    }

    /** Persist the actual items before marking this award earned, for online and offline players. */
    boolean queueAward(RewardLedger ledger, UUID player, String key, List<Stack> stacks) throws IOException {
        if(ledger.paid(key) || stacks.isEmpty())return false;
        queue(player,key,stacks);
        return ledger.commit(key);
    }

    public List<Entry> forPlayer(UUID player) {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : pending.values())
            if (entry.player().equals(player)) result.add(entry);
        return result;
    }

    public boolean complete(String key) throws IOException {
        Entry entry = pending.remove(key);
        if (entry == null) return false;
        try { save(); }
        catch (IOException failure) { pending.put(key, entry); throw failure; }
        delivering.remove(key);
        return true;
    }

    private void save() throws IOException {
        Files.createDirectories(file.getParent());
        StringBuilder out = new StringBuilder();
        for (Entry entry : pending.values()) {
            out.append(entry.key()).append('\t').append(entry.player()).append('\t');
            for (int i = 0; i < entry.stacks().size(); i++) {
                if (i > 0) out.append(',');
                Stack stack = entry.stacks().get(i);
                out.append(stack.material()).append(':').append(stack.count());
            }
            if(delivering.contains(entry.key()))out.append("\tDELIVERING");
            out.append('\n');
        }
        Path tmp = Files.createTempFile(file.getParent(), "pending-", ".tmp");
        try {
            Files.writeString(tmp, out.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
