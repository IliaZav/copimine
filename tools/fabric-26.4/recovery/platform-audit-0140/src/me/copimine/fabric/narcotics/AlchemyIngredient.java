package me.copimine.fabric.narcotics;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

/** Wire-independent item identity. Neither this class nor the client knows the formula catalog. */
public final class AlchemyIngredient {
    private AlchemyIngredient() {}

    static String ordinaryKey(Item item) {
        var key=BuiltInRegistries.ITEM.getKey(item);
        var path=key.getPath();
        return key.getNamespace().equals("minecraft") && item!=Items.AIR && item.getDefaultMaxStackSize()>1
                && !path.endsWith("bundle") && !path.contains("shulker_box")?path:"";
    }

    public static String key(ItemStack stack) {
        if(stack.isEmpty())return "";
        if(stack.is(Items.POTION)) {
            // The one expected patch is the base PotionContents. Never silently consume extra effects or item metadata.
            if(!stack.getComponentsPatch().forget(k->k==DataComponents.POTION_CONTENTS).isEmpty())return "";
            var contents=stack.get(DataComponents.POTION_CONTENTS);
            if(new PotionContents(Potions.SWIFTNESS).equals(contents))return "potion_speed";
            if(new PotionContents(Potions.WEAKNESS).equals(contents))return "potion_weakness";
            return "";
        }
        return stack.getComponentsPatch().isEmpty()?ordinaryKey(stack.getItem()):"";
    }
}
