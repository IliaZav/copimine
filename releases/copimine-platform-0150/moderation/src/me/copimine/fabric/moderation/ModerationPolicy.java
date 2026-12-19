package me.copimine.fabric.moderation;

import java.util.*;
import java.util.regex.Pattern;

final class ModerationPolicy {
    enum Edit { BREAK, PLACE, TOUCH, RESTORE_PENDING, RESTORE_APPLIED, RESTORE_FAILED }
    enum Penalty { WARN, KICK, TEMPBAN, BAN, UNBAN }
    enum Outcome { INTENT, APPLIED, FAILED }
    static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    // No containers, fluids, falling blocks, doors, attachments, redstone, or multiblock updates.
    static final Set<String> STABLE = Set.of("air", "cave_air", "void_air", "stone", "smooth_stone",
        "cobblestone", "mossy_cobblestone", "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks",
        "chiseled_stone_bricks", "bricks", "dirt", "coarse_dirt", "andesite", "diorite", "granite",
        "polished_andesite", "polished_diorite", "polished_granite", "blackstone", "polished_blackstone",
        "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "deepslate_bricks",
        "cracked_deepslate_bricks", "deepslate_tiles", "cracked_deepslate_tiles", "tuff", "polished_tuff",
        "tuff_bricks", "calcite", "end_stone", "end_stone_bricks", "netherrack", "nether_bricks",
        "red_nether_bricks", "sandstone", "cut_sandstone", "smooth_sandstone", "red_sandstone",
        "smooth_red_sandstone", "obsidian", "crying_obsidian", "quartz_bricks", "smooth_quartz", "purpur_block",
        "glass", "oak_planks", "spruce_planks", "birch_planks", "jungle_planks", "acacia_planks",
        "dark_oak_planks", "mangrove_planks", "cherry_planks", "bamboo_planks", "bamboo_mosaic",
        "crimson_planks", "warped_planks", "pale_oak_planks", "terracotta",
        "white_concrete", "light_gray_concrete", "gray_concrete", "black_concrete", "brown_concrete",
        "red_concrete", "orange_concrete", "yellow_concrete", "lime_concrete", "green_concrete",
        "cyan_concrete", "light_blue_concrete", "blue_concrete", "purple_concrete", "magenta_concrete", "pink_concrete");
    static final Set<String> STABLE_AXIS = Set.of(
        "oak_log","spruce_log","birch_log","jungle_log","acacia_log","dark_oak_log","mangrove_log","cherry_log","pale_oak_log",
        "oak_wood","spruce_wood","birch_wood","jungle_wood","acacia_wood","dark_oak_wood","mangrove_wood","cherry_wood","pale_oak_wood",
        "crimson_stem","warped_stem","crimson_hyphae","warped_hyphae","quartz_pillar","purpur_pillar","basalt","polished_basalt");
    static final Set<String> INERT_NEIGHBORS = Set.of("minecraft:grass_block","minecraft:podzol","minecraft:mycelium","minecraft:dirt_path");
    static final int MAX_RESTORE = 32, MAX_RADIUS = 12, MAX_ROWS_AT_POS = 24;
    static final long PREVIEW_TICKS = 20 * 30;
    record Key(String dimension, int x, int y, int z) {
        boolean valid() { return id(dimension) && Math.abs((long)x) < 30_000_000L && Math.abs((long)z) < 30_000_000L && y >= -4096 && y <= 4096; }
        boolean near(Key c,int r) { return dimension.equals(c.dimension) && Math.abs(x-c.x) <= r && Math.abs(y-c.y) <= r && Math.abs(z-c.z) <= r; }
    }
    record Change(long seq, long time, Key key, Edit edit, String actor, String name, String before, String after,
                  boolean safe, long related) {
        boolean valid() {
            return seq > 0 && time > 0 && key != null && key.valid() && edit != null &&
                text(actor,36) && text(name,32) && text(before,384) && text(after,384) &&
                related>=0 && (!safe || stable(before) && stable(after));
        }
        boolean attributable() { return edit==Edit.PLACE || edit==Edit.BREAK; }
    }
    record Case(long seq, long time, String caseId, String actor, String subject, String subjectName,
                Penalty penalty, Outcome outcome, long expires, String reason) {
        boolean valid() {
            return seq>0 && time>0 && text(caseId,36) && text(actor,36) &&
                text(subject,36) && text(subjectName,32) && penalty!=null && outcome!=null && expires>=0 &&
                text(reason,180) && !reason.isBlank();
        }
    }
    record Restore(Key key, long observed, String current, String original) {
        boolean compatible(Change tip, String actual) {
            return tip != null && tip.seq == observed && tip.safe && current.equals(tip.after)
                && current.equals(actual) && stable(original);
        }
    }
    static Optional<Restore> plan(List<Change> newestFirst,String actor,long since) {
        if (newestFirst.isEmpty()) return Optional.empty();
        var top = newestFirst.getFirst();
        if (!canPlan(top,actor,since)) return Optional.empty();
        var oldest = top;
        for (int i=1;i<newestFirst.size();i++) {
            var next = newestFirst.get(i);
            if (!next.key.equals(top.key) || next.seq>=oldest.seq || !canPlan(next,actor,since)
                || !oldest.before.equals(next.after)) break;
            oldest = next;
        }
        return top.after.equals(oldest.before) ? Optional.empty()
            : Optional.of(new Restore(top.key,top.seq,top.after,oldest.before));
    }
    private static boolean canPlan(Change row,String actor,long since) {
        return row.attributable() && row.safe && row.time>=since && row.actor.equals(actor);
    }
    static boolean stable(String state) {
        if(state==null||!state.startsWith("minecraft:"))return false;
        String path=state.substring(10);
        if(STABLE.contains(path))return true;
        int split=path.indexOf('[');
        if(split<0)return false;
        String named=path.substring(0,split),mode=path.substring(split);
        return (STABLE_AXIS.contains(named)||named.startsWith("stripped_")&&STABLE_AXIS.contains(named.substring(9)))
            && Set.of("[axis=x]","[axis=y]","[axis=z]").contains(mode);
    }
    static boolean id(String s) { return s!=null && s.length()<=128 && ID.matcher(s).matches(); }
    static boolean text(String s,int n) { return s!=null && s.length()<=n && s.codePoints().noneMatch(cp->Character.isISOControl(cp)||Character.getType(cp)==Character.FORMAT); }
    static String reason(String input) {
        String s=input==null?"":input.strip();
        if (!text(s,180) || s.length()<5) throw new IllegalArgumentException("Укажи причину от 5 до 180 символов.");
        return s;
    }
}
