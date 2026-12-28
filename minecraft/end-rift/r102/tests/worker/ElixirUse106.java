package me.copimine.fabric.brew;
import java.util.*;import java.nio.file.*;
import me.copimine.fabric.narcotics.*;import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerPlayer;import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;import net.minecraft.world.effect.MobEffects;
/** Actual gameMode.useItem -> vanilla completion (or cancel) -> player storage -> cold restart -> natural decay.
 * No direct writes to the resonance attachment and no synthetic dose application. */
public class ElixirUse106 implements DedicatedServerModInitializer {
 static final BlockPos SITE=new BlockPos(144,166,144);static final String[] NAMES={"MintVial","MintTablet","MintPollen","MintWitness"};ServerPlayer[] p=new ServerPlayer[4];int n,boot;boolean quit;long restart;Set<String> errs=new LinkedHashSet<>();
 void ok(boolean b,String s){if(!b&&errs.add(s))System.out.println("USE106_FAIL tick="+n+" "+s);}
 void set(int i,String id,int count){p[i].setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(NarcoticsModule.ITEMS.get(id),count));}
 void use(int i){var z=p[i];z.gameMode.useItem(z,z.level(),z.getMainHandItem(),InteractionHand.MAIN_HAND);}
 int found(ServerPlayer pp,Item item){int k=0;for(int a=0;a<pp.getInventory().getContainerSize();a++)if(pp.getInventory().getItem(a).is(item))k+=pp.getInventory().getItem(a).getCount();return k;}
 int load(int i){return ElixirTolerance.load(p[i]);}
 boolean visual(ServerPlayer z)throws Exception{var f=NarcoticsModule.class.getDeclaredField("trips");f.setAccessible(true);return ((Map<?,?>)f.get(null)).containsKey(z.getUUID());}
 boolean pollen(ServerPlayer z)throws Exception{var f=ElixirTolerance.class.getDeclaredField("pollen");f.setAccessible(true);return ((Map<?,?>)f.get(null)).containsKey(z.getUUID());}
 void end(MinecraftServer s,String label){System.out.println("USE106_"+label+" boot="+boot+" issues="+errs+" tick="+n);quit=true;s.halt(false);}
 public void onInitializeServer(){boot=Integer.parseInt(System.getenv("COPIMINE_COLD_BOOT"));ServerTickEvents.END_SERVER_TICK.register(s->{if(quit)return;try{
    if(p[0]==null){for(int i=0;i<4;i++){p[i]=MatrixHeadless.connect(s,NAMES[i],SITE.offset(i,0,0));p[i].setNoGravity(true);}s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 150");}
    if(!AuthModule.isAuthenticated(p[0]))return;for(var z:p)z.doTick();n++;
    if(boot==2){if(n==5){ok(load(0)>=12,"load erased across cold login="+load(0));ok(!visual(p[0])&&!pollen(p[0]),"stale session/pollen on cold join");ok(load(3)==0,"shared exposure");System.out.println("USE106_COLD initialLoad="+load(0)+" trace="+ElixirTolerance.stage(load(0)));}
       if(n%210==0)System.out.println("USE106_DECAY tick="+n+" load="+load(0)+" stage="+ElixirTolerance.stage(load(0)));
       if(n>200&&load(0)==0){ok(!p[0].hasEffect(MobEffects.MINING_FATIGUE)&&!p[0].hasEffect(MobEffects.SLOWNESS),"overload lingered");end(s,"SOBER");}
       if(n>=4200)end(s,"TIMEOUT");return;}
    if(n==1){set(0,"sbp",3);set(1,"sos",2);set(2,"feta",2);ok(p[0].getMainHandItem().getUseAnimation()==ItemUseAnimation.DRINK&&p[1].getMainHandItem().getUseAnimation()==ItemUseAnimation.EAT&&p[2].getMainHandItem().getUseAnimation()==ItemUseAnimation.BRUSH,"animation enum");for(int i=0;i<3;i++)use(i);}
    if(n==8){for(int i=0;i<3;i++){ok(p[i].isUsingItem()&&load(i)==0&&!visual(p[i]),"applied while in progress "+i);}p[2].releaseUsingItem();}
    if(n==18){ok(!p[2].isUsingItem()&&p[2].getMainHandItem().getCount()==2&&load(2)==0,"cancel debited");use(2);}
    if(n==52){for(int i=0;i<3;i++)ok(load(i)==3&&visual(p[i])&&p[i].getMainHandItem().getCount()==(i==0?2:1),"completion or charge "+i+"="+load(i));ok(found(p[0],Items.GLASS_BOTTLE)==1&&found(p[1],Items.GLASS_BOTTLE)==0&&found(p[2],Items.GLASS_BOTTLE)==0,"container accounting");ok(p[0].hasEffect(MobEffects.HASTE)&&!p[3].hasEffect(MobEffects.HASTE)&&!visual(p[3]),"SБП locality");ok(pollen(p[2]),"pollen not retained");use(0);ok(!p[0].isUsingItem(),"short use lock");System.out.println("USE106_FORMS completed 32/26/22, one each, glass=1, powder-cancel=0 pollen="+pollen(p[2]));}
    if(n==112){ok(!pollen(p[2]),"pollen not cleaned after 64 ticks");use(0);}
    if(n==148){ok(load(0)==6&&ElixirTolerance.stage(load(0))==1&&found(p[0],Items.GLASS_BOTTLE)==2&&p[0].getHealth()>0,"repeat or first warning="+load(0));}
    if(n==205){set(0,"sos",1);use(0);}
    if(n==245){ok(load(0)==11&&p[0].hasEffect(MobEffects.MINING_FATIGUE)&&p[0].getHealth()>0&&!p[3].hasEffect(MobEffects.MINING_FATIGUE),"mix effects="+load(0));}
    if(n==300){set(0,"feta",1);use(0);}
    if(n==343){ok(load(0)==16&&p[0].hasEffect(MobEffects.SLOWNESS)&&pollen(p[0]),"highest stage="+load(0));p[0].kill(p[0].level());}
    if(n==346){ok(!visual(p[0])&&!pollen(p[0]),"death cleanup");int old=load(0);var uid=p[0].getUUID();p[0]=s.getPlayerList().respawn(p[0],false,Entity.RemovalReason.KILLED);p[0].setNoGravity(true);ok(uid.equals(p[0].getUUID())&&load(0)==old,"player death erased level "+old+"->"+load(0));System.out.println("USE106_DEATH before="+old+" after="+load(0)+" visual="+visual(p[0]));}
    if(n==380){ok(load(0)==16&&!visual(p[0])&&found(p[3],Items.GLASS_BOTTLE)==0,"preboot");s.getPlayerList().saveAll();end(s,"SAVED");}
 }catch(Throwable z){z.printStackTrace();ok(false,"exception="+z);end(s,"ERROR");}});}
}
