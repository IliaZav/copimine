package me.copimine.fabric.dungeon.progression;
import java.util.Map;
import me.copimine.fabric.dungeon.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=DungeonModule.class,remap=false)
abstract class DungeonProgressionMixin implements DungeonLayoutAccess {
    @Override @Accessor("layout") public abstract DungeonLayout copimineProgressionLayout();
    @Override @Invoker("save") public abstract void copimineStudioSave(DungeonLayout layout);
    @Override @Accessor("movement") public abstract Map<String,?> copimineProgressionLegacyMoves();
    @Inject(method="onInitializeServer",at=@At("TAIL"),require=1)
    private void copimineProgressionEditor(CallbackInfo ci){DungeonProgression.attachEditor(this);}
    @Inject(method="edit",at=@At("HEAD"),require=1)
    private void copimineProgressionEdit(ServerPlayer p,DungeonLayout.Kind k,String id,String op,CallbackInfo ci){
        if(!"show".equals(op)&&DungeonProgression.claims(k,id))throw new IllegalArgumentException("Сначала снимите публикацию этого маршрута");
    }
    @Inject(method="gate",at=@At("HEAD"),require=1)
    private void copimineProgressionGate(ServerLevel l,DungeonLayout.Area a,boolean close,CallbackInfo ci){
        if(DungeonProgression.claims(DungeonLayout.Kind.GATE,a.name()))throw new IllegalArgumentException("Ворота принадлежат опубликованному маршруту");
    }
}
