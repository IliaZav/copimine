package me.copimine.fabric;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.projectile.arrow.Arrow;

/** W6 presentation on vanilla's hidden synced name, not a new type, packet, or potion. */
public enum SiegeArrowVisual {
    GUARD("copimine.internal.siege_arrow.guard"),
    TRIPLE("copimine.internal.siege_arrow.triple"),
    BOLT("copimine.internal.siege_arrow.bolt"),
    FAN("copimine.internal.siege_arrow.fan");

    private final String key;
    SiegeArrowVisual(String key){this.key=key;}

    public static SiegeArrowVisual shot(int count,int index) {
        if(index<0||index>=count)return null;
        return switch(count){
            case 1->GUARD;
            case 3->index==1?BOLT:TRIPLE; // the existing middle shot is still the same vanilla arrow
            case 5->FAN;
            default->null;
        };
    }

    public Component marker(){return Component.translatableWithFallback(key,"");}

    public void mark(Arrow arrow){
        arrow.setCustomName(marker());
        arrow.setCustomNameVisible(false);
    }

    public static SiegeArrowVisual decode(Component name){
        if(name==null || !(name.getContents() instanceof TranslatableContents contents)
                || !"".equals(contents.getFallback()) || contents.getArgs().length!=0)return null;
        for(var style:values())if(style.key.equals(contents.getKey()))return style;
        return null;
    }
}
