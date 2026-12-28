package me.copimine.fabric.brew;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.narcotics.NarcoticsModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** Dedicated-server test only. Interact with the actual registered item using Survival gameMode.useItem. */
public final class EuphoriaTrial implements DedicatedServerModInitializer {
    private final List<String> defects = new ArrayList<>();
    private ServerPlayer consumer, protectedUser, observer;
    private boolean done;
    private int age, waited; private MobEffectInstance externalHaste,externalRegen;
    private void check(boolean value, String issue) { if (!value) defects.add(issue); }
    private void give(ServerPlayer p) { p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NarcoticsModule.ITEMS.get("sbp"), 2)); }
    private void use(ServerPlayer p) { p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND); }
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (done) return;
            try {
                if (consumer == null) {
                    var at = new BlockPos(144, 166, 144);
                    consumer = MatrixHeadless.connect(server, "EuphoriaBuyer", at);
                    protectedUser = MatrixHeadless.connect(server, "EuphoriaBeacon", at);
                    observer = MatrixHeadless.connect(server, "EuphoriaNearby", at);
                    for (var p : List.of(consumer, protectedUser, observer)) p.setNoGravity(true);
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick rate 100");
                }
                if (!AuthModule.isAuthenticated(consumer) || !AuthModule.isAuthenticated(protectedUser) || !AuthModule.isAuthenticated(observer)) {
                    if (++waited > 350) throw new IllegalStateException("test peer did not authenticate");
                    return;
                }
                // Embedded transports do not submit the real client movement step that drives doTick.
                // Match the native encounter peer runner so vanilla inventory and effect timers actually tick.
                for (var peer : List.of(consumer, protectedUser, observer)) peer.doTick();
                if (++age == 1) {
                    var b = new MobEffectInstance(MobEffects.HASTE, 900, 1, false, false);
                    var reg = new MobEffectInstance(MobEffects.REGENERATION, 700, 1, false, false);
                    protectedUser.addEffect(b); protectedUser.addEffect(reg);externalHaste=protectedUser.getEffect(MobEffects.HASTE);externalRegen=protectedUser.getEffect(MobEffects.REGENERATION);
                    give(consumer); give(protectedUser); use(consumer); use(protectedUser);
                    if(!consumer.isUsingItem()||consumer.getEffect(MobEffects.HASTE)!=null||consumer.getMainHandItem().getCount()!=2)throw new AssertionError("early Euphoria settlement");
                }
                if(age==33){var b=externalHaste;var reg=externalRegen;
                    var h = consumer.getEffect(MobEffects.HASTE); var g = consumer.getEffect(MobEffects.REGENERATION);
                    check(h != null && h.getAmplifier() == 0 && h.getDuration() == 400, "haste I/400");
                    check(g != null && g.getAmplifier() == 0 && g.getDuration() == 120, "regen I/120");
                    check(!consumer.hasEffect(MobEffects.LUCK) && !consumer.hasEffect(MobEffects.GLOWING) && !consumer.hasEffect(MobEffects.SPEED), "obsolete buffs");
                    check(consumer.getMainHandItem().getCount() == 1, "one dose");
                    use(consumer); check(consumer.getMainHandItem().getCount() == 1, "second use not blocked");
                    check(protectedUser.getEffect(MobEffects.HASTE) == b && protectedUser.getEffect(MobEffects.REGENERATION) == reg, "previous potion replaced");
                    check(!observer.hasEffect(MobEffects.HASTE) && !observer.hasEffect(MobEffects.REGENERATION), "bystander received buffs");
                }
                if (age == 40) { protectedUser.setGameMode(GameType.SPECTATOR); }
                if (age == 48) {
                    check(protectedUser.getEffect(MobEffects.HASTE).getAmplifier() == 1 && protectedUser.getEffect(MobEffects.REGENERATION).getAmplifier() == 1, "cleanup erased external potion");
                    give(observer); use(observer);
                }
                if (age == 86) { observer.removeAllEffects(); }
                if (age == 89) {
                    check(!observer.hasEffect(MobEffects.HASTE) && !observer.hasEffect(MobEffects.REGENERATION), "cleanse left buffs");
                    // After a milk-like clear the cosmetic session is also over; don't skip its ordinary item cooldown.
                    var f=NarcoticsModule.class.getDeclaredField("trips"); f.setAccessible(true);
                    check(!((java.util.Map<?,?>)f.get(null)).containsKey(observer.getUUID()), "cleanse left trip");
                    check(!((java.util.Map<?,?>)f.get(null)).containsKey(protectedUser.getUUID()), "spectator left trip");
                }
                if (age == 157) check(!consumer.hasEffect(MobEffects.REGENERATION) && consumer.hasEffect(MobEffects.HASTE), "regen duration not independent of haste");
                if (age == 442) {
                    check(!consumer.hasEffect(MobEffects.HASTE) && !consumer.hasEffect(MobEffects.REGENERATION), "expiry");
                    var f=NarcoticsModule.class.getDeclaredField("trips"); f.setAccessible(true);
                    check(!((java.util.Map<?,?>)f.get(null)).containsKey(consumer.getUUID()), "expired visual");
                    done=true; System.out.println("EUPHORIA_SETTLE code=sbp threeSurvivalPeers=true regen=120 haste=400 ticks="+age+" defects="+defects); server.halt(false);
                }
            } catch (Throwable ex) { done=true; System.out.println("EUPHORIA_TEST_FAILURE "+ex); ex.printStackTrace(); server.halt(false); }
        });
    }
}
