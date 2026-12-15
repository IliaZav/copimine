package me.copimine.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

/**
 * Unregistered renderer view. Never tick vanilla physics, item effects or networking.
 *
 * <p>Everything the vanilla {@code AvatarRenderer} reads about the copy's body —
 * pose, gait, swing, item use, hurt flash, death — is projected here from the
 * server's authoritative semantic frame, so the copy animates with the real
 * vanilla player animation code rather than an authored substitute.</p>
 */
public final class EchoPlayerView extends RemotePlayer {
    private static final EquipmentSlot[] VISIBLE_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST,
            EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

    private EchoPresentationState.View semantic;
    private PlayerSkin skin;
    private int equipmentVersion = -1;
    private final java.util.EnumMap<EquipmentSlot,ItemStack> initialGear = new java.util.EnumMap<>(EquipmentSlot.class);

    ItemStack resolveGear(EquipmentSlot slot, ItemStack received, net.minecraft.world.entity.player.Player owner) {
        if (!received.isEmpty()) {
            initialGear.put(slot, ItemStack.EMPTY);
            return received;
        }
        if (owner == null || !isReplicaOf(owner.getUUID()) || slot == EquipmentSlot.OFFHAND) return received;
        // One visual snapshot only. Never copy a later inventory change or resurrect broken gear.
        if (!initialGear.containsKey(slot)) {
            var stack = owner.getItemBySlot(slot);
            if (slot == EquipmentSlot.MAINHAND && !stack.is(net.minecraft.tags.ItemTags.SWORDS))
                stack = ItemStack.EMPTY;
            initialGear.put(slot, stack.copy());
        }
        return initialGear.get(slot);
    }
    /** Materialisation and eye-glow ramp, measured from the first drawn frame. */
    private final EchoAppearanceClock appearance = new EchoAppearanceClock();

    public EchoPlayerView(ClientLevel world, EchoPresentationState.Frame frame) {
        super(world, new GameProfile(frame.presentationId(), "RiftEcho"));
        // A detached view is never inserted into ClientLevel, so the level never
        // assigns it an entity id and Entity.id stays 0. Vanilla's
        // ItemModelResolver.updateForLiving (reached from
        // AvatarRenderer.extractRenderState) calls getId(), which throws
        // "Tried to access entity ID before ID assignment" for id 0. Assign a
        // deterministic negative id derived from the presentation identity so
        // the vanilla avatar path is renderable without a second world actor.
        setId(EchoPresentationIds.presentationEntityId(frame.presentationId()));
        skin = DefaultPlayerSkin.get(frame.owner());
        // All vanilla outer skin layers are enabled only on this detached view.
        getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7f);
    }

    /**
     * Deterministic, always-negative, never-zero presentation entity id.
     *
     * <p>Delegates to {@link EchoPresentationIds} so the derivation can be
     * unit-tested without bootstrapping the game registries.</p>
     */
    static int presentationEntityId(java.util.UUID presentationId) {
        return EchoPresentationIds.presentationEntityId(presentationId);
    }

    public void project(LivingEntity carrier, EchoPresentationState.View view, PlayerSkin ownerSkin,
                        boolean animationTick) {
        semantic = view;
        if (ownerSkin != null) skin = ownerSkin;
        var frame = view.frame();
        xo = carrier.xo; yo = carrier.yo; zo = carrier.zo;
        xOld = carrier.xOld; yOld = carrier.yOld; zOld = carrier.zOld;
        setPos(carrier.position());
        setDeltaMovement(carrier.getDeltaMovement());
        setOnGround(carrier.onGround());
        setYRot(carrier.getYRot()); yRotO = carrier.yRotO;
        setXRot(carrier.getXRot()); xRotO = carrier.xRotO;
        yBodyRot = carrier.yBodyRot; yBodyRotO = carrier.yBodyRotO;
        yHeadRot = carrier.yHeadRot; yHeadRotO = carrier.yHeadRotO;
        setPose(frame.pose() == EchoPresentationState.Pose.CROUCHING ? Pose.CROUCHING : Pose.STANDING);
        setShiftKeyDown(frame.pose() == EchoPresentationState.Pose.CROUCHING);
        setSprinting(frame.sprinting());
        setMainArm(carrier.getMainArm());
        tickCount = carrier.tickCount;
        fallDistance = carrier.fallDistance;
        setHealth(carrier.getHealth());
        // The real carrier is the sole selection/HP authority. This detached
        // view is never inserted into ClientWorld or a network player list.
        setBoundingBox(carrier.getBoundingBox());
        projectEquipment(carrier, frame.equipmentVersion(), animationTick);
        if (animationTick) {
            // Reuse vanilla gait evaluation without super.tick(), which would
            // simulate a second actor and could consume items. Swing, use and
            // hurt timelines are driven by EchoVanillaRenderer from receipts.
            calculateEntityAnimation(false);
        }
    }

    private void projectEquipment(LivingEntity carrier, int version, boolean animationTick) {
        if (equipmentVersion != version || animationTick) {
            EchoVanillaRenderer.projectEquipment(this, carrier, version, equipmentVersion != version);
        }
    }

    /**
     * Record the first drawn frame. Called by the renderer before it reads the
     * appearance clocks, so a copy's arrival is measured from when the player
     * could first see it, not from when the server bound the actor.
     */
    void markAppeared(long nowMillis) {
        appearance.mark(nowMillis);
    }

    /** 0 on the first drawn frame, 1 once the body has fully materialised. */
    float spawnProgress(long nowMillis) {
        return appearance.spawn(nowMillis);
    }

    /** 0 while the eyes are still dark, rising to 1 once they have lit fully. */
    float eyeGlow(long nowMillis) {
        return appearance.eyeGlow(nowMillis);
    }

    /** Used by {@link EchoVanillaRenderer#projectEquipment} to write the projected version. */
    boolean isReplicaOf(java.util.UUID owner) {
        return semantic != null && semantic.frame().owner().equals(owner);
    }

    void setEquipmentVersion(int version) { equipmentVersion = version; }

    @Override public PlayerSkin getSkin() { return skin == null ? super.getSkin() : skin; }
    @Override public boolean isUsingItem() {
        return semantic != null && semantic.frame().hand() != EchoPresentationState.UseHand.NONE
                && semantic.frame().useDuration() > 0 && semantic.frame().deathTicks() == 0;
    }
    @Override public InteractionHand getUsedItemHand() {
        return semantic != null && semantic.frame().hand() == EchoPresentationState.UseHand.OFF
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }
    @Override public ItemStack getUseItem() { return isUsingItem() ? getItemInHand(getUsedItemHand()) : ItemStack.EMPTY; }
    @Override public int getTicksUsingItem() { return isUsingItem() ? semantic.useElapsed() : 0; }
    @Override public int getUseItemRemainingTicks() {
        return isUsingItem() ? Math.max(0, getUseItem().getUseDuration(this) - semantic.useElapsed()) : 0;
    }
}
