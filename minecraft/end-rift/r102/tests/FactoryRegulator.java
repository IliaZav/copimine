package me.copimine.fabric.brew;
import static me.copimine.fabric.brew.BrewLabTrial.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.*;
/** Dedicated-only boundary tests complementing ordinary native-client and actual world-restart checks. */
final class FactoryRegulator {
    static void req(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void verify(BlockPos p)throws Exception{
        var v=p.north(2);
        level.setBlock(p.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        level.setBlock(p,Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3),2);
        level.setBlock(p.north(),net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("copper_block")).defaultBlockState(),2);
        level.setBlock(v,Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH),2);
        assemble(p);var s=lab.stillAt(p);long now=level.getGameTime();
        s.active=true;s.progress=.32f;s.pressure=.2799f;
        req(!BrewLabModule.wantsAutoValve(s,now,true),"false positive below normal pressure");
        s.pressure=.28f;req(BrewLabModule.wantsAutoValve(s,now,true),"no ordinary relief");
        lab.golemSetValve(s,true);lab.readValve(s);
        req(s.valveOpen&&s.autoValveOwned&&level.getBlockState(v).getValue(BlockStateProperties.POWERED)&&s.pressure<.001f,"real lever + gauge + ownership");
        req(!BrewLabModule.wantsAutoValve(s,now+79,false)&&BrewLabModule.wantsAutoValve(s,now+80,false),"minimum hold");
        s.pressure=.081f;req(!BrewLabModule.wantsAutoValve(s,now+100,false),"close above regulated band");
        s.pressure=.08f;req(BrewLabModule.wantsAutoValve(s,now+100,false),"no close at lower threshold");
        lab.golemSetValve(s,false);
        req(!level.getBlockState(v).getValue(BlockStateProperties.POWERED)&&!s.autoValveOwned,"physical close");
        for(boolean open:new boolean[]{true,false}){
            click(v,ItemStack.EMPTY);var state=level.getBlockState(v);((LeverBlock)state.getBlock()).pull(state,level,v,brewer);lab.readValve(s);
            req(s.valveOpen==open&&!s.autoValveOwned&&!BrewLabModule.wantsAutoValve(s,now+200,false),"player position not honored");
        }
        now=level.getGameTime();s.pressure=.69f;req(!BrewLabModule.wantsAutoValve(s,now+159,true),"manual hand-off interrupted");
        s.pressure=.70f;req(BrewLabModule.wantsAutoValve(s,now,true),"emergency bypass absent");
        s.active=false;s.pressure=.179f;req(!BrewLabModule.wantsAutoValve(s,now+160,true),"inactive opens too early");
        s.pressure=.18f;req(BrewLabModule.wantsAutoValve(s,now+160,true),"no residual drainage");
        lab.golemSetValve(s,true);s.pressure=.48f;advance(12);req(s.pressure<.44f,"open inactive vent did not drain");
        System.out.println("R96_REGULATOR_PASS normal=.28 idle=.18 close=.08 openHold=80t closeHold=60t manual=160t emergency=.70 nativePower=true openResidualBleeds=true");
    }
}
