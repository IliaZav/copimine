package me.copimine.photomap;

import com.mojang.serialization.Codec;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

final class PhotoIndex extends SavedData {
    private static final int WORLD_LIMIT=20_000;
    private final Map<String,Integer> byAsset;
    private static final Codec<PhotoIndex> CODEC=Codec.unboundedMap(Codec.STRING,Codec.INT)
        .xmap(PhotoIndex::new,v->v.byAsset);
    private static final SavedDataType<PhotoIndex> TYPE=new SavedDataType<>(
        Identifier.fromNamespaceAndPath("copimine","photo_map_index"),()->new PhotoIndex(Map.of()),CODEC,null);
    private PhotoIndex(Map<String,Integer> from){ byAsset=new HashMap<>(from); }

    static ItemStack print(ServerLevel level, PhotoService.Asset asset,byte[] pixels){
        var world=level.getServer().overworld();
        var index=world.getDataStorage().computeIfAbsent(TYPE);
        var known=index.byAsset.get(asset.id());
        MapId id=known==null?null:new MapId(known);
        var old=id==null?null:world.getMapData(id);
        // If a shutdown left either index or map missing or unrelated, never return somebody else's map.
        if(old==null || !old.locked || !Arrays.equals(pixels,old.colors)){
            if(!index.byAsset.containsKey(asset.id()) && index.byAsset.size()>=WORLD_LIMIT)
                throw new IllegalStateException("Photo map index limit");
            id=world.getFreeMapId();
            var map=MapItemSavedData.createFresh(0,0,(byte)0,false,false,world.dimension()).locked();
            System.arraycopy(pixels,0,map.colors,0,pixels.length);
            map.setDirty();
            world.setMapData(id,map);
            index.byAsset.put(asset.id(),id.id());
            index.setDirty();
        }
        var result=new ItemStack(Items.FILLED_MAP);
        result.set(DataComponents.MAP_ID,id);
        result.set(DataComponents.CUSTOM_NAME,Component.literal(asset.title()));
        return result;
    }
}
