package me.copimine.fabric.narcotics;

import java.util.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/** Clean package-level bridge so me.copimine.fabric.brew reuses existing RecipeBook & NarcoticsModule items. */
public final class BrewRecipeBridge {
    private BrewRecipeBridge() {}

    public record MatchResult(String id, int errors, boolean wrongHeat, int seconds, int yieldLimit, boolean known) {}

    public static String ingredientKey(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        String k = AlchemyIngredient.key(stack);
        return k == null ? "" : k;
    }

    public static boolean hasCatalog() {
        Laboratory lab = NarcoticsModule.laboratory();
        return lab != null;
    }

    public static ItemLike itemFor(String id) {
        if (id == null || id.isEmpty()) return null;
        return NarcoticsModule.ITEMS.get(id);
    }

    public static Set<String> knownIds() {
        return NarcoticsModule.ITEMS.keySet();
    }

    /** Matches 3..6 ingredient keys against live RecipeBook if loaded; falls back cleanly to raw brew. */
    public static MatchResult match(List<String> keys, boolean soulMode) {
        if (keys == null || keys.size() < 3) {
            return new MatchResult("", 0, false, 45, 2, false);
        }
        try {
            Laboratory lab = NarcoticsModule.laboratory();
            if (lab == null) return new MatchResult("", 0, false, 45, 2, false);
            var field = Laboratory.class.getDeclaredField("book");
            field.setAccessible(true);
            RecipeBook book = (RecipeBook) field.get(lab);
            if (book == null) return new MatchResult("", 0, false, 45, 2, false);
            RecipeBook.Catalog cat = book.snapshot();
            if (cat == null) return new MatchResult("", 0, false, 45, 2, false);
            var set = new LinkedHashSet<String>();
            for (String k : keys) {
                if (k != null && !k.isEmpty() && set.size() < 6) set.add(k);
            }
            if (set.size() < 3) return new MatchResult("", 0, false, 45, 2, false);
            RecipeBook.Result r = RecipeBook.match(cat, set, soulMode);
            if (r == null || r.id() == null || r.id().isEmpty()) {
                return new MatchResult("", r == null ? 0 : r.errors(), r != null && r.wrongHeat(), 45, 2, false);
            }
            RecipeBook.Recipe rec = cat.recipes().get(r.id());
            int secs = rec == null ? 50 : Math.clamp(rec.seconds(), 20, 180);
            int lim = rec == null ? 2 : Math.clamp(rec.yieldLimit(), 1, 6);
            return new MatchResult(r.id(), r.errors(), r.wrongHeat(), secs, lim, true);
        } catch (Throwable t) {
            return new MatchResult("", 0, false, 45, 2, false);
        }
    }

    public static ItemStack createProduct(String id, int count) {
        if (id != null && !id.isEmpty()) {
            ItemLike it = NarcoticsModule.ITEMS.get(id);
            if (it instanceof Item item) {
                return new ItemStack(item, Math.max(1, count));
            }
        }
        return ItemStack.EMPTY;
    }
}
