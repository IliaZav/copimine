package me.copimine.endevent.runtime;

import me.copimine.endevent.HazardMutationJournal;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.util.BoundingBox;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/** Generation-owned terrain. Each slot is journaled before its first bounded write. */
public final class RiftRamTerrain {
    public static final int STRUCTURE_SLOTS = 5;
    public static final int FORGE_SLOTS = 3;
    private static final int CELLS_PER_TICK = 48;
    private static final int MAX_BATCH = 450;
    private static final String MUTATION = "RIFT_RAM_TERRAIN";

    public enum Progress { BUILDING, SOLID, FAILED }

    public record Cell(int x, int y, int z) {
        static Cell of(Location at) {
            return new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        }

        Block block(World world) {
            return world.getBlockAt(x, y, z);
        }

        boolean loaded(World world) {
            return y >= world.getMinHeight() && y < world.getMaxHeight()
                    && world.isChunkLoaded(x >> 4, z >> 4);
        }
    }

    private record Edit(Cell cell, BlockData original, BlockData expected) { }
    private record Occupancy(UUID world, Cell cell) { }
    private static final class Batch {
        final World world;
        final String event;
        final long generation;
        final List<Edit> edits;
        int written;
        boolean solid;

        Batch(World world, String event, long generation, List<Edit> edits) {
            this.world = world;
            this.event = event;
            this.generation = generation;
            this.edits = edits;
        }
    }

    private final Path directory;
    private final Logger log;
    private final Map<Integer, Batch> batches = new HashMap<>();
    private final Map<Occupancy, Integer> owned = new HashMap<>();

    public RiftRamTerrain(Path directory, Logger log) {
        this.directory = directory.resolve("rift-ram-terrain");
        this.log = log;
    }

    public boolean owns(Block block) {
        if (block == null) return false;
        return owned.containsKey(new Occupancy(block.getWorld().getUID(),
                new Cell(block.getX(), block.getY(), block.getZ())));
    }

    public boolean start(int slot, String event, long generation, World world, Map<Cell, Material> proposed) {
        if (!validSlot(slot) || batches.containsKey(slot) || proposed.isEmpty() || proposed.size() > MAX_BATCH)
            return false;
        var edits = new ArrayList<Edit>(proposed.size());
        var entries = new ArrayList<HazardMutationJournal.Entry>(proposed.size());
        for (var entry : proposed.entrySet()) {
            Cell cell = entry.getKey();
            if (!cell.loaded(world)) return false;
            Block block = cell.block(world);
            if (owns(block) || block.getState() instanceof TileState) return false;
            BlockData original = block.getBlockData();
            Material requested = entry.getValue();
            if (requested == Material.LAVA ? !excavatable(original.getMaterial()) : !original.getMaterial().isAir())
                return false;
            BlockData expected = requested.createBlockData();
            edits.add(new Edit(cell, original, expected));
            entries.add(new HazardMutationJournal.Entry(cell.x, cell.y, cell.z, original.getAsString(),
                    expected.getAsString(), MUTATION, world.getUID().toString(), event, generation));
        }
        HazardMutationJournal journal = journal(slot);
        if (!journal.prepare(event, generation, world.getName(), entries)) {
            log.warning("Rift Ram terrain prepare refused slot=" + slot + " reason=" + journal.lastFailure());
            return false;
        }
        track(slot, new Batch(world, event, generation, List.copyOf(edits)));
        return true;
    }

    public Progress advance(int slot, String event, long generation) {
        Batch batch = batches.get(slot);
        if (batch == null || !matches(batch, event, generation)) return Progress.FAILED;
        if (batch.solid) return Progress.SOLID;
        int finish = Math.min(batch.written + CELLS_PER_TICK, batch.edits.size());
        for (int i = batch.written; i < finish; i++) {
            Edit edit = batch.edits.get(i);
            if (!edit.cell.loaded(batch.world) || !edit.original.equals(edit.cell.block(batch.world).getBlockData())
                    || occupied(batch.world, edit.cell)) return Progress.FAILED;
        }
        for (int i = batch.written; i < finish; i++) {
            Edit edit = batch.edits.get(i);
            Block block = edit.cell.block(batch.world);
            block.setBlockData(edit.expected, false);
            if (!edit.expected.equals(block.getBlockData())) return Progress.FAILED;
        }
        batch.written = finish;
        if (finish < batch.edits.size()) return Progress.BUILDING;
        if (!journal(slot).markApplied()) return Progress.FAILED;
        batch.solid = true;
        return Progress.SOLID;
    }

    public boolean restore(int slot, String event, long generation) {
        Batch batch = batches.get(slot);
        return batch == null || matches(batch, event, generation) && restore(slot, batch);
    }

    public boolean recover() {
        boolean clean = true;
        for (int slot = 0; slot < STRUCTURE_SLOTS + FORGE_SLOTS; slot++) {
            HazardMutationJournal.Snapshot saved = journal(slot).load();
            if (!saved.valid()) {
                clean = false;
                continue;
            }
            if (saved.status() == HazardMutationJournal.Status.EMPTY
                    || saved.status() == HazardMutationJournal.Status.RESTORED) continue;
            World world = Bukkit.getWorld(saved.world());
            if (world == null || saved.entries().size() > MAX_BATCH) {
                clean = false;
                continue;
            }
            try {
                List<Edit> edits = new ArrayList<>();
                for (HazardMutationJournal.Entry entry : saved.entries()) {
                    if (!MUTATION.equals(entry.mutation()) || !world.getUID().toString().equals(entry.worldId())
                            || !saved.eventId().equals(entry.eventId()) || saved.generation() != entry.generation())
                        throw new IllegalStateException("Rift Ram terrain journal ownership mismatch");
                    edits.add(new Edit(new Cell(entry.x(), entry.floorY(), entry.z()),
                            Bukkit.createBlockData(entry.floorOriginal()), Bukkit.createBlockData(entry.webOriginal())));
                }
                Batch batch = new Batch(world, saved.eventId(), saved.generation(), List.copyOf(edits));
                track(slot, batch);
                clean &= restore(slot, batch);
            } catch (RuntimeException invalid) {
                log.warning("Rift Ram terrain recovery refused slot=" + slot + " reason=" + invalid.getMessage());
                clean = false;
            }
        }
        return clean;
    }

    private boolean restore(int slot, Batch batch) {
        // Validate the entire batch before restoration so a foreign mutation
        // leaves this ownership visible and retryable.
        for (Edit edit : batch.edits) {
            if (!edit.cell.loaded(batch.world)) return false;
            BlockData current = edit.cell.block(batch.world).getBlockData();
            if (current.equals(edit.original)) continue;
            if (!current.equals(edit.expected)) return false;
            if (edit.original.getMaterial().isSolid() && occupied(batch.world, edit.cell)) return false;
        }
        for (Edit edit : batch.edits) {
            Block block = edit.cell.block(batch.world);
            if (!edit.original.equals(block.getBlockData())) block.setBlockData(edit.original, false);
            if (!edit.original.equals(block.getBlockData())) return false;
        }
        if (!journal(slot).markRestored()) return false;
        batches.remove(slot);
        for (Edit edit : batch.edits)
            owned.remove(new Occupancy(batch.world.getUID(), edit.cell), slot);
        return true;
    }

    private void track(int slot, Batch batch) {
        batches.put(slot, batch);
        for (Edit edit : batch.edits) owned.put(new Occupancy(batch.world.getUID(), edit.cell), slot);
    }

    public static boolean excavatable(Material material) {
        return switch (material) {
            case END_STONE, END_STONE_BRICKS, DEEPSLATE_TILES, DEEPSLATE_BRICKS,
                    POLISHED_DEEPSLATE, COBBLED_DEEPSLATE, OBSIDIAN, BLACKSTONE,
                    POLISHED_BLACKSTONE, POLISHED_BLACKSTONE_BRICKS -> true;
            default -> false;
        };
    }

    private static boolean occupied(World world, Cell cell) {
        BoundingBox box = new BoundingBox(cell.x, cell.y, cell.z, cell.x + 1, cell.y + 1, cell.z + 1);
        return !world.getNearbyEntities(box,
                actor -> actor instanceof org.bukkit.entity.LivingEntity && actor.isValid() && !actor.isDead()).isEmpty();
    }

    private HazardMutationJournal journal(int slot) {
        return new HazardMutationJournal(directory.resolve(Integer.toString(slot)));
    }

    private static boolean validSlot(int slot) {
        return slot >= 0 && slot < STRUCTURE_SLOTS + FORGE_SLOTS;
    }

    private static boolean matches(Batch batch, String event, long generation) {
        return batch.event.equals(event) && batch.generation == generation;
    }
}
