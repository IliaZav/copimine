package me.copimine.fabric.brew;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Room Merge optimization for 20+ stills in a single hangar:
 *  - One bounded air BFS (max 224 blocks) per logical room.
 *  - Global round-robin budget (max 3 room scans per tick, refreshed every 50t or on block change).
 *  - Soft additive steam stacking curve so 20 stills smoke faster without 20x packet/particle spam.
 *  - Staggered explosion cascade queue (max 1 blast every 8 ticks).
 */
public final class BrewRoomManager {
    public static final int MAX_BFS_CELLS = 224;
    public static final int MAX_SCANS_PER_TICK = 3;
    public static final int REFRESH_INTERVAL = 50;
    public static final int MAX_RESIDUE = 24;
    public static final int CASCADE_GAP_TICKS = 8;

    public record Residue(BlockPos pos, byte face, long timestamp, String recipe) {}
    boolean changed;
    public Residue sample(ServerLevel level,BlockPos pos){
        for(var room:rooms.values())if(room.level==level){
            for(var it=room.residues.iterator();it.hasNext();){
                var r=it.next();
                if(!r.pos().equals(pos))continue;
                it.remove();changed=true;room.lastSentResidue=-1;
                return level.getBlockState(pos).isSolidRender()?r:null;
            }
        }
        return null;
    }
    private java.nio.file.Path ledger(net.minecraft.server.MinecraftServer server){
        return server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/copimine-brew-traces.tsv");
    }
    void save(net.minecraft.server.MinecraftServer server){
        if(!changed)return;
        var path=ledger(server);
        var text=new StringBuilder();
        for(var room:rooms.values())for(var mark:room.residues){
            text.append(room.level.dimension().identifier()).append('\t').append(room.id).append('\t')
                .append(mark.pos.asLong()).append('\t').append(mark.face).append('\t').append(mark.timestamp)
                .append('\t').append(mark.recipe).append('\n');
        }
        try{
            var tmp=path.resolveSibling("copimine-brew-traces.tmp");
            java.nio.file.Files.createDirectories(path.getParent());
            java.nio.file.Files.writeString(tmp,text);
            java.nio.file.Files.move(tmp,path,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            changed=false;
        }catch(java.io.IOException ex){System.err.println("Brew traces save failed: "+ex.getClass().getSimpleName());}
    }
    void restore(net.minecraft.server.MinecraftServer server){
        var path=ledger(server);
        if(!java.nio.file.Files.isRegularFile(path))return;
        try(var lines=java.nio.file.Files.lines(path)){
            for(var line:lines.limit(32768).toList()){
                String[] t=line.split("\t");
                if(t.length!=6||t[5].length()>128)continue;
                for(var w:server.getAllLevels())if(w.dimension().identifier().toString().equals(t[0])){
                    long id=Long.parseLong(t[1]);
                    var pos=BlockPos.of(Long.parseLong(t[2]));
                    var r=rooms.computeIfAbsent(id,k->new Room(id,w,pos));
                    if(r.level!=w||r.residues.size()>=MAX_RESIDUE)continue;
                    r.residues.add(new Residue(pos,Byte.parseByte(t[3]),Long.parseLong(t[4]),t[5]));
                }
            }
        }catch(java.io.IOException|NumberFormatException ex){System.err.println("Brew traces unavailable: "+ex.getClass().getSimpleName());}
    }

    public record PendingBlast(ServerLevel level, BlockPos pos, float power, boolean fullMoonshine, long executeAtTick) {}

    public static final class Room {
        public final long id;
        public final ServerLevel level;
        public final Set<BlockPos> cells = new HashSet<>();
        public final Set<BlockPos> stillAnchors = new HashSet<>();
        public final List<BlockPos> exhausts = new ArrayList<>();
        public final List<Byte> exhaustTypes = new ArrayList<>();
        public final List<Residue> residues = new ArrayList<>();
        public int minX, minY, minZ, maxX, maxY, maxZ, ceilingY;
        long traceStamp;String traceRecipe=BrewPalette.RAW_ID;
        public int volume = 24;
        public float ventFactor = 0.08f;
        public float density = 0f;
        public int mixTint = 0x6AA86D;
        public long lastScanTick = -1000;
        public long lastSentTick = -1000;
        public float lastSentDensity = -1f;
        public int lastSentResidue = -1;
        public boolean dirty = true;

        Room(long id, ServerLevel level, BlockPos seed) {
            this.id = id;
            this.level = level;
            this.minX = this.maxX = seed.getX();
            this.minY = this.maxY = seed.getY();
            this.minZ = this.maxZ = seed.getZ();
            this.ceilingY = seed.getY() + 3;
        }

        public boolean containsWorldPoint(double x, double y, double z) {
            return x >= minX - 0.5 && x <= maxX + 1.5
                && y >= minY - 0.5 && y <= maxY + 1.5
                && z >= minZ - 0.5 && z <= maxZ + 1.5;
        }

        public BrewWire.RoomFrame toFrame() {
            var resPos = new ArrayList<BlockPos>(residues.size());
            var resFace = new ArrayList<Byte>(residues.size());
            for (Residue r : residues) {
                resPos.add(r.pos);
                resFace.add(r.face);
            }
            return new BrewWire.RoomFrame(
                id, minX, minY, minZ, maxX, maxY, maxZ, ceilingY,
                density, ventFactor, mixTint, stillAnchors.size(),
                List.copyOf(exhausts), List.copyOf(exhaustTypes), resPos, resFace
            );
        }
    }

    /** Pure-logic room scan result usable directly in headless tests without ticking a whole server. */
    public record ScanMetrics(
        long canonicalId,
        Set<BlockPos> cells,
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ,
        int ceilingY,
        int volume,
        float ventFactor,
        int skyOpenings
    ) {}

    public static ScanMetrics scanEnclosure(Level level, BlockPos origin, List<BrewGraph.Exhaust> exhausts) {
        BlockPos seed = origin.above();
        if (!BrewGraph.isAirPassable(level, seed)) {
            seed = origin;
            for (Direction d : Direction.values()) {
                BlockPos alt = origin.relative(d);
                if (BrewGraph.isAirPassable(level, alt)) { seed = alt; break; }
            }
        }
        var visited = new LinkedHashSet<BlockPos>(MAX_BFS_CELLS);
        var queue = new ArrayDeque<BlockPos>();
        visited.add(seed.immutable());
        queue.add(seed.immutable());

        int minX = seed.getX(), maxX = seed.getX();
        int minY = seed.getY(), maxY = seed.getY();
        int minZ = seed.getZ(), maxZ = seed.getZ();
        int skyOpenings = 0;
        long bestId = seed.asLong();

        while (!queue.isEmpty() && visited.size() < MAX_BFS_CELLS) {
            BlockPos cur = queue.poll();
            int x = cur.getX(), y = cur.getY(), z = cur.getZ();
            if (x < minX) minX = x; if (x > maxX) maxX = x;
            if (y < minY) minY = y; if (y > maxY) maxY = y;
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
            long pk = cur.asLong();
            if (pk < bestId) bestId = pk;

            // Record sky opening and do NOT spill the BFS out into the open sky above the roof hole!
            if (y >= origin.getY() + 1 && isOpenToSky(level, cur)) {
                skyOpenings++;
                continue;
            }
            for (Direction d : Direction.values()) {
                if (visited.size() >= MAX_BFS_CELLS) break;
                BlockPos n = cur.relative(d);
                if (visited.contains(n)) continue;
                // Keep enclosure localized around origin (hangar radius <= 12, vertical -3..+8)
                if (Math.abs(n.getX() - origin.getX()) > 12 || Math.abs(n.getZ() - origin.getZ()) > 12) continue;
                if (n.getY() < origin.getY() - 3 || n.getY() > origin.getY() + 8) continue;
                if (BrewGraph.isAirPassable(level, n)) {
                    visited.add(n.immutable());
                    queue.add(n.immutable());
                }
            }
        }

        int vol = Math.max(8, visited.size());
        // Vent factor: natural seepage + sky holes in roof/walls + explicit pipe exhausts.
        float vent = 0.03f;
        if (skyOpenings > 0) {
            vent += Math.min(0.68f, 0.24f + skyOpenings * 0.075f);
        }
        // Very wide open BFS reaching MAX_BFS_CELLS means open cavern/hangar air volume.
        if (visited.size() >= MAX_BFS_CELLS) {
            vent += 0.16f;
        }
        for (BrewGraph.Exhaust e : exhausts) {
            if (e.kind() == BrewGraph.EXHAUST_OUTDOOR) vent += 0.42f;
            else if (e.kind() == BrewGraph.EXHAUST_WATER) vent += 0.34f;
        }
        vent = Math.clamp(vent, 0.02f, 0.92f);
        return new ScanMetrics(bestId, visited, minX, minY, minZ, maxX, maxY, maxZ, maxY + 1, vol, vent, skyOpenings);
    }

    /** True only if no solid roof block sits above pos within 24 blocks (immune to stale heightmaps). */
    public static boolean isOpenToSky(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockPos.MutableBlockPos m = pos.mutable();
        for (int dy = 1; dy <= 24; dy++) {
            m.setY(pos.getY() + dy);
            if (!level.hasChunkAt(m)) return false;
            BlockState bs = level.getBlockState(m);
            if (!bs.isAir() && !BrewGraph.isAirPassable(level, m)) return false;
        }
        return true;
    }

    /** Soft additive curve for 20+ stills: noticeably denser than 1 still, bounded without explosion of fog rate. */
    public static float combinedSteamRate(float sumStillRates, int stillCount, int volumeBlocks) {
        if (stillCount <= 0 || sumStillRates <= 0f) return 0f;
        float damped = sumStillRates / (1.0f + 0.08f * Math.max(0, stillCount - 1));
        float volScale = 1.0f / (float) Math.sqrt(Math.max(9.0, volumeBlocks / 18.0));
        return damped * volScale;
    }

    /** Step density in [0..1] over dtSeconds; tuned so a cramped closed cellar hits ~0.65-0.80 in ~16-20 s, open roofs clear cleanly. */
    public static float stepDensity(float current, float combinedRate, float ventFactor, float dtSeconds) {
        float inflow = combinedRate * 0.115f * dtSeconds;
        float removal=.017f+ventFactor*.30f+(combinedRate<=.001f?.052f:0);
        float outflow=current*(float)(1.-Math.exp(-removal*dtSeconds));
        return Math.clamp(current + inflow - outflow, 0f, 1f);
    }

    private final Map<Long, Room> rooms = new LinkedHashMap<>();
    private final Map<BlockPos, Long> anchorToRoom = new HashMap<>();
    private final ArrayDeque<Long> scanQueue = new ArrayDeque<>();
    private final ArrayDeque<PendingBlast> blastQueue = new ArrayDeque<>();
    private long nextBlastAllowedTick = 0;

    public Collection<Room> rooms() { return rooms.values(); }

    public Room roomForAnchor(BlockPos anchor) {
        Long id = anchorToRoom.get(anchor);
        return id == null ? null : rooms.get(id);
    }

    public void enqueueBlast(ServerLevel level, BlockPos pos, float power, boolean fullMoonshine, long nowTick) {
        blastQueue.add(new PendingBlast(level, pos.immutable(), power, fullMoonshine, nowTick));
    }

    public PendingBlast pollReadyBlast(long nowTick) {
        if (blastQueue.isEmpty() || nowTick < nextBlastAllowedTick) return null;
        nextBlastAllowedTick = nowTick + CASCADE_GAP_TICKS;
        return blastQueue.poll();
    }

    public int queuedBlastCount() { return blastQueue.size(); }

    /** Assigns an active still to an existing overlapping room (Room Merge!) or creates a new logical room. */
    public Room attachOrMerge(ServerLevel level, BlockPos anchor, List<BrewGraph.Exhaust> exhausts, long nowTick) {
        Long existingId = anchorToRoom.get(anchor);
        if (existingId != null && rooms.containsKey(existingId)) {
            Room r = rooms.get(existingId);
            r.stillAnchors.add(anchor);
            return r;
        }
        // Check if any existing room in the same level shares continuous air with this still (fast Room Merge for big hangars!).
        BlockPos probe = anchor.above();
        for (Room r : rooms.values()) {
            if (r.level != level) continue;
            boolean direct = r.cells.contains(probe) || r.cells.contains(anchor)
                || (r.containsWorldPoint(anchor.getX(), anchor.getY(), anchor.getZ()) && sharesAirWithin(level, anchor, r));
            boolean corridor = !direct && nearRoom(r, probe) && hasAirCorridor(level, probe, r);
            if (direct || corridor) {
                r.stillAnchors.add(anchor);
                anchorToRoom.put(anchor, r.id);
                r.minX = Math.min(r.minX, probe.getX());
                r.maxX = Math.max(r.maxX, probe.getX());
                r.minZ = Math.min(r.minZ, probe.getZ());
                r.maxZ = Math.max(r.maxZ, probe.getZ());
                r.minY = Math.min(r.minY, probe.getY());
                r.maxY = Math.max(r.maxY, probe.getY());
                r.dirty = true;
                if (!scanQueue.contains(r.id)) scanQueue.addLast(r.id);
                return r;
            }
        }
        ScanMetrics m = scanEnclosure(level, anchor, exhausts);
        Room existing = rooms.get(m.canonicalId);
        if (existing != null && existing.level == level) {
            existing.stillAnchors.add(anchor);
            anchorToRoom.put(anchor, existing.id);
            applyMetrics(existing, m, nowTick);
            return existing;
        }
        Room room = new Room(m.canonicalId, level, anchor);
        room.stillAnchors.add(anchor);
        applyMetrics(room, m, nowTick);
        rooms.put(room.id, room);
        anchorToRoom.put(anchor, room.id);
        return room;
    }

    private static boolean nearRoom(Room r, BlockPos p) {
        return p.getX() >= r.minX - 10 && p.getX() <= r.maxX + 10
            && p.getY() >= r.minY - 3 && p.getY() <= r.maxY + 3
            && p.getZ() >= r.minZ - 10 && p.getZ() <= r.maxZ + 10;
    }

    private static boolean hasAirCorridor(ServerLevel level, BlockPos from, Room room) {
        if (room.cells.isEmpty()) return false;
        BlockPos target = null;
        double best = Double.MAX_VALUE;
        for (BlockPos c : room.cells) {
            double d = c.distSqr(from);
            if (d < best) { best = d; target = c; }
        }
        if (target == null || best > 16.0 * 16.0) return false;
        int steps = Math.max(1, (int) Math.ceil(Math.sqrt(best) * 2.0));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int x = (int) Math.round(from.getX() + (target.getX() - from.getX()) * t);
            int y = (int) Math.round(from.getY() + (target.getY() - from.getY()) * t);
            int z = (int) Math.round(from.getZ() + (target.getZ() - from.getZ()) * t);
            if (!BrewGraph.isAirPassable(level, new BlockPos(x, y, z))) return false;
        }
        return true;
    }

    private static boolean sharesAirWithin(ServerLevel level, BlockPos anchor, Room room) {
        BlockPos a = anchor.above();
        if (room.cells.contains(a)) return true;
        for (Direction d : Direction.values()) {
            if (room.cells.contains(a.relative(d))) return true;
        }
        return false;
    }

    private static void applyMetrics(Room room, ScanMetrics m, long nowTick) {
        room.cells.clear();
        room.cells.addAll(m.cells);
        int minX = m.minX, minY = m.minY, minZ = m.minZ;
        int maxX = m.maxX, maxY = m.maxY, maxZ = m.maxZ;
        for (BlockPos a : room.stillAnchors) {
            minX = Math.min(minX, a.getX()); maxX = Math.max(maxX, a.getX());
            minY = Math.min(minY, a.getY()); maxY = Math.max(maxY, a.getY() + 1);
            minZ = Math.min(minZ, a.getZ()); maxZ = Math.max(maxZ, a.getZ());
        }
        room.minX = minX; room.minY = minY; room.minZ = minZ;
        room.maxX = maxX; room.maxY = maxY; room.maxZ = maxZ;
        room.ceilingY = Math.max(m.ceilingY, maxY + 1);
        room.volume = Math.max(m.volume, (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1));
        room.ventFactor = m.ventFactor;
        room.lastScanTick = nowTick;
        room.dirty = false;
    }

    public void detachStill(BlockPos anchor) {
        Long id = anchorToRoom.remove(anchor);
        if (id == null) return;
        Room r = rooms.get(id);
        if (r != null) r.stillAnchors.remove(anchor);
    }

    public void markDirtyNear(ServerLevel level, BlockPos pos) {
        for (Room r : rooms.values()) {
            if (r.level != level) continue;
            if (pos.getX() >= r.minX - 2 && pos.getX() <= r.maxX + 2
                && pos.getY() >= r.minY - 2 && pos.getY() <= r.maxY + 2
                && pos.getZ() >= r.minZ - 2 && pos.getZ() <= r.maxZ + 2) {
                r.dirty = true;
                if (!scanQueue.contains(r.id)) scanQueue.addFirst(r.id);
            }
        }
    }

    public int washResidueNear(ServerLevel level, BlockPos pos) {
        int removed = 0;
        for (Room r : rooms.values()) {
            if (r.level != level) continue;
            int before = r.residues.size();
            r.residues.removeIf(res -> res.pos.distManhattan(pos) <= 2);
            removed += before - r.residues.size();
        }
        if(removed>0)changed=true;
        return removed;
    }

    /** Round-robin refresh of up to MAX_SCANS_PER_TICK rooms. Returns number of BFS scans performed. */
    public int refreshBudget(long nowTick, java.util.function.Function<BlockPos, List<BrewGraph.Exhaust>> exhaustLookup) {
        for (Room r : rooms.values()) {
            if(r.stillAnchors.isEmpty()&&r.density<.01f&&!r.residues.isEmpty())continue;
            if ((r.dirty || nowTick - r.lastScanTick >= REFRESH_INTERVAL) && !scanQueue.contains(r.id)) {
                scanQueue.addLast(r.id);
            }
        }
        int scanned = 0;
        while (scanned < MAX_SCANS_PER_TICK && !scanQueue.isEmpty()) {
            Long id = scanQueue.pollFirst();
            Room r = rooms.get(id);
            if (r == null) continue;
            if (r.stillAnchors.isEmpty() && r.density <= 0.01f && r.residues.isEmpty()) {
                rooms.remove(id);
                continue;
            }
            var exList = new ArrayList<BrewGraph.Exhaust>();
            r.exhausts.clear();
            r.exhaustTypes.clear();
            for (BlockPos a : r.stillAnchors) {
                var e = exhaustLookup.apply(a);
                if (e != null) {
                    exList.addAll(e);
                    for (BrewGraph.Exhaust item : e) {
                        if (r.exhausts.size() < 12) {
                            r.exhausts.add(item.pos());
                            r.exhaustTypes.add(item.kind());
                        }
                    }
                }
            }
            BlockPos seed = r.stillAnchors.isEmpty()
                ? new BlockPos((r.minX + r.maxX) / 2, r.minY + 1, (r.minZ + r.maxZ) / 2)
                : r.stillAnchors.iterator().next();
            ScanMetrics m = scanEnclosure(r.level, seed, exList);
            applyMetrics(r, m, nowTick);
            scanned++;
        }
        return scanned;
    }

    /** Deposits soot/condensation on an interior solid wall/ceiling face touching the room air. */
    public void maybeDepositResidue(Room room, Random rng) {
        if (room.residues.size() >= MAX_RESIDUE || room.cells.isEmpty() || room.density < 0.42f) return;
        int target = rng.nextInt(room.cells.size());
        BlockPos air = null;
        int i = 0;
        for (BlockPos c : room.cells) {
            if (i++ == target) { air = c; break; }
        }
        if (air == null) return;
        // Prefer ceiling and upper walls first (steam condenses up high!).
        Direction[] dirs = { Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST };
        Direction chosen = dirs[rng.nextInt(dirs.length)];
        BlockPos solid = air.relative(chosen);
        if (!room.level.hasChunkAt(solid)) return;
        BlockState bs = room.level.getBlockState(solid);
        if (bs.isAir() || !bs.isSolidRender()) return;
        byte face = (byte) chosen.getOpposite().get3DDataValue();
        for (Residue existing : room.residues) {
            if (existing.pos.equals(solid) && existing.face == face) return;
        }
        room.residues.add(new Residue(solid.immutable(),face,room.traceStamp>0?room.traceStamp:System.currentTimeMillis(),room.traceRecipe));
        changed=true;
    }

    public void pruneIdleRooms() {
        rooms.entrySet().removeIf(e -> {
            Room r = e.getValue();
            return r.stillAnchors.isEmpty() && r.density <= 0.005f && r.residues.isEmpty();
        });
    }

    public void clear() {
        rooms.clear();
        anchorToRoom.clear();
        scanQueue.clear();
        blastQueue.clear();
    }
}
