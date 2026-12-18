package me.copimine.fabric.items;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.item.Item;

/** Native event-only identities. Never a renamed vanilla item. */
public final class EventItems {
    public static final Item CHARGE=Registry.register(BuiltInRegistries.ITEM,
            ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("copimine","rift_charge")),
            new ChargeItem(new Item.Properties().stacksTo(64)
                    .setId(ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("copimine","rift_charge")))
                    .rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final Item NOTE=item("ar_note",1);
    public static final Item SEAL=item("rift_seal",1);
    private static Item item(String name,int stack){
        var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("copimine",name));
        return Registry.register(BuiltInRegistries.ITEM,key,new Item(new Item.Properties().stacksTo(stack)
                .setId(key).rarity(net.minecraft.world.item.Rarity.EPIC)));
    }
    public static void register(){}
}