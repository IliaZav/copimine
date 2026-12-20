package me.copimine.photomap;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.saveddata.maps.MapId;

public class BundleTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var provider=net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(provider)
            .forEach(entry->entry.apply());
        var bundle=new ItemStack(Items.BUNDLE);
        assert bundle.get(DataComponents.BUNDLE_CONTENTS).isEmpty();
        var contents=new BundleContents.Mutable();
        for(int i=63;i>=0;i--){
            var item=new ItemStack(Items.FILLED_MAP);
            item.set(DataComponents.MAP_ID,new MapId(i));
            assert contents.tryInsert(item)==1: "Rejected map "+i;
        }
        bundle.set(DataComponents.BUNDLE_CONTENTS,contents.toImmutable());
        assert bundle.get(DataComponents.BUNDLE_CONTENTS).size()==64;
        var empty=new ItemStack(Items.MAP,4);
        assert empty.copyWithCount(0).isEmpty()&&empty.getCount()==4;
        assert ItemStack.isSameItemSameComponents(empty,new ItemStack(Items.MAP));
        System.out.println("PASS: real vanilla item components, 64 distinct maps in an empty bundle");
    }
}
