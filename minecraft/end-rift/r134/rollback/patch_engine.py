from pathlib import Path
p=Path(__file__).parent/'src/me/copimine/fabric/moderation/GriefRollbackEngine.java'
s=p.read_text()
def sub(a,b):
 global s
 assert s.count(a)==1, (a[:70],s.count(a))
 s=s.replace(a,b)
# Keep legacy callbacks as a fallback for integrations invoking them outside vanilla action wrappers.
sub('private static final ThreadLocal<Boolean> INTERNAL_WRITE = ThreadLocal.withInitial(() -> Boolean.FALSE);',
'''private static final ThreadLocal<Boolean> INTERNAL_WRITE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<MutationBatch> MUTATION = new ThreadLocal<>();
    private static final int MAX_ACTION_MUTATIONS = MAX_ROLLBACK_BLOCKS;
    // Do not emit drops or run neighbor/on-place effects while restoring a historical snapshot.
    private static final int ROLLBACK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;''')
sub('if (Boolean.TRUE.equals(INTERNAL_WRITE.get())) return true;\n            if (inProtectedRift(level, pos)) return true;',
    'if (Boolean.TRUE.equals(INTERNAL_WRITE.get()) || MUTATION.get() != null) return true;\n            if (inProtectedRift(level, pos)) return true;')
sub('if (Boolean.TRUE.equals(INTERNAL_WRITE.get())) return;\n            if (inProtectedRift(level, pos)) return;',
    'if (Boolean.TRUE.equals(INTERNAL_WRITE.get()) || MUTATION.get() != null) return;\n            if (inProtectedRift(level, pos)) return;')
sub('            if (held.isEmpty()) return InteractionResult.PASS;',
    '            if (MUTATION.get() != null || held.isEmpty()) return InteractionResult.PASS;')
# Replace per-hit snapshot with action-scoped captures of every *real* mutation incl. vanilla neighboring updates.
sub('''    public static record BlastCapture(
        ServerLevel level, BlockPos pos, String actorUuid, String actorName,
        String tool, String beforeState, String beforeNbt
    ) {}''',
'''    public static final class MutationBatch {
        private final MutationBatch parent;
        private final ServerLevel level;
        private final String actorUuid, actorName, action, tool;
        private final long timeMs;
        private final Map<BlockPos, BlockSnap> before = new LinkedHashMap<>();
        private boolean overflow;
        private MutationBatch(ServerLevel level, String actorUuid, String actorName, String action, String tool) {
            this.parent = MUTATION.get();
            this.level = level;
            this.actorUuid = actorUuid;
            this.actorName = actorName;
            this.action = action;
            this.tool = tool;
            this.timeMs = System.currentTimeMillis();
        }
    }

    /** Vanilla action wrappers call this before any world edits. The mutation mixin captures actual writes,
     * including neighbor-driven removal of doors, carpets, torches and chest type transitions. */
    public static MutationBatch beginPlayerMutation(ServerLevel level, ServerPlayer player, ItemStack held,
                                                    BlockPos direct, boolean breaking) {
        if (level == null || player == null || Boolean.TRUE.equals(INTERNAL_WRITE.get())) return null;
        if (direct != null && inProtectedRift(level, direct)) return null;
        var current = MUTATION.get();
        if (current != null && current.level == level && current.actorUuid.equals(player.getUUID().toString()))
            return null; // Nested useItemOn -> useItem belongs to its outer action, not a second journal row.
        Item item = held == null || held.isEmpty() ? Items.AIR : held.getItem();
        String action = breaking ? "BREAK" : item == Items.LAVA_BUCKET ? "LAVA_POUR"
            : item == Items.WATER_BUCKET ? "WATER_POUR"
            : item instanceof FlintAndSteelItem || item instanceof FireChargeItem ? "FIRE_IGNITE"
            : item instanceof BlockItem || item instanceof BucketItem ? "PLACE" : "TOUCH";
        var batch = new MutationBatch(level, player.getUUID().toString(),
            player.getGameProfile().name(), action, itemName(held));
        MUTATION.set(batch);
        if (direct != null) captureMutation(level, direct);
        return batch;
    }

    /** Captures the first old state BEFORE a setBlock call, never reads or force-loads unrelated blocks. */
    public static void captureMutation(ServerLevel level, BlockPos pos) {
        MutationBatch batch = MUTATION.get();
        if (batch == null || batch.level != level || pos == null || Boolean.TRUE.equals(INTERNAL_WRITE.get())) return;
        if (!level.isLoaded(pos) || inProtectedRift(level, pos) || batch.before.containsKey(pos)) return;
        if (batch.before.size() >= MAX_ACTION_MUTATIONS) { batch.overflow = true; return; }
        BlockPos at = pos.immutable();
        batch.before.put(at, new BlockSnap(at, serializeState(level.getBlockState(at)),
            captureBlockEntitySnbt(level, level.getBlockEntity(at))));
    }

    public static void finishMutation(MutationBatch batch) {
        if (batch == null) return;
        if (MUTATION.get() != batch) throw new IllegalStateException("Grief mutation scope mismatch");
        if (batch.parent == null) MUTATION.remove(); else MUTATION.set(batch.parent);
        if (batch.overflow) System.err.println("COPIMINE_GRIEF_CAPTURE_OVERFLOW action=" + batch.action);
        for (BlockSnap old : batch.before.values()) {
            if (!batch.level.isLoaded(old.pos)) continue;
            String after = serializeState(batch.level.getBlockState(old.pos));
            if (old.stateStr.equals(after)) continue;
            String action = batch.action;
            if ("PLACE".equals(action)) {
                if (isAirState(after)) action = "BREAK";
                else if (shortBlock(old.stateStr).equals(shortBlock(after))) action = "TOUCH";
            }
            recordAt(batch.level, old.pos, batch.timeMs, batch.actorUuid, batch.actorName, action,
                old.stateStr, after, batch.tool, old.nbtStr);
        }
    }

    public static record BlastCapture(
        ServerLevel level, BlockPos pos, String actorUuid, String actorName,
        String tool, String beforeState, String beforeNbt, MutationBatch batch
    ) {}''')
sub('''        String nbt = captureBlockEntitySnbt(level, level.getBlockEntity(pos));
        return new BlastCapture(level, pos.immutable(), actorUuid, actorName, tool, serializeState(before), nbt);
    }

    public static void finishBlastCapture(BlastCapture cap) {
        if (cap == null || !cap.level.isLoaded(cap.pos)) return;
        BlockState after = cap.level.getBlockState(cap.pos);
        String afterStr = serializeState(after);
        if (cap.beforeState.equals(afterStr)) return;
        record(cap.level, cap.pos, cap.actorUuid, cap.actorName,
            "EXPLOSION", cap.beforeState, afterStr, cap.tool, cap.beforeNbt);
    }''',
'''        String nbt = captureBlockEntitySnbt(level, level.getBlockEntity(pos));
        var batch = new MutationBatch(level, actorUuid, actorName, "EXPLOSION", tool);
        MUTATION.set(batch);
        // Direct block entities may emit or clear contents before the first setBlock.
        BlockPos at = pos.immutable();
        batch.before.put(at, new BlockSnap(at, serializeState(before), nbt));
        return new BlastCapture(level, at, actorUuid, actorName, tool, serializeState(before), nbt, batch);
    }

    public static void finishBlastCapture(BlastCapture cap) {
        if (cap != null) finishMutation(cap.batch);
    }''')
# Precise chronological restoration; maintenance edits are legitimate historical world state,
# but they are not grief bursts.
sub('''                if ("RESTORE".equals(ev.action) || "UNDO".equals(ev.action)) continue;
                if (!dim.equals(ev.dim)) continue;''','''                if (!dim.equals(ev.dim)) continue;''')
sub('''                inZoneAllActors.add(ev);
                if (!ev.actorName.isEmpty()) actorsSet.add(ev.actorName);''','''                inZoneAllActors.add(ev);
                if ("RESTORE".equals(ev.action) || "UNDO".equals(ev.action)) continue;
                if (!ev.actorName.isEmpty()) actorsSet.add(ev.actorName);''')
start=s.index('        // Cluster events into 2-minute bursts')
end=s.index('        List<RollbackStep> steps = new ArrayList<>();',start)
s=s[:start]+'''        inZoneAllActors.sort(Comparator.comparingLong(GriefEvent::timeMs).thenComparingLong(GriefEvent::seq));

        // Display ordinary history as checkpoints, but choose the auto target from destructive
        // episodes only. Continuous building cannot glue a later TNT attack to construction.
        record Burst(long startMs, long endMs, List<GriefEvent> events, int score,
                     Map<String, Integer> actors, Map<String, Integer> tools) {}
        java.util.function.BiFunction<List<GriefEvent>,Long,List<Burst>> cluster = (events, gap) -> {
            List<Burst> result = new ArrayList<>();
            for (int i = 0; i < events.size();) {
                int end = i + 1;
                while (end < events.size() && events.get(end).timeMs - events.get(end-1).timeMs <= gap) end++;
                var group = List.copyOf(events.subList(i, end));
                Map<String,Integer> ba=new LinkedHashMap<>(), bt=new LinkedHashMap<>();
                int score=0;
                for (var ev : group) {
                    score += incidentWeight(ev);
                    if (!ev.actorName.isEmpty()) ba.merge(ev.actorName, 1, Integer::sum);
                    if (!ev.tool.isEmpty()) bt.merge(shortBlock(ev.tool), 1, Integer::sum);
                }
                result.add(new Burst(group.getFirst().timeMs, group.getLast().timeMs, group, score, ba, bt));
                i=end;
            }
            return result;
        };
        List<Burst> historyBursts = cluster.apply(inZone, 120_000L);
        List<Burst> destructiveBursts = cluster.apply(inZone.stream()
            .filter(ev -> ev.isDamage() || ev.isHazard()).toList(), 15_000L);
        Map<String,GriefEvent> latestOriginal = new HashMap<>();
        for (GriefEvent ev : inZone) latestOriginal.put(posKey(ev.dim,ev.x,ev.y,ev.z),ev);
        Burst bestBurst = null;
        int bestActiveScore = 0;
        // Prefer the latest meaningful incident (explosion, hazard or concentrated breaks).
        // If that incident is already repaired, do not resurrect an older unrelated building burst.
        Burst candidate = null;
        for (Burst b : destructiveBursts) {
            if (b.events.size() >= 3 || b.events.stream().anyMatch(ev ->
                "EXPLOSION".equals(ev.action) || ev.isHazard() || !ev.beforeNbt.isEmpty())) candidate=b;
        }
        if (candidate == null && !destructiveBursts.isEmpty()) candidate=destructiveBursts.getLast();
        for (Burst b : destructiveBursts) {
            if (b != candidate) continue;
            Map<String,GriefEvent> first = new LinkedHashMap<>();
            for (GriefEvent ev : b.events) first.putIfAbsent(posKey(ev.dim,ev.x,ev.y,ev.z),ev);
            int activeScore = 0;
            for (var entry : first.entrySet()) {
                GriefEvent ev=entry.getValue();
                GriefEvent latest=latestOriginal.get(entry.getKey());
                // A later original edit supersedes this historical damage; never choose an old
                // repaired burst merely because somebody rebuilt that block afterwards.
                if (latest != null && latest.timeMs > b.endMs) continue;
                if (differsFromBefore(level,ev)) activeScore += incidentWeight(ev);
            }
            if (activeScore > 0 && (activeScore > bestActiveScore ||
                (activeScore == bestActiveScore && (bestBurst == null || b.endMs > bestBurst.endMs)))) {
                bestBurst=b; bestActiveScore=activeScore;
            }
        }
        // Inclusive event timestamp is already the state *before* that event, and unlike -1s
        // cannot remove the user's legitimate placements in the second before the first TNT.
        long autoSpikeMs = bestBurst == null ? 0L : bestBurst.startMs;
        String spikeSummary = "";
        if (bestBurst != null) {
            String topActor=bestBurst.actors.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("?");
            String topTool=bestBurst.tools.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("");
            spikeSummary="Авто-всплеск: " + TS_FMT.format(Instant.ofEpochMilli(bestBurst.startMs))
                + " · " + bestBurst.events.size() + " разрушительных событий · " + topActor
                + (topTool.isEmpty() ? "" : " [" + topTool + "]");
        }

        long targetTimeMs = overrideTargetMs >= 0L ? overrideTargetMs : autoSpikeMs;
        List<GriefBlueprintWire.Checkpoint> checkpoints = new ArrayList<>();
        TreeMap<Long,Burst> allBursts = new TreeMap<>(Comparator.reverseOrder());
        for (var b : historyBursts) allBursts.put(b.startMs,b);
        for (var b : destructiveBursts) allBursts.put(b.startMs,b);
        if (bestBurst != null) allBursts.put(bestBurst.startMs,bestBurst);
        // Never omit the automatic candidate, even if there are many newer candidates.
        if (bestBurst != null) checkpoints.add(new GriefBlueprintWire.Checkpoint(bestBurst.startMs,
            topEntries(bestBurst.tools,2),topEntries(bestBurst.actors,2),bestBurst.events.size(),true));
        for (Burst b : allBursts.values()) {
            if (checkpoints.size() >= GriefBlueprintWire.MAX_CHECKPOINTS) break;
            if (bestBurst != null && b.startMs == bestBurst.startMs) continue;
            checkpoints.add(new GriefBlueprintWire.Checkpoint(b.startMs,topEntries(b.tools,2),
                topEntries(b.actors,2),b.events.size(),false));
        }

        // All-actor ALL mode reconstructs the actual history, including RESTORE/UNDO rows;
        // actor/mode-filtered previews use only the selected source actions.
        List<GriefEvent> snapshotSource = actorLow.isEmpty() && safeMode==Mode.ALL ? inZoneAllActors : inZone;
        Map<String, GriefEvent> earliestAfter = new LinkedHashMap<>();
        if (overrideTargetMs >= 0L || bestBurst != null) for (GriefEvent ev : snapshotSource) {
            if (ev.timeMs < targetTimeMs) continue;
            if (safeMode == Mode.DAMAGE && !ev.isDamage()) continue;
            if (safeMode == Mode.HAZARDS && !ev.isHazard() && !ev.isPlacement()) continue;
            earliestAfter.putIfAbsent(posKey(ev.dim,ev.x,ev.y,ev.z),ev);
        }

'''+s[end:]
# Only unchanged state/NBT is no-op; don't report phantom container restorations.
sub('''            boolean hasNbt = !ev.beforeNbt.isEmpty();
            if (curStr.equals(ev.beforeState) && !hasNbt) continue;''','''            boolean hasNbt = !ev.beforeNbt.isEmpty();
            if (!differsFromBefore(level,ev)) continue;''')
# helper before selected zone method
sub('''    public static RollbackResult rollbackSelectedZone(MinecraftServer server, ServerPlayer admin) {''',
'''    private static int incidentWeight(GriefEvent ev) {
        return ("EXPLOSION".equals(ev.action) ? 5 : ev.isHazard() ? 4 : ev.isDamage() ? 3 : 1)
            + (!ev.beforeNbt.isEmpty() ? 6 : 0);
    }

    private static boolean differsFromBefore(ServerLevel level, GriefEvent ev) {
        BlockPos bp=ev.pos();
        if (!level.isLoaded(bp) || inProtectedRift(level,bp)) return false;
        String current=serializeState(level.getBlockState(bp));
        if (isProtectedState(current) || isProtectedState(ev.beforeState) || isProtectedState(ev.afterState)) return false;
        if (!current.equals(ev.beforeState)) return true;
        return !ev.beforeNbt.isEmpty() && !ev.beforeNbt.equals(captureBlockEntitySnbt(level,level.getBlockEntity(bp)));
    }

    public static RollbackResult rollbackSelectedZone(MinecraftServer server, ServerPlayer admin) {''')
# Fix all three restore operations with exact state validation and no side effects.
assert s.count('Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE')==3
s=s.replace('Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE','ROLLBACK_FLAGS')
sub('''                    // Flag 2 (UPDATE_CLIENTS) + 16 (UPDATE_KNOWN_SHAPE) prevents popping adjacent fragile blocks mid-rollback!
                    lvl.setBlock(bp, target, ROLLBACK_FLAGS);''','''                    if (!cur.equals(target)) lvl.setBlock(bp, target, ROLLBACK_FLAGS);
                    if (!lvl.getBlockState(bp).equals(target)) {
                        undoBlocks.removeLast(); skipped++; continue;
                    }''')
sub('''                    level.setBlock(bp, target, ROLLBACK_FLAGS);
                    if (!st.targetNbt.isEmpty()''','''                    if (!cur.equals(target)) level.setBlock(bp, target, ROLLBACK_FLAGS);
                    if (!level.getBlockState(bp).equals(target)) {
                        undoBlocks.removeLast(); skipped++; continue;
                    }
                    if (!st.targetNbt.isEmpty()''')
sub('''                if (!lvl.isLoaded(bp)) { skipped++; continue; }
                BlockState target = parseState(ub.stateStr);
                if (target == null) { skipped++; continue; }
                String prevStr = serializeState(lvl.getBlockState(bp));
                lvl.setBlock(bp, target, ROLLBACK_FLAGS);''','''                if (!lvl.isLoaded(bp) || inProtectedRift(lvl,bp)) { skipped++; continue; }
                BlockState target = parseState(ub.stateStr);
                if (target == null || isProtectedState(ub.stateStr)) { skipped++; continue; }
                BlockState previous=lvl.getBlockState(bp);
                String prevStr=serializeState(previous);
                if (isProtectedState(prevStr)) { skipped++; continue; }
                String prevNbt=captureBlockEntitySnbt(lvl,lvl.getBlockEntity(bp));
                if (!previous.equals(target)) lvl.setBlock(bp, target, ROLLBACK_FLAGS);
                if (!lvl.getBlockState(bp).equals(target)) { skipped++; continue; }''')
sub('''"UNDO", prevStr, ub.stateStr, "undo:" + batch.targetName, "");''','''"UNDO", prevStr, ub.stateStr, "undo:" + batch.targetName, prevNbt);''')
# Timestamp display in player local timezone? Server emits its own timezone in chat; client uses local.
# Keep compatibility of actual numeric frame target; chat adds timezone explicitly to avoid confusion.
sub('''private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss").withZone(ZoneId.systemDefault());''',
'''private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss XXX").withZone(ZoneId.systemDefault());''')
# Avoid false semantic replacement when parser doesn't know a historical property/state.
sub('''        } catch (Throwable ignored) {
            int br = raw.indexOf('[');
            String base = br >= 0 ? raw.substring(0, br) : raw;
            Identifier id = Identifier.tryParse(base);
            if (id != null) {
                Block b = BuiltInRegistries.BLOCK.getValue(id);
                if (b != null) return b.defaultBlockState();
            }
            return null;
        }
    }

    private static String captureBlockEntitySnbt''','''        } catch (Throwable ignored) {
            // Invalid or removed block states must be skipped, not silently rewritten as defaults.
            // A legacy bare registry ID still parses normally via BlockStateParser.
            return null;
        }
    }

    private static String captureBlockEntitySnbt''')
sub('''            case "PLACE" -> "Поставил";''','''            case "PLACE" -> "Поставил";
            case "TOUCH" -> "Изменил состояние";''')
sub('''            + "Shift+ПКМ по блоку=история, Shift+ПКМ в воздух или /cmgrief ui=шкала времени."''',
'''            + "Shift+ПКМ по блоку=история, Shift+ПКМ в воздух или /cmgrief ui=шкала времени. /cmgrief clear — снять выделение."''')
p.write_text(s)
