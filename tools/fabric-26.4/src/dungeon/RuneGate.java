package me.copimine.fabric.dungeon;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class RuneGate {
    private static final ResourceKey<Block> KEY=ResourceKey.create(Registries.BLOCK,
            Identifier.fromNamespaceAndPath("copimine","rune_gate"));
    public static final Block PANEL=new Block(BlockBehaviour.Properties.of().setId(KEY)
            .strength(-1,3600000).noLootTable().pushReaction(PushReaction.IMMOVEABLE).lightLevel(state->9));
    public static void register(){Registry.register(BuiltInRegistries.BLOCK,KEY,PANEL);}
}
