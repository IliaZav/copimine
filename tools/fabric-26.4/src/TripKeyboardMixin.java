package me.copimine.client.input;
import me.copimine.fabric.TripInput;
import net.minecraft.client.player.*;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class TripKeyboardMixin extends ClientInput {
    @Inject(method="tick",at=@At("TAIL"))
    private void copimine$reverse(CallbackInfo ci){
        if(!TripInput.active())return;
        var k=keyPresses;
        keyPresses=new Input(k.backward(),k.forward(),k.right(),k.left(),k.jump(),k.shift(),k.sprint());
        moveVector=moveVector.scale(-1);
    }
}
