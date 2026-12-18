package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.narcotics.NarcoticsModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ItemsFixture implements DedicatedServerModInitializer {
    final List<EmbeddedChannel> channels=new ArrayList<>();
    final List<ServerPlayer> fixtures=new ArrayList<>();
    ServerLevel level;
    ServerPlayer p,v,mover,nativeTotem,vanillaTotem;
    BlockPos course;
    int stage,start,usedAt,flightAt;
    float vanillaAttack;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.items"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private ServerPlayer join(MinecraftServer server,String name,int x,int z){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        check(player.connection.hasClientLoaded(),"vanilla player loaded packet was not accepted");
        fixtures.add(player);
        snap(player,course.offset(x,0,z));
        return player;
    }
    private static void snap(ServerPlayer player,BlockPos p){player.snapTo(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);}
    private static ItemStack artifact(String id){return new ItemStack(Artifacts.ITEMS.get(id));}
    private static ItemStack remedy(String id,int count){return new ItemStack(NarcoticsModule.ITEMS.get(id),count);}
    private static void hold(ServerPlayer player,ItemStack stack){player.setItemInHand(InteractionHand.MAIN_HAND,stack);}
    private InteractionResult use(ServerPlayer player,ItemStack stack){
        hold(player,stack);
        return player.gameMode.useItem(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND);
    }
    private static void effect(ServerPlayer player,net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> status,
                               int ticks,int amplifier){
        var e=player.getEffect(status);
        check(e!=null&&e.getDuration()==ticks&&e.getAmplifier()==amplifier,
            "effect mismatch "+status+" expected "+ticks+"/"+amplifier+" found "+e);
    }
    private void activeTools(){
        var angel=artifact("angel_seal");
        check(use(mover,angel).consumesAction()&&!mover.getAbilities().mayfly,"Angel seal must not grant flight");
        effect(mover,MobEffects.SLOW_FALLING,300,0);effect(mover,MobEffects.JUMP_BOOST,300,1);
        // Keep the wings control independent of the seal's effect.
        mover.removeEffect(MobEffects.SLOW_FALLING);mover.removeEffect(MobEffects.JUMP_BOOST);

        var heart=artifact("berserker_heart");
        mover.setHealth(mover.getMaxHealth()*.5f);
        check(!use(mover,heart).consumesAction()&&!mover.getCooldowns().isOnCooldown(heart),"exactly half HP should not trigger heart");
        mover.setHealth(8);
        check(use(mover,heart).consumesAction()&&mover.getHealth()==14,"low-health heart heal");
        effect(mover,MobEffects.STRENGTH,100,1);effect(mover,MobEffects.SPEED,80,0);

        var cleanse=artifact("pohuy_na_debaffy_amulet");
        mover.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.MINING_FATIGUE,150));
        mover.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.GLOWING,180));
        check(use(mover,cleanse).consumesAction()&&!mover.hasEffect(MobEffects.MINING_FATIGUE)
            &&mover.hasEffect(MobEffects.GLOWING),"amulet should cleanse fatigue but not glowing");

        var cloak=artifact("night_cloak");var other=artifact("donation_night_cloak");
        check(use(mover,cloak).consumesAction()&&!mover.hasEffect(MobEffects.GLOWING)
            &&mover.getCooldowns().isOnCooldown(other)&&!use(mover,other).consumesAction(),"cloak variants must share the same cooldown");
        effect(mover,MobEffects.INVISIBILITY,180,0);

        var pick=artifact("miner_pickaxe");
        check(use(mover,pick).consumesAction(),"Miner's pick must give its buffs");
        effect(mover,MobEffects.HASTE,240,1);effect(mover,MobEffects.NIGHT_VISION,400,0);

        var repair=artifact("repair_kit");var sword=new ItemStack(Items.NETHERITE_SWORD);sword.setDamageValue(17);
        mover.setItemInHand(InteractionHand.OFF_HAND,sword);
        check(use(mover,repair).consumesAction()&&sword.getDamageValue()==0&&repair.isEmpty(),"repair vanilla offhand item; consume kit");
        mover.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        System.out.println("COPIMINE_ITEMS ACTIVE sealFlight=false heartBelowHalf=true cleanseSelective=true cloaksShareCooldown=true minerBuffs=true repairConsumed=true");
    }
    private void hitVanilla(){
        var target=EntityTypes.ZOMBIE.create(level,EntitySpawnReason.COMMAND);
        check(target!=null,"zombie creation");
        target.setNoAi(true);
        target.snapTo(p.getX(),p.getY(),p.getZ()+1.8,180,0);
        check(level.addFreshEntity(target),"add control zombie");
        p.setHealth(8);
        check(p.getMainHandItem().is(Items.NETHERITE_SWORD),"control sword not held");
        float hp=target.getHealth();
        p.attack(target);vanillaAttack=hp-target.getHealth();
        check(vanillaAttack>0&&target.isAlive()&&p.getHealth()==8,"vanilla hit missed or healed attacker");
        target.discard();
    }
    private void combat(){
        var target=EntityTypes.ZOMBIE.create(level,EntitySpawnReason.COMMAND);
        check(target!=null,"zombie creation");
        target.setNoAi(true);target.snapTo(p.getX(),p.getY(),p.getZ()+1.8,180,0);
        check(level.addFreshEntity(target),"add artifact zombie");
        p.setHealth(8);
        var scythe=p.getMainHandItem();
        check(scythe.is(Artifacts.ITEMS.get("kosa_nalogovoy_inspekcii")),"native scythe not held");
        float hp=target.getHealth();
        p.attack(target);
        float hit=hp-target.getHealth();
        check(hit>0&&target.isAlive()&&p.getHealth()==12,"scythe hit must heal exactly 4 HP");
        check(p.getCooldowns().isOnCooldown(scythe),"scythe cooldown missing");
        target.discard();
        System.out.printf(java.util.Locale.ROOT,"COPIMINE_ITEMS COMBAT swordDamage=%.2f controlHeal=0 scytheDamage=%.2f nativeHeal=4.0 cooldown=true%n",vanillaAttack,hit);
    }
    private void lethalScythe(){
        var target=EntityTypes.ZOMBIE.create(level,EntitySpawnReason.COMMAND);
        check(target!=null,"zombie creation");
        target.setNoAi(true);target.setHealth(.5f);target.snapTo(v.getX(),v.getY(),v.getZ()+1.8,180,0);
        check(level.addFreshEntity(target),"add lethal zombie");
        v.setHealth(8);
        var scythe=artifact("kosa_nalogovoy_inspekcii");
        hold(v,scythe);v.attack(target);
        check(!target.isAlive()&&v.getHealth()==12&&v.getCooldowns().isOnCooldown(scythe),
            "accepted finishing blow must heal and cool down: target="+target.getHealth()+" attacker="+v.getHealth());
        System.out.println("COPIMINE_ITEMS FINISH targetDead=true heal=4 cooldown=true");
    }
    private void armor(){
        var slots=java.util.Map.of("kaska_prorab_huev", "helmet_foreman",
            "mne_pohuy_ya_v_tanke_vest", "vest_tank", "treasurer_chestplate", "vest_treasurer");
        for(var e:slots.entrySet()){
            var stack=artifact(e.getKey());
            var equip=stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
            var baseline=new ItemStack(e.getValue().equals("helmet_foreman")?Items.NETHERITE_HELMET:Items.NETHERITE_CHESTPLATE);
            check(equip!=null&&equip.assetId().isPresent()&&equip.assetId().get().identifier().toString().equals("copimine:"+e.getValue()),"missing equipped asset "+e);
            check(stack.getMaxDamage()==baseline.getMaxDamage()&&java.util.Objects.equals(
                stack.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS),
                baseline.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS)),
                "changed armor defense or durability "+e);
        }
        System.out.println("COPIMINE_ITEMS ARMOR assets=3 unchangedVanillaAttributes=true");
    }
    private void harvest(){
        var center=course.offset(0,4,8);
        var corner=center.offset(-2,0,-2);
        for(var q:List.of(center,corner)){
            block(q.below(),Blocks.FARMLAND);
            var crop=(net.minecraft.world.level.block.CropBlock)Blocks.WHEAT;
            check(level.setBlock(q,crop.getStateForAge(crop.getMaxAge()),3),"prepare ripe wheat "+q);
        }
        var hoe=artifact("fermer_bez_sna_hoe");
        hoe.setDamageValue(hoe.getMaxDamage()-2);
        snap(v,center.offset(0,0,1));hold(v,hoe);v.setShiftKeyDown(true);
        var result=v.gameMode.useItemOn(v,level,hoe,InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(center),Direction.UP,center,false));
        v.setShiftKeyDown(false);
        check(result.consumesAction()&&level.getBlockState(center).isAir()&&level.getBlockState(corner).is(Blocks.WHEAT)
            &&hoe.getDamageValue()==hoe.getMaxDamage()-1, "harvest must prioritize clicked crop with near-broken hoe: "+result+" centered="+level.getBlockState(center)
            +" exterior="+level.getBlockState(corner)+" wear="+hoe.getDamageValue());
        System.out.println("COPIMINE_ITEMS HARVEST clickedFirst=true untouchedFarCorner=true");
    }
    private void block(BlockPos x,net.minecraft.world.level.block.Block value){
        level.getChunkAt(x);
        check(level.setBlock(x,value.defaultBlockState(),3),"cannot prepare "+x);
    }
    private void vein(BlockPos at){for(int i=0;i<3;i++)block(at.offset(i,0,0),Blocks.DIAMOND_ORE);block(at.offset(0,0,-1),Blocks.STONE);}
    private int oreCount(BlockPos x){
        int n=0;for(int i=0;i<3;i++)if(level.getBlockState(x.offset(i,0,0)).is(Blocks.DIAMOND_ORE))n++;
        return n;
    }
    private void mine(){
        var at=course.offset(2,0,5);
        var custom=at.offset(0,0,4);
        var sneaked=custom.offset(0,0,4);
        vein(at);vein(custom);vein(sneaked);
        snap(p,at.offset(0,0,1));
        hold(p,new ItemStack(Items.NETHERITE_PICKAXE));
        check(p.gameMode.destroyBlock(at)&&oreCount(at)==2,"vanilla pickaxe must break just one");
        snap(p,custom.offset(0,0,1));
        var pick=artifact("zhilorez_pickaxe");
        hold(p,pick);
        check(p.gameMode.destroyBlock(custom)&&oreCount(custom)==0,"native vein ability did not clear the 3 connected ore blocks");
        check(level.getBlockState(custom.offset(0,0,-1)).is(Blocks.STONE),"vein tool removed non-ore neighbor");
        check(pick.getDamageValue()==3&&p.getCooldowns().isOnCooldown(pick),"native pickaxe did not account for three tool uses and cooldown");
        // Fresh player inventory avoids relying on the previous ability cooldown.
        snap(v,sneaked.offset(0,0,1));hold(v,artifact("zhilorez_pickaxe"));v.setShiftKeyDown(true);
        check(v.gameMode.destroyBlock(sneaked)&&oreCount(sneaked)==2,"crouching should disable vein ability");
        v.setShiftKeyDown(false);
        System.out.println("COPIMINE_ITEMS ORE vanillaBroken=1 nativeBroken=3 nativeToolDamage=3 crouchedBroken=1 adjacentStone=true");
    }
    private int till(ServerPlayer p,BlockPos ground,ItemStack hoe){
        block(ground,Blocks.DIRT);
        check(level.getBlockState(ground.above()).isAir(),"fixture till target must have air over it");
        snap(p,ground.above().offset(0,0,1));hold(p,hoe);
        var top=Vec3.atCenterOf(ground).add(0,.5,0);
        var clicked=new BlockHitResult(top,Direction.UP,ground,false);
        var result=p.gameMode.useItemOn(p,level,hoe,InteractionHand.MAIN_HAND,clicked);
        check(result.consumesAction()&&level.getBlockState(ground).is(Blocks.FARMLAND),
            "ordinary hoe action failed: "+hoe.getHoverName().getString()+" result="+result+" ground="+level.getBlockState(ground));
        return hoe.getDamageValue();
    }
    private void tilling(){
        int v1=till(v,course.offset(-3,4,3),new ItemStack(Items.NETHERITE_HOE));
        int v2=till(p,course.offset(1,4,3),artifact("fermer_bez_sna_hoe"));
        check(v1==1&&v2==1,"hoe durability was not applied to the held item");
        System.out.println("COPIMINE_ITEMS TILL controlFarmland=true nativeFarmland=true vanillaToolDamage=1 nativeToolDamage=1");
    }
    private void protection(){
        hold(vanillaTotem,new ItemStack(Items.TOTEM_OF_UNDYING));
        hold(nativeTotem,artifact("eternal_totem"));
        vanillaTotem.hurtServer(level,level.damageSources().fall(),100f);
        nativeTotem.hurtServer(level,level.damageSources().fall(),100f);
        check(vanillaTotem.isAlive()&&vanillaTotem.getHealth()==1&&vanillaTotem.getMainHandItem().isEmpty(),
            "vanilla totem control failed: health="+vanillaTotem.getHealth()+" itemCount="+vanillaTotem.getMainHandItem().getCount());
        check(nativeTotem.isAlive()&&nativeTotem.getHealth()==2&&nativeTotem.getMainHandItem().getCount()==1,"native totem did not leave artifact and 2 HP");
        check(nativeTotem.getCooldowns().isOnCooldown(nativeTotem.getMainHandItem()),"native totem did not enter cooldown");
        System.out.println("COPIMINE_ITEMS LETHAL_FALL damage=100 vanillaHealth=1 vanillaCount=0 nativeHealth=2 nativeCount=1 cooldown=true");
    }
    private void startLeases(int now){
        check(!mover.getAbilities().mayfly&&!mover.getAbilities().flying,"fixture must start without flight");
        // Keep the passive lease subject clear of the separate combat/mining terrain.
        var flightPad=course.offset(10,8,-2);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            block(flightPad.offset(x,-1,z),Blocks.SMOOTH_STONE);
            for(int y=0;y<4;y++)check(level.getBlockState(flightPad.offset(x,y,z)).isAir(),"flight fixture must start in clear air");
        }
        snap(mover,flightPad);mover.setDeltaMovement(Vec3.ZERO);mover.resetFallDistance();
        var stick=new ItemStack(Items.STICK);
        use(v,stick);check(!v.hasEffect(MobEffects.NAUSEA)&&!v.getAbilities().mayfly,"vanilla control acquired custom effects");
        var wings=artifact("angel_wings");
        check(use(mover,wings).consumesAction()&&mover.getAbilities().mayfly&&mover.getAbilities().flying,"native wings failed");
        check(mover.getCooldowns().isOnCooldown(wings),"wings cooldown missing");
        flightAt=now;
        var chups=remedy("chups",2);
        check(use(p,chups).consumesAction()&&p.getMainHandItem().getCount()==1,"native chups not consumed exactly once");
        var effect=p.getEffect(MobEffects.NAUSEA);
        check(effect!=null&&effect.getDuration()==160,"chups effect duration mismatch");
        check(!p.gameMode.useItem(p,level,p.getMainHandItem(),InteractionHand.MAIN_HAND).consumesAction()&&p.getMainHandItem().getCount()==1,"same remedy bypassed cooldown");
        var drun=remedy("drun",2);
        check(!use(p,drun).consumesAction()&&p.getMainHandItem().getCount()==2,"distinct remedy bypassed active trip");
        usedAt=now;
        System.out.println("COPIMINE_ITEMS LEASE_START wings=flight chupsDuration=160 chupsCount=1 sameCooldown=true mixedDuplicateBlocked=true");
    }
    private void tick(MinecraftServer server){
        try{
            // Embedded channels are not serviced by the listener's IO thread.
            // Run the same vanilla player tick normally driven by that listener.
            for(var fixture:fixtures)fixture.doTick();
            for(var c:channels){Object packet;while((packet=c.readOutbound())!=null)ReferenceCountUtil.release(packet);}
            int now=server.getTickCount();
            if(stage>0&&stage<8)check(now-start<525,"fixture timed out, stage="+stage);
            if(stage==0 && now>=20){
                level=server.overworld();start=now;
                var spawn=level.getRespawnData().pos();
                course=new BlockPos(spawn.getX()+5,level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX()+5,spawn.getZ()+8)+1,spawn.getZ()+8);
                level.getChunkAt(course);
                p=join(server,"ItemTester",0,0);
                v=join(server,"VanillaTester",3,0);
                mover=join(server,"WingsTester",5,0);
                nativeTotem=join(server,"NativeTotemQA",3,2);
                vanillaTotem=join(server,"VanillaTotemQA",5,2);
                hold(p,new ItemStack(Items.NETHERITE_SWORD));
                stage=1;
            }else if(stage==1&&now>=start+25){
                hitVanilla();hold(p,artifact("kosa_nalogovoy_inspekcii"));stage=2;
            }else if(stage==2&&now>=start+55){
                combat();lethalScythe();armor();activeTools();mine();tilling();harvest();protection();startLeases(now);stage=3;
            }else if(stage==3&&now-usedAt>=170){
                check(!p.hasEffect(MobEffects.NAUSEA),"expired nausea lease persisted");
                var kola=remedy("kola",2);
                check(use(v,kola).consumesAction()&&kola.getCount()==1&&v.hasEffect(MobEffects.NAUSEA)
                    &&v.getEffect(MobEffects.SPEED)!=null&&v.getEffect(MobEffects.SPEED).getDuration()==40,
                    "Kola must have the short acceleration that distinguishes it from Chups");
                System.out.println("COPIMINE_ITEMS KOLA speedTicks=40 nausea=true consume=1");
                var drun=remedy("drun",2);
                check(use(p,drun).consumesAction()&&p.getMainHandItem().getCount()==1&&p.hasEffect(MobEffects.GLOWING),"distinct remedy did not activate after previous lease");
                check(mover.getAbilities().mayfly&&mover.getAbilities().flying,"flight lease ended too soon");
                System.out.println("COPIMINE_ITEMS LEASE_REUSE expiredNausea=true newGlowing=true consume=1 flightStillActive=true");
                stage=4;
            }else if(stage==4&&!mover.getAbilities().mayfly){
                check(mover.isAlive()&&now-flightAt>=300&&now-flightAt<=310&&!mover.getAbilities().flying&&mover.hasEffect(MobEffects.SLOW_FALLING),
                    "flight cleanup or soft landing missing: elapsed="+(now-flightAt)+" hp="+mover.getHealth()+" flying="+mover.getAbilities().flying+" slowFalling="+mover.hasEffect(MobEffects.SLOW_FALLING));
                System.out.println("COPIMINE_ITEMS FLIGHT leaseServerTicks="+(now-flightAt)+" mayFly=false flying=false slowFalling=true");
                System.out.println("COPIMINE_ITEMS_RUNTIME_FIXTURE PASS melee/heal, vein, vanilla tilling, lethal fall, flight and remedy leases");
                stage=8;server.halt(false);
            }
        }catch(Throwable failure){
            failure.printStackTrace();System.err.println("COPIMINE_ITEMS_RUNTIME_FIXTURE FAIL");
            stage=8;server.halt(false);
        }
    }
}
