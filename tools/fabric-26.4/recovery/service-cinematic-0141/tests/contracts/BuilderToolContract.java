package me.copimine.fabric.dungeon;
import java.util.Objects;
import net.minecraft.core.BlockPos;
public final class BuilderToolContract {
    public static void main(String[] args){
        eq(BuilderScreen.toggleVerb(true,true),"open");
        eq(BuilderScreen.toggleVerb(true,false),"close");
        eq(BuilderScreen.toggleVerb(false,true),"disable");
        eq(BuilderScreen.toggleVerb(false,false),"enable");
        eq(BuilderScreen.validName("vault_01"),true);
        eq(BuilderScreen.validName("bad name /attack"),false);
        eq(BuilderScreen.validName("a".repeat(41)),false);
        eq(BuilderScreen.size(new BlockPos(-2,63,5),new BlockPos(2,68,3)),"5 × 6 × 3");
        eq(BuilderScreen.size(BlockPos.ZERO,null),"");
        System.out.println("DUNGEON_SCREEN_CONTRACT_PASS gateControls=true inclusiveSelection=true invalidNames=true");
    }
    private static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
}
