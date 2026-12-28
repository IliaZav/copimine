package me.copimine.fabric.narcotics;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Package-local live recipe reader so Copper Golem operators automatically follow admin alchemy.json recipes. */
public final class BrewCatalogLookup {
    private BrewCatalogLookup() {}

    public static List<List<String>> enabledRecipes(boolean soulMode) {
        var out = new ArrayList<List<String>>();
        try {
            Laboratory lab = NarcoticsModule.laboratory();
            if (lab == null) return out;
            Field f = Laboratory.class.getDeclaredField("book");
            f.setAccessible(true);
            RecipeBook book = (RecipeBook) f.get(lab);
            if (book == null) return out;
            RecipeBook.Catalog cat = book.snapshot();
            if (cat == null || cat.recipes() == null) return out;
            for (RecipeBook.Recipe rec : cat.recipes().values()) {
                if (rec == null || !rec.enabled() || rec.nether() != soulMode) continue;
                if (rec.ingredients() != null && rec.ingredients().size() >= 3) {
                    out.add(List.copyOf(rec.ingredients()));
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }
}
