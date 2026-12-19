package me.copimine.fabric.economy;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Appearance only: the registry identity, mining and all signed values remain owned by the bank. */
public final class ArAppearance {
    private static final Identifier NOTE=Identifier.fromNamespaceAndPath("copimine","ar_note");
    private ArAppearance(){}

    public static boolean isCurrency(ItemStack stack){
        return !stack.isEmpty()&&NOTE.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    public static Component title(){
        return Component.literal("АР").withStyle(s->s.withColor(ChatFormatting.AQUA).withItalic(false));
    }

    /** Read the existing visible denomination for the tooltip, never for authorization or credit. */
    public static Component denomination(ItemStack stack){
        var payload=stack.get(DataComponents.CUSTOM_DATA);
        if(payload==null)return null;
        long n=payload.copyTag().getLongOr("amount",0);
        if(n<1||n>1_000_000)return null;
        return Component.translatable("tooltip.copimine.ar_note_value",n)
            .withStyle(s->s.withColor(ChatFormatting.GRAY).withItalic(false));
    }
}
