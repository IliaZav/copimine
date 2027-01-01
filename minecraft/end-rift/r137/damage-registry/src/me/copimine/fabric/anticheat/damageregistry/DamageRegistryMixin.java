package me.copimine.fabric.anticheat.damageregistry;
import java.util.*;
import me.copimine.fabric.anticheat.DamageRegistrySnapshot;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.protocol.nbt.*;
import com.github.retrooper.packetevents.wrapper.configuration.server.WrapperConfigServerRegistryData.RegistryElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Known-pack optimization may omit custom damage payload NBT. PacketEvents has no static entries for these.
 * Fill only the internal decoder's input (not the outbound packet) from the exact native definition and ordinal.
 * Definitions supplied on the wire, all vanilla entries, all other registries and normal decoder path are untouched.
 */
@Mixin(targets="com.github.retrooper.packetevents.util.mappings.SynchronizedRegistriesHandler$RegistryEntry",remap=false)
public abstract class DamageRegistryMixin {
    @Shadow public abstract ResourceLocation getRegistryKey();
    @ModifyVariable(method="createFromElements",at=@At("HEAD"),argsOnly=true,ordinal=0,require=1,remap=false)
    private List<RegistryElement> copimine$restoreKnownPackDamageData(List<RegistryElement> entries){
        if(!"minecraft:damage_type".equals(getRegistryKey().toString())) return entries;
        List<RegistryElement> copied=null;
        for(int ordinal=0;ordinal<entries.size();ordinal++){
            RegistryElement entry=entries.get(ordinal);
            if(entry.getData()!=null)continue;
            String name=entry.getId().toString();
            if(!DamageRegistrySnapshot.NAMES.contains(name))continue;
            var row=DamageRegistrySnapshot.lookup(name);
            if(row==null||row.rawId()!=ordinal){
                System.err.println("COPIMINE_PE_DAMAGE_MAPPING_MISMATCH "+name+" ordinal="+ordinal);
                continue;
            }
            NBTCompound data=new NBTCompound();
            data.setTag("message_id",new NBTString(row.messageId()));
            data.setTag("scaling",new NBTString(row.scaling()));
            data.setTag("exhaustion",new NBTFloat(row.exhaustion()));
            data.setTag("effects",new NBTString(row.effects()));
            data.setTag("death_message_type",new NBTString(row.deathMessageType()));
            if(copied==null)copied=new ArrayList<>(entries);
            copied.set(ordinal,new RegistryElement(entry.getId(),data));
        }
        return copied==null?entries:copied;
    }
}
