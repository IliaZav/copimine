package me.copimine.fabric.narcotics;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.ItemLore;

/** Tests game item components against an actual released/fixed Laboratory. No real catalog. */
public final class AlchemyIngredientContract {
    private static Method resolver;
    private static void expect(String name, ItemStack stack, String expected) throws Exception {
        var actual = (String) resolver.invoke(null, stack);
        System.out.printf("ALCHEMY_ITEM %s expected=%s actual=%s%n",name,expected,actual);
        if(!expected.equals(actual)) throw new AssertionError(name+" improperly treated as ingredient: "+actual);
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        Items.STICK.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE,64).build());
        Items.POTION.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE,1).build());
        var materials=Laboratory.class.getDeclaredField("MATERIALS"); materials.setAccessible(true);
        @SuppressWarnings("unchecked") var allowed=(Set<String>)materials.get(null);
        allowed.addAll(Set.of("stick","gunpowder","potion_speed","potion_weakness"));
        resolver=Laboratory.class.getDeclaredMethod("ingredient",ItemStack.class); resolver.setAccessible(true);
        ItemStack ordinary=new ItemStack(Items.STICK,64);
        ItemStack lore=ordinary.copy(); lore.set(DataComponents.LORE,new ItemLore(List.of(Component.literal("Private keepsake"))));
        ItemStack decorated=ordinary.copy(); decorated.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE,true);
        ItemStack named=ordinary.copy(); named.set(DataComponents.CUSTOM_NAME,Component.literal("Named keepsake"));
        var speed=PotionContents.createItemStack(Items.POTION,Potions.SWIFTNESS);
        var weakness=PotionContents.createItemStack(Items.POTION,Potions.WEAKNESS);
        var customized=speed.copy(); customized.set(DataComponents.POTION_CONTENTS,
                new PotionContents(Potions.SWIFTNESS).withEffectAdded(new MobEffectInstance(MobEffects.REGENERATION,20)));
        var pretty=speed.copy(); pretty.set(DataComponents.LORE,new ItemLore(List.of(Component.literal("Private potion"))));
        var rejected=new ArrayList<String>();
        for (var entry: List.of(new Check("ordinary64",ordinary,"stick"),new Check("named",named,""),
                new Check("decorated_lore",lore,""),new Check("decorated_glint",decorated,""),
                new Check("standard_speed",speed,"potion_speed"),new Check("standard_weakness",weakness,"potion_weakness"),
                new Check("extra_potion_effect",customized,""), new Check("decorated_potion",pretty,""),
                new Check("long_speed",PotionContents.createItemStack(Items.POTION,Potions.LONG_SWIFTNESS),""))) {
            try{expect(entry.name,entry.stack,entry.expected);}catch(AssertionError bad){rejected.add(entry.name);}
        }
        if(!rejected.isEmpty())throw new AssertionError("Rejected test cases: "+rejected);
        System.out.println("ALCHEMY_INGREDIENT_CONTRACT_PASS canonicalVanilla=true protectsCustomComponents=true baselinePotions=true");
    }
    private record Check(String name,ItemStack stack,String expected){}
}
