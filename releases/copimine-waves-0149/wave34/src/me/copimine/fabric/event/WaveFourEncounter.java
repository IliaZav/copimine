/*
 * Decompiled with CFR 0.152.
 */
package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealSceneTimeline;
import me.copimine.fabric.WaveFourFrame;
import me.copimine.fabric.WaveFourRules;
import me.copimine.fabric.event.ArenaConfig;
import me.copimine.fabric.event.EliteAbilityTerrain;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.event.RunState;
import me.copimine.fabric.event.WaveFourFlight;
import me.copimine.fabric.event.WaveFourObeliskTerrain;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class WaveFourEncounter {
    private static final Logger LOG = LoggerFactory.getLogger((String)"copimine-wave-four");
    private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis());
    private static final int MAX_CHARGING = 3;
    private static final int MAX_PER_TOWER = 2;
    private final RiftService host;
    private final List<Stand> stands = new ArrayList<Stand>(6);
    private final Map<UUID, Shot> shots = new LinkedHashMap<UUID, Shot>();
    private final List<News> news = new ArrayList<News>(12);
    private final Map<UUID, ServerPlayer> viewers = new LinkedHashMap<UUID, ServerPlayer>();
    private ServerLevel world;
    private ArenaConfig arena;
    private RunState durable;
    private long generation;
    private long sceneId;
    private long clock;
    private long nextFrame;
    private long finishAt = -1L;
    private int target;
    private int cursor;
    private int liveLimit;
    private boolean opened;

    WaveFourEncounter(RiftService riftService) {
        this.host = riftService;
    }

    void tick(ServerLevel serverLevel, ArenaConfig arenaConfig, RunState runState, long l) {
        this.clock = l;
        if (!this.opened && !this.open(serverLevel, arenaConfig, runState)) {
            return;
        }
        if (this.world != serverLevel || this.durable != runState || this.generation != runState.generation) {
            this.host.waveFourRecover("\u0421\u043e\u0441\u0442\u0430\u0432 \u043e\u0431\u0435\u043b\u0438\u0441\u043a\u043e\u0432 \u043f\u043e\u0442\u0435\u0440\u044f\u043b \u0432\u043b\u0430\u0434\u0435\u043b\u044c\u0446\u0430 \u043f\u043e\u043f\u044b\u0442\u043a\u0438.");
            return;
        }
        this.news.removeIf(news -> this.clock - news.since >= (long)news.duration);
        if (this.finishAt >= 0L) {
            if (this.clock >= this.finishAt) {
                this.clear();
                this.host.waveFourAdvance(serverLevel);
            } else {
                this.advertise();
            }
            return;
        }
        for (Stand stand2 : this.stands) {
            if (this.durable.obeliskHealth[stand2.slot] <= 0 || stand2.actor != null && stand2.actor.isAlive()) continue;
            this.host.waveFourRecover("\u0410\u043a\u0442\u0438\u0432\u043d\u044b\u0439 \u043e\u0431\u0435\u043b\u0438\u0441\u043a \u0438\u0441\u0447\u0435\u0437 \u0431\u0435\u0437 \u043e\u0442\u0440\u0430\u0436\u0435\u043d\u0438\u044f. \u041f\u0440\u043e\u0433\u0440\u0435\u0441\u0441 \u0441\u043e\u0445\u0440\u0430\u043d\u0451\u043d.");
            return;
        }
        this.shots.values().removeIf(shot -> !shot.orb.isAlive());
        for (Stand stand2 : this.stands) {
            if (!this.alive(stand2)) continue;
            if (stand2.phase == 2 && this.clock - stand2.phaseAt >= 9L) {
                this.color(stand2, (byte)0);
            }
            if ((stand2.phase == 3 || stand2.phase == 4) && this.clock - stand2.phaseAt >= 18L) {
                this.color(stand2, (byte)0);
            }
            if (stand2.charge < 0L || this.clock - stand2.charge < 18L) continue;
            this.release(stand2);
        }
        int n = (int)this.stands.stream().filter(stand -> this.alive((Stand)stand) && stand.charge >= 0L).count();
        if (n < 3 && this.shots.size() + n < this.liveLimit) {
            this.admitCharge();
        }
        this.advertise();
    }

    private boolean open(ServerLevel serverLevel, ArenaConfig arenaConfig, RunState runState) {
        Vec3 vec3;
        WaveFourObeliskTerrain.Site site;
        int n;
        int n2;
        this.world = serverLevel;
        this.arena = arenaConfig;
        this.durable = runState;
        this.generation = runState.generation;
        this.sceneId = IDS.incrementAndGet();
        boolean bl = runState.obeliskSites[0] != null;
        this.target = bl || runState.progress > 0 && runState.target >= 3 && runState.target <= 6 ? runState.target : WaveFourRules.count(runState.roster.size());
        this.liveLimit = Math.max(this.target, WaveFourRules.liveLimit(runState.roster.size()));
        ArrayList<WaveFourObeliskTerrain.Site> arrayList = new ArrayList<WaveFourObeliskTerrain.Site>();
        if (bl) {
            for (n2 = 0; n2 < this.target; ++n2) {
                RunState.ObeliskSite obeliskSite = runState.obeliskSites[n2];
                if (obeliskSite == null) {
                    this.host.waveFourRecover("\u041d\u0435\u043f\u043e\u043b\u043d\u0430\u044f \u043a\u0432\u0438\u0442\u0430\u043d\u0446\u0438\u044f \u0440\u0430\u0441\u043f\u043e\u043b\u043e\u0436\u0435\u043d\u0438\u044f \u043e\u0431\u0435\u043b\u0438\u0441\u043a\u043e\u0432.");
                    return false;
                }
                arrayList.add(new WaveFourObeliskTerrain.Site(new Vec3(obeliskSite.x(), obeliskSite.y(), obeliskSite.z()), obeliskSite.yaw()));
            }
        } else {
            arrayList.addAll(WaveFourObeliskTerrain.layout(serverLevel, arenaConfig, this.target, SealSceneTimeline.seed(this.generation, 1329743180L)));
            if (arrayList.size() != this.target) {
                this.host.waveFourRecover("\u041d\u0435\u0442 \u043c\u0435\u0441\u0442\u0430 \u0434\u043b\u044f \u0432\u0441\u0435\u0445 \u043e\u0431\u0435\u043b\u0438\u0441\u043a\u043e\u0432: \u043d\u0443\u0436\u043d\u0430 \u043e\u043f\u043e\u0440\u0430 \u0438 \u0441\u0432\u043e\u0431\u043e\u0434\u043d\u044b\u0439 \u043f\u043e\u0440\u0442.");
                return false;
            }
        }
        n2 = 0;
        int n3 = runState.progress;
        for (n = 0; n < this.target; ++n) {
            if (runState.obeliskHealth[n] < 0) {
                int n4 = runState.obeliskHealth[n] = n < n3 ? 0 : 3;
            }
            if (runState.obeliskHealth[n] == 0) {
                ++n2;
                continue;
            }
            if (WaveFourObeliskTerrain.usable(serverLevel, arenaConfig, (WaveFourObeliskTerrain.Site)arrayList.get(n))) continue;
            this.host.waveFourRecover("\u0421\u043e\u0445\u0440\u0430\u043d\u0451\u043d\u043d\u0430\u044f \u043e\u043f\u043e\u0440\u0430 \u0438\u043b\u0438 \u043f\u043e\u0440\u0442 \u043e\u0431\u0435\u043b\u0438\u0441\u043a\u0430 " + (n + 1) + " \u043f\u0435\u0440\u0435\u043a\u0440\u044b\u0442\u044b.");
            return false;
        }
        runState.target = this.target;
        runState.progress = n2;
        if (!bl) {
            for (n = 0; n < this.target; ++n) {
                site = (WaveFourObeliskTerrain.Site)arrayList.get(n);
                vec3 = site.base();
                runState.obeliskSites[n] = new RunState.ObeliskSite(vec3.x, vec3.y, vec3.z, site.yaw());
            }
            if (!this.host.waveFourCheckpoint()) {
                return false;
            }
        }
        for (n = 0; n < this.target; ++n) {
            site = (WaveFourObeliskTerrain.Site)arrayList.get(n);
            vec3 = site.base();
            RiftMobs.Obelisk obelisk = null;
            if (runState.obeliskHealth[n] > 0) {
                obelisk = this.host.spawn(serverLevel, RiftMobs.OBELISK, vec3.x, vec3.y, vec3.z);
                if (obelisk == null) {
                    this.host.waveFourRecover("\u041d\u0435 \u0443\u0434\u0430\u043b\u043e\u0441\u044c \u043f\u043e\u0434\u043d\u044f\u0442\u044c \u043e\u0431\u0435\u043b\u0438\u0441\u043a " + (n + 1) + ".");
                    return false;
                }
                obelisk.setup(this.generation, 3);
                obelisk.hp(runState.obeliskHealth[n]);
                obelisk.index = n;
                obelisk.setYRot(site.yaw());
            }
            this.stands.add(new Stand(n, site, obelisk, SealSceneTimeline.seed(this.generation, 5195776L + (long)n), this.clock));
        }
        this.opened = true;
        this.cursor = 0;
        this.nextFrame = 0L;
        if (n2 >= this.target) {
            this.finishAt = this.clock;
            return true;
        }
        LOG.info("WAVE4_FORMATION generation={} scene={} roster={} towers={} restored={} shellCap={}", new Object[]{this.generation, this.sceneId, runState.roster.size(), this.target, bl, this.liveLimit});
        return true;
    }

    private boolean alive(Stand stand) {
        return stand.actor != null && stand.actor.isAlive() && this.durable.obeliskHealth[stand.slot] > 0;
    }

    private void color(Stand stand, byte by) {
        stand.phase = by;
        stand.phaseAt = this.clock;
        this.nextFrame = 0L;
    }

    private void admitCharge() {
        for (int i = 0; i < this.stands.size(); ++i) {
            int n = (this.cursor + i) % this.stands.size();
            Stand stand = this.stands.get(n);
            if (!this.alive(stand) || stand.charge >= 0L || this.clock < stand.next || this.shotsFor(stand) >= 2L) continue;
            final var locked = this.targetFrom(stand.mouth());
            if (locked == null) continue;
            stand.locked = locked;
            stand.charge = this.clock;
            this.cursor = (n + 1) % this.stands.size();
            this.color(stand, (byte)1);
            this.play(stand.mouth(), SoundEvents.BLAZE_AMBIENT, 0.69f, 0.87f + 0.04f * (float)(n % 3));
            break;
        }
    }

    private long shotsFor(Stand stand) {
        return this.shots.values().stream().filter(shot -> shot.owner == stand).count();
    }

    private boolean ready(ServerPlayer p) {
        return p != null && this.durable != null && p.isAlive() && !p.isSpectator() && p.level() == this.world
            && (!this.durable.official || !p.isCreative()) && this.canSend(p)
            && this.viewers.get(p.getUUID()) == p && this.host.bossPlayer(p.getUUID()) == p && this.host.participant(p);
    }

    private boolean aimable(Vec3 mouth, ServerPlayer p) {
        return this.ready(p) && p.distanceToSqr(mouth) <= 4761d
            && this.clear(mouth, p.getEyePosition().add(0, -.52, 0));
    }

    private ServerPlayer targetFrom(Vec3 mouth) {
        return this.host.bossPlayers().stream().filter(p -> this.aimable(mouth, p))
            .min(Comparator.<ServerPlayer>comparingDouble(p -> p.distanceToSqr(mouth)).thenComparing(ServerPlayer::getUUID))
            .orElse(null);
    }

    private void release(Stand stand) {
        stand.charge = -1L;
        stand.next = this.clock + (long)WaveFourRules.cooldown(stand.slot);
        Vec3 vec3 = stand.mouth();
        // The socket reserved this exact play session during charge. Aim at its current position
        // now, then fly straight; cancellation must not retarget a different player.
        ServerPlayer serverPlayer = stand.locked;
        stand.locked = null;
        if (!this.aimable(vec3, serverPlayer) || this.shots.size() >= this.liveLimit || this.shotsFor(stand) >= 2L) {
            this.color(stand, (byte)0);
            return;
        }
        Vec3 vec32 = serverPlayer.getEyePosition().add(0.0, -0.52, 0.0);
        Vec3 vec33 = WaveFourFlight.initial(vec3, vec32);
        if (vec33.lengthSqr() < 0.001 || WaveFourFlight.first(this.world, this.arena, vec3, vec3, List.of(), null).kind() != WaveFourFlight.Kind.NONE) {
            this.color(stand, (byte)0);
            return;
        }
        RiftMobs.Fireball fireball = this.host.spawn(this.world, RiftMobs.FIREBALL, vec3.x, vec3.y, vec3.z);
        if (fireball == null) {
            this.color(stand, (byte)0);
            return;
        }
        fireball.obeliskShot(true);
        fireball.addTag("copimine.wave4.orb");
        fireball.fire(stand.actor.getId(), serverPlayer.getId(), 0);
        fireball.birth = this.clock;
        fireball.straight = true;
        fireball.setDeltaMovement(vec33);
        this.shots.put(fireball.getUUID(), new Shot(fireball, stand, vec33, this.clock, serverPlayer.getUUID(),
            new WaveFourCommit.Flight<>(serverPlayer, this.host.bossPlayers().stream().filter(this::ready).toList())));
        this.color(stand, (byte)2);
        this.burst(stand, (byte)1, vec3, vec33, 9);
        this.play(vec3, (SoundEvent)SoundEvents.BLAZE_SHOOT.value(), 0.76f, 0.85f);
    }

    void tickOrb(RiftMobs.Fireball fireball) {
        Shot shot = this.shots.get(fireball.getUUID());
        if (!this.valid(shot, fireball) || !this.livingRecipient(shot) || this.host.bossTick() - shot.born > 160L) {
            this.retire(fireball);
            return;
        }
        Vec3 vec3 = fireball.position();
        Vec3 vec32 = vec3.add(shot.velocity);
        Stand stand = shot.owner;
        AABB aABB = shot.reflected ? new AABB(stand.mouth(), stand.mouth()).inflate(0.64, 0.65, 0.64) : null;
        WaveFourFlight.Contact contact = WaveFourFlight.first(this.world, this.arena, vec3, vec32, shot.reflected ? List.of() : shot.flight.contacts(this.host.bossPlayers(), this::ready), aABB);
        fireball.setPos(contact.at());
        switch (contact.kind()) {
            case NONE: {
                break;
            }
            case BLOCK: {
                this.retire(fireball);
                this.burst(stand, (byte)6, contact.at(), shot.velocity, 12);
                break;
            }
            case PLAYER: {
                this.retire(fireball);
                if (!shot.reflected) {
                    this.host.waveFourDamage(contact.player(), fireball, stand.actor);
                }
                if (!this.opened) break;
                this.burst(stand, (byte)6, contact.at(), shot.velocity, 12);
                break;
            }
            case SOCKET: {
                if (shot.reflected && shot.reflectedBy != null && fireball.target() == stand.actor.getId()) {
                    this.credit(shot);
                    break;
                }
                this.retire(fireball);
            }
        }
    }

    boolean reflect(RiftMobs.Fireball fireball, DamageSource damageSource) {
        Shot shot = this.shots.get(fireball.getUUID());
        if (!this.valid(shot, fireball) || !this.livingRecipient(shot) || shot.reflected || fireball.reflected
            || !damageSource.is(DamageTypes.PLAYER_ATTACK)
            || !(damageSource.getDirectEntity() instanceof ServerPlayer serverPlayer)
            || damageSource.getEntity() != serverPlayer || !this.ready(serverPlayer)
            || !shot.flight.witnessed(serverPlayer)) return false;
        Vec3 eye = serverPlayer.getEyePosition();
        double d = Math.clamp(serverPlayer.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) + 0.54, 2.6, 4.5);
        if (eye.distanceToSqr(fireball.position()) > d * d || !this.clear(eye, fireball.position())) {
            return false;
        }
        Vec3 vec3 = WaveFourFlight.returning(fireball.position(), shot.owner.mouth());
        if (vec3.lengthSqr() < 0.001) {
            return false;
        }
        shot.reflected = true;
        shot.reflectedBy = serverPlayer.getUUID();
        shot.flight.reflectedBy(serverPlayer);
        shot.born = this.host.bossTick();
        shot.velocity = vec3;
        fireball.reflected = true;
        fireball.birth = shot.born;
        fireball.reflectedTo(fireball.owner());
        fireball.setDeltaMovement(vec3);
        fireball.syncVelocity = true;
        this.burst(shot.owner, (byte)2, fireball.position(), vec3, 16);
        this.play(fireball.position(), (SoundEvent)SoundEvents.SHIELD_BLOCK.value(), 0.9f, 1.3f);
        return true;
    }

    private boolean livingRecipient(Shot shot) {
        return shot.flight.active(this::ready);
    }

    private boolean valid(Shot shot, RiftMobs.Fireball fireball) {
        return shot != null && shot.orb == fireball && this.opened && this.world == fireball.level() && this.host.waveFourRunning() && this.generation == this.host.bossGeneration() && this.alive(shot.owner) && shot.owner.actor.getId() == fireball.owner() && shot.owner.actor.generation() == this.generation && fireball.isAlive() && fireball.obeliskShot() && fireball.entityTags().contains("copimine.gen." + this.generation);
    }

    private void credit(Shot shot2) {
        int n;
        RiftMobs.Fireball fireball = shot2.orb;
        if (!this.valid(shot2, fireball) || this.shots.remove(fireball.getUUID()) != shot2) {
            return;
        }
        fireball.discard();
        Stand stand = shot2.owner;
        this.durable.obeliskHealth[stand.slot] = n = this.durable.obeliskHealth[stand.slot] - 1;
        if (n == 0) {
            ++this.durable.progress;
        }
        if (!this.host.waveFourCheckpoint()) {
            return;
        }
        stand.actor.hp(n);
        stand.damageAt = this.clock;
        stand.charge = -1L;
        stand.locked = null;
        stand.next = Math.max(stand.next, this.clock + 21L);
        if (n > 0) {
            this.color(stand, n == 2 ? (byte)3 : 4);
            this.burst(stand, n == 2 ? (byte)3 : 4, stand.mouth(), shot2.velocity, 25);
            this.play(stand.mouth(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, n == 2 ? 1.37f : 1.04f);
        } else {
            stand.actor.discard();
            List<RiftMobs.Fireball> list = this.shots.values().stream().filter(shot -> shot.owner == stand).map(shot -> shot.orb).toList();
            list.forEach(this::retire);
            this.burst(stand, (byte)5, stand.site.base(), Vec3.ZERO, 40);
            this.play(stand.mouth(), SoundEvents.ARMOR_STAND_BREAK, 1.1f, 0.78f);
            if (this.durable.progress >= this.target) {
                this.finishAt = this.clock + 40L;
            }
        }
        this.nextFrame = 0L;
        LOG.info("WAVE4_REFLECTION_CREDIT generation={} slot={} hp={} destroyed={} player={}", new Object[]{this.generation, stand.slot, n, this.durable.progress, shot2.reflectedBy});
    }

    private void retire(RiftMobs.Fireball fireball) {
        this.shots.remove(fireball.getUUID());
        fireball.discard();
        this.nextFrame = 0L;
    }

    private boolean clear(Vec3 vec3, Vec3 vec32) {
        return EliteAbilityTerrain.stop(this.world, vec3, vec32).distanceToSqr(vec32) < 0.0016;
    }

    private void play(Vec3 vec3, SoundEvent soundEvent, float f, float f2) {
        this.host.bossSound(vec3.x, vec3.y, vec3.z, soundEvent, f, f2);
    }

    private void burst(Stand stand, byte by, Vec3 vec3, Vec3 vec32, int n) {
        int n2;
        long l = IDS.incrementAndGet();
        if (this.news.size() >= 12) {
            int n3;
            n2 = -1;
            for (n3 = 0; n3 < this.news.size(); ++n3) {
                if (this.news.get((int)n3).shards != 0) continue;
                n2 = n3;
                break;
            }
            if (n2 < 0 && by == 5) {
                for (n3 = 0; n3 < this.news.size(); ++n3) {
                    if (this.news.get((int)n3).kind == 5) continue;
                    n2 = n3;
                    break;
                }
            }
            if (n2 < 0) {
                return;
            }
            this.news.remove(n2);
        }
        n2 = by == 3 || by == 4 || by == 5 ? 1 : 0;
        double d = n2 != 0 ? WaveFourObeliskTerrain.shardFloor(this.world, stand.site.base()) : vec3.y;
        int n4 = this.news.stream().mapToInt(News::shards).sum();
        int n5 = n2 != 0 && Double.isFinite(d) ? WaveFourRules.fragments(n4, by == 5) : 0;
        float f = Double.isFinite(d) ? (float)Math.clamp(d - vec3.y, -6.0, 6.0) : 0.0f;
        this.news.add(new News(l, stand.slot, by, this.clock, n, n5, vec3, stand.site.yaw(), SealSceneTimeline.seed(stand.seed, l), vec32.normalize(), f));
        this.nextFrame = 0L;
    }

    private WaveFourFrame frame(byte by) {
        if (by != 1) {
            return new WaveFourFrame(this.generation, this.sceneId, this.clock, by, List.of(), List.of(), List.of());
        }
        List<WaveFourFrame.Tower> list = this.stands.stream().filter(this::alive).map(stand -> {
            Vec3 vec3 = stand.site.base();
            return new WaveFourFrame.Tower(stand.slot, this.durable.obeliskHealth[stand.slot], stand.phase, this.age(stand.phaseAt, 72000), this.age(stand.damageAt, 72000), vec3.x, vec3.y, vec3.z, stand.site.yaw(), stand.seed);
        }).toList();
        List<WaveFourFrame.Orb> list2 = this.shots.values().stream().filter(shot -> shot.orb.isAlive()).map(shot -> {
            Vec3 vec3 = shot.orb.position();
            Vec3 vec32 = shot.velocity;
            return new WaveFourFrame.Orb(shot.orb.getId(), shot.owner.slot, shot.reflected, this.age(shot.born, 160), vec3.x, vec3.y, vec3.z, (float)vec32.x, (float)vec32.y, (float)vec32.z);
        }).toList();
        List<WaveFourFrame.Burst> list3 = this.news.stream().map(news -> {
            Vec3 vec3 = news.point;
            Vec3 vec32 = news.dir;
            return new WaveFourFrame.Burst(news.id, news.slot, news.kind, this.age(news.since, 60), news.shards, vec3.x, vec3.y, vec3.z, news.yaw, news.seed, (float)vec32.x, (float)vec32.y, (float)vec32.z, news.floor);
        }).toList();
        return new WaveFourFrame(this.generation, this.sceneId, this.clock, (byte)1, list, list2, list3);
    }

    private int age(long l, int n) {
        return Math.clamp(this.clock - l, 0, n);
    }

    private boolean canSend(ServerPlayer serverPlayer) {
        return !serverPlayer.hasDisconnected() && serverPlayer.connection.hasClientLoaded()
            && ServerPlayNetworking.canSend(serverPlayer, WaveFourFrame.ID);
    }

    private void advertise() {
        boolean bl;
        if (!this.opened) {
            return;
        }
        boolean bl2 = bl = this.clock >= this.nextFrame;
        if (bl) {
            this.nextFrame = this.clock + 4L;
        }
        LinkedHashMap<UUID, ServerPlayer> linkedHashMap = new LinkedHashMap<UUID, ServerPlayer>();
        WaveFourFrame waveFourFrame = null;
        for (ServerPlayer object : this.host.bossPlayers()) {
            if (object.level() != this.world || !this.canSend(object)) continue;
            linkedHashMap.put(object.getUUID(), object);
            if (!bl && this.viewers.get(object.getUUID()) == object) continue;
            if (waveFourFrame == null) {
                waveFourFrame = this.frame((byte)1);
            }
            ServerPlayNetworking.send((ServerPlayer)object, waveFourFrame);
        }
        for (Map.Entry<UUID, ServerPlayer> entry : this.viewers.entrySet()) {
            if (linkedHashMap.get(entry.getKey()) == entry.getValue() || !this.canSend(entry.getValue())) continue;
            ServerPlayNetworking.send(entry.getValue(), this.frame((byte)2));
        }
        this.viewers.clear();
        this.viewers.putAll(linkedHashMap);
    }

    void leave(ServerPlayer serverPlayer) {
        if (this.viewers.remove(serverPlayer.getUUID(), serverPlayer) && this.opened && this.canSend(serverPlayer)) {
            ServerPlayNetworking.send((ServerPlayer)serverPlayer, (CustomPacketPayload)this.frame((byte)2));
        }
    }

    void clear() {
        if (this.opened) {
            for (ServerPlayer object : this.viewers.values()) {
                if (!this.canSend(object)) continue;
                ServerPlayNetworking.send((ServerPlayer)object, (CustomPacketPayload)this.frame((byte)0));
            }
        }
        this.viewers.clear();
        this.news.clear();
        for (Shot shot : this.shots.values()) {
            shot.orb.discard();
        }
        this.shots.clear();
        for (Stand stand : this.stands) {
            if (stand.actor == null) continue;
            stand.actor.discard();
        }
        this.stands.clear();
        this.opened = false;
        this.world = null;
        this.arena = null;
        this.durable = null;
        this.finishAt = -1L;
        this.nextFrame = 0L;
        this.sceneId = 0L;
        this.generation = 0L;
    }

    private static final class Stand {
        final int slot;
        final WaveFourObeliskTerrain.Site site;
        final RiftMobs.Obelisk actor;
        final long seed;
        long next;
        long charge = -1L;
        ServerPlayer locked;
        long phaseAt;
        long damageAt;
        byte phase = 0;

        Stand(int n, WaveFourObeliskTerrain.Site site, RiftMobs.Obelisk obelisk, long l, long l2) {
            this.slot = n;
            this.site = site;
            this.actor = obelisk;
            this.seed = l;
            this.next = l2 + 36L + (long)n * 11L;
            this.phaseAt = this.damageAt = l2;
        }

        Vec3 mouth() {
            return this.site.base().add(0.0, 2.22, 0.0);
        }
    }

    private static final class Shot {
        final RiftMobs.Fireball orb;
        final Stand owner;
        final UUID lockedTarget;
        final WaveFourCommit.Flight<ServerPlayer> flight;
        long born;
        Vec3 velocity;
        boolean reflected;
        UUID reflectedBy;

        Shot(RiftMobs.Fireball fireball, Stand stand, Vec3 vec3, long l, UUID uUID, WaveFourCommit.Flight<ServerPlayer> flight) {
            this.orb = fireball;
            this.owner = stand;
            this.velocity = vec3;
            this.born = l;
            this.lockedTarget = uUID;
            this.flight = flight;
        }
    }

    private record News(long id, int slot, byte kind, long since, int duration, int shards, Vec3 point, float yaw, long seed, Vec3 dir, float floor) {
    }
}
