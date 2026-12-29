package me.copimine.fabric.anticheat;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.*;
import com.github.retrooper.packetevents.protocol.component.*;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes.ItemAttribute;
import com.github.retrooper.packetevents.protocol.mapper.MappedEntity;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.world.states.type.StateType;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.util.mappings.IRegistry;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/**
 * Fabric 26.4 / PacketEvents 2.15.2: native custom items are appended beyond the vanilla ID table.
 * PE reads both outbound and inbound stacks via its per-user registry (not ItemTypes.getById's fallback).
 * Add only actual server-registered items and their native default components. Never cancel packet events,
 * alter packet bytes, skip checks, weaken sanctions, or grant an exception for an arbitrary unknown ID.
 *
 * The overlay is immutable and scoped to the exact server protocol. It retains any existing registry
 * mapping; new configurations are checked again before the first play packet. Native default components
 * are encoded with the actual Minecraft registry and decoded with the PE component codec, not guessed.
 */
public final class PacketEventsItemRegistryBridge {
    private static volatile Overlay installed;
    private PacketEventsItemRegistryBridge() {}

    public static void install(MinecraftServer server) {
        ClientVersion version=PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
        if(version!=ClientVersion.V_26_4) throw new IllegalStateException("CopiMine PE registry bridge: unexpected protocol "+version);
        try { NativeServiceBlockRegistry.install(server); }
        catch(ReflectiveOperationException|RuntimeException failure){
            if(!NativeServiceBlockRegistry.fallbackSafe())throw new IllegalStateException("Native service block map failed to restore safely",failure);
            // Original R115 behavior remains: unsupported BlockItems are denied, all checks still active.
            System.out.println("COPIMINE_PE_BLOCK_BRIDGE_UNAVAILABLE originalBlockItemDeny=true reason="+failure.getClass().getSimpleName());
        }
        Overlay snapshot=create(server,version);
        installed=snapshot;
        PacketEvents.getAPI().getEventManager().registerListener(new PacketListenerAbstract(PacketListenerPriority.LOWEST) {
            @Override public void onUserConnect(UserConnectEvent event){attach(event.getUser());}
            @Override public void onUserLogin(UserLoginEvent event){attach(event.getUser());}
            @Override public void onPacketSend(PacketSendEvent event){attach(event.getUser());}
            @Override public void onPacketReceive(PacketReceiveEvent event){attach(event.getUser());}
        });
        System.out.println("COPIMINE_PE_ITEM_BRIDGE_READY items="+snapshot.byId.size()+" vanillaVerified="+snapshot.vanillaCount);
    }

    /** Test and diagnostics use precisely the same production registry, never a separate fake map. */
    public static IRegistry<ItemType> registry(){Overlay result=installed;if(result==null)throw new IllegalStateException("PE bridge not initialized");return result;}

    public static boolean canIssue(ItemStack stack) {
        if(stack==null||stack.isEmpty())return false;
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if(id==null)return false;
        if(id.getNamespace().equals("minecraft"))return true;
        Overlay snapshot=installed;
        return snapshot!=null&&snapshot.getById(snapshot.version,BuiltInRegistries.ITEM.getId(stack.getItem()))!=null;
    }

    @SuppressWarnings("unchecked")
    private static void attach(User user) {
        Overlay snapshot=installed;
        if(user==null||snapshot==null||user.getClientVersion()!=snapshot.version)return;
        IRegistry<?> current=user.getRegistry(snapshot.getRegistryKey(),snapshot.version);
        if(current instanceof Overlay existing&&existing.byId==snapshot.byId)return;
        IRegistry<ItemType> delegate=current==null?ItemTypes.getRegistry():(IRegistry<ItemType>)current;
        user.putRegistry(snapshot.withDelegate(delegate));
    }

    private static Overlay create(MinecraftServer server,ClientVersion version) {
        Map<Integer,NativeType> ids=new LinkedHashMap<>(); Map<String,NativeType> names=new LinkedHashMap<>();
        var vanilla=ItemTypes.getRegistry(); int verified=0;
        for(Item item:BuiltInRegistries.ITEM) {
            var id=BuiltInRegistries.ITEM.getKey(item); int raw=BuiltInRegistries.ITEM.getId(item);
            ItemType existing=vanilla.getById(version,raw);
            if(id.getNamespace().equals("minecraft")) {
                if(existing==null||!existing.getName().toString().equals(id.toString()))throw new IllegalStateException("PE/native vanilla item mapping mismatch: "+id+" #"+raw);
                verified++;continue;
            }
            // Exactly native server registry, not client-reported names/IDs.
            if(existing!=null&&!existing.getName().toString().equals(id.toString()))throw new IllegalStateException("PE/custom item collision: "+id+" #"+raw);
            if(existing!=null)continue;
            // PE has no supported runtime block-state mapping API for 26.4. Do not invent a vanilla collision shape.
            if(item instanceof BlockItem block&&StateTypes.getByName(BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString())==null){
                System.err.println("COPIMINE_PE_BLOCK_MAPPING_REQUIRED "+id);continue;
            }
            NativeType type=new NativeType(version,item,raw,id.toString(),components(server,item,version),attributes(item));
            if(ids.put(raw,type)!=null||names.put(id.toString(),type)!=null)throw new IllegalStateException("duplicate native item "+id);
        }
        if(ids.isEmpty())throw new IllegalStateException("Native CopiMine registry empty");
        Overlay overlay=new Overlay(version,vanilla,Map.copyOf(ids),Map.copyOf(names),verified);
        for(NativeType item:ids.values()) {
            var remain=item.nativeItem.getCraftingRemainder();
            if(remain!=null&&remain.item()!=null&&remain.item().value()!=net.minecraft.world.item.Items.AIR){
                String remainder=BuiltInRegistries.ITEM.getKey(remain.item().value()).toString();
                item.remainder=overlay.getByName(version,remainder);
                if(item.remainder==null)throw new IllegalStateException("Unresolved native craft remainder "+remainder);
            }
            if(item.nativeItem instanceof BlockItem block){
                String b=BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString();
                item.placed=StateTypes.getByName(b);
                if(item.placed==null)throw new IllegalStateException("Unresolved native block mapping "+b);
            }
        }
        return overlay;
    }

    private static StaticComponentMap components(MinecraftServer server,Item item,ClientVersion version) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),server.registryAccess());
        try {
            DataComponentPatch.STREAM_CODEC.encode(buf,DataComponentPatch.builder().set(item.components()).build());
            var wrap=PacketWrapper.createDummyWrapper(version);wrap.setBuffer(buf);
            var map=PatchableComponentMap.read(wrap,StaticComponentMap.EMPTY,false);
            if(buf.readableBytes()!=0)throw new IllegalStateException("Unread native default components: "+BuiltInRegistries.ITEM.getKey(item));
            Map<ComponentType<?>,Object> values=new HashMap<>();
            for(var patch:map.getPatches().entrySet())patch.getValue().ifPresent(v->values.put(patch.getKey(),v));
            return new StaticComponentMap(Map.copyOf(values));
        } finally {buf.release();}
    }

    private static Set<ItemAttribute> attributes(Item item) {
        EnumSet<ItemAttribute> a=EnumSet.noneOf(ItemAttribute.class);var holder=item.builtInRegistryHolder();var c=item.components();
        if(holder.is(ItemTags.SWORDS))a.add(ItemAttribute.SWORD);if(holder.is(ItemTags.AXES))a.add(ItemAttribute.AXE);
        if(holder.is(ItemTags.PICKAXES))a.add(ItemAttribute.PICKAXE);if(holder.is(ItemTags.SHOVELS))a.add(ItemAttribute.SHOVEL);if(holder.is(ItemTags.HOES))a.add(ItemAttribute.HOE);
        if(c.has(DataComponents.FOOD))a.add(ItemAttribute.EDIBLE);if(c.has(DataComponents.JUKEBOX_PLAYABLE))a.add(ItemAttribute.MUSIC_DISC);
        var resistant=c.get(DataComponents.DAMAGE_RESISTANT);if(resistant!=null&&resistant.types().unwrapKey().filter(x->x.equals(DamageTypeTags.IS_FIRE)).isPresent())a.add(ItemAttribute.FIRE_RESISTANT);
        return Set.copyOf(a);
    }

    private static final class NativeType implements ItemType {
        final ClientVersion version;final Item nativeItem;final int id,amount,durability;final ResourceLocation name;
        final StaticComponentMap components;final Set<ItemAttribute> attributes;ItemType remainder;StateType placed;
        NativeType(ClientVersion version,Item item,int id,String name,StaticComponentMap components,Set<ItemAttribute> attributes){
            this.version=version;this.nativeItem=item;this.id=id;this.name=new ResourceLocation(name);this.components=components;this.attributes=attributes;
            var stack=new ItemStack(item);this.amount=stack.getMaxStackSize();this.durability=stack.getMaxDamage();
        }
        @Override public ResourceLocation getName(){return name;}
        @Override public int getId(ClientVersion v){return v==version?id:-1;}
        @Override public int getMaxAmount(){return amount;}
        @Override public int getMaxDurability(){return durability;}
        @Override public ItemType getCraftRemainder(){return remainder;}
        @Override public StateType getPlacedType(){return placed;}
        @Override public Set<ItemAttribute> getAttributes(){return attributes;}
        @Override public StaticComponentMap getComponents(){return components;}
        @Override public StaticComponentMap getComponents(ClientVersion v){return v==version?components:StaticComponentMap.EMPTY;}
        @Override public boolean equals(Object other){return other instanceof NativeType t&&t.version==version&&t.id==id&&t.name.equals(name);}
        @Override public int hashCode(){return Objects.hash(version,id,name);}
        @Override public String toString(){return name.toString();}
    }

    private static final class Overlay implements IRegistry<ItemType> {
        final ClientVersion version;final IRegistry<ItemType> delegate;final Map<Integer,NativeType> byId;final Map<String,NativeType> byName;final int vanillaCount;
        Overlay(ClientVersion v,IRegistry<ItemType> delegate,Map<Integer,NativeType> ids,Map<String,NativeType> names,int vanillaCount){this.version=v;this.delegate=delegate;this.byId=ids;this.byName=names;this.vanillaCount=vanillaCount;}
        Overlay withDelegate(IRegistry<ItemType> d){return d==delegate?this:new Overlay(version,d,byId,byName,vanillaCount);}
        @Override public ItemType getByName(String n){NativeType result=byName.get(n);return result!=null?result:delegate.getByName(n);}
        @Override public ItemType getByName(ClientVersion v,String n){NativeType result=v==version?byName.get(n):null;return result!=null?result:delegate.getByName(v,n);}
        @Override public ItemType getById(ClientVersion v,int id){NativeType result=v==version?byId.get(id):null;return result!=null?result:delegate.getById(v,id);}
        @Override public int getId(MappedEntity entity,ClientVersion v){NativeType entry=v==version?byName.get(entity.getName().toString()):null;return entry!=null?entry.id:delegate.getId(entity,v);}
        @Override public Collection<ItemType> getEntries(){List<ItemType> entries=new ArrayList<>(delegate.getEntries());entries.addAll(byId.values());return List.copyOf(entries);}
        @Override public int size(){return delegate.size()+byId.size();}
        @Override public ResourceLocation getRegistryKey(){return delegate.getRegistryKey();}
    }
}
