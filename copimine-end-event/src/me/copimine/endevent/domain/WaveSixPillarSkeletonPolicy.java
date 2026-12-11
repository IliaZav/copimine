package me.copimine.endevent.domain;

/**
 * Authoritative rules for the Wave 6 elite skeleton that holds the final pillar.
 *
 * <p>This is the ONLY skeleton-on-a-pillar mechanic in the whole event. The
 * master rebuild is explicit that no boss phase may add skeleton towers, so this
 * policy is deliberately scoped to Wave 6 and never consulted by the Rift
 * Guardian.</p>
 *
 * <p>The skeleton is a normal killable actor. It patrols the top platform,
 * fires real modelled bone projectiles with a triple shot and a second elite
 * ability, and threatens the party while they line the Ram up. When the final
 * pillar is destroyed a survivor drops to the arena floor and keeps fighting
 * rather than becoming an unreachable orphan on a pillar that no longer
 * exists.</p>
 */
public final class WaveSixPillarSkeletonPolicy {
    /** Where the skeleton stands, measured from the final pillar's centre. */
    public enum Movement { PLATFORM, FALLING, GROUNDED }

    public static final double SCALE = 1.4D;
    public static final double PATROL_SPEED = .14D;
    public static final double POSITION_TOLERANCE = .06D;
    public static final int LANDING_SEARCH_RADIUS = 12;

    private static final double PERCH_CLEARANCE = .3D;

    public static double platformPatrolRadius(int impacts) {
        return RiftRamPolicy.pillarColliderHalfWidth(impacts) + 1D + PERCH_CLEARANCE;
    }

    public static double platformDeckWidth(int impacts) {
        double authored = RiftRamPolicy.FINAL_PILLAR_CAP_WIDTH * RiftRamPolicy.pillarFootprintShrink(impacts);
        return Math.max(authored, 2D * (platformPatrolRadius(impacts) + .43D));
    }

    /** Face the target from the lip beyond the real, block-aligned shaft. */
    public static double[] firingPerch(double centreX, double centreZ, double dx, double dz, int impacts) {
        int half = RiftRamPolicy.pillarColliderHalfWidth(impacts);
        if (Math.abs(dx) >= Math.abs(dz)) return new double[]{perchOffset(centreX, dx, half), 0D};
        return new double[]{0D, perchOffset(centreZ, dz, half)};
    }

    private static double perchOffset(double centre, double direction, int half) {
        double near = Math.floor(centre - half) - centre;
        return direction >= 0D ? near + 2D * half + PERCH_CLEARANCE : near - PERCH_CLEARANCE;
    }

    public static boolean onPlatform(double dx, double dy, double dz, int impacts) {
        double radius = platformPatrolRadius(impacts);
        return Math.hypot(dx, dz) <= radius + POSITION_TOLERANCE
                && Math.abs(dy - RiftRamPolicy.pillarPlatformHeight(impacts)) <= POSITION_TOLERANCE;
    }
    /** How far it may wander across the top platform, in blocks. */
    public static final double PATROL_RADIUS = 2.6D;

    public static final int TRIPLE_SHOT_ARROWS = 3;
    /** Half-angle between the spread arrows, in degrees. */
    public static final double TRIPLE_SHOT_SPREAD_DEGREES = 7.0D;
    public static final double TRIPLE_SHOT_SPEED = 2.4D;

    /**
     * The second ability: real arrows that fall out of the air onto the target.
     *
     * <p>The shipped "bone rain" was a second horizontal fan fired from the
     * skeleton's bow, so it was the triple shot with a different spread and the
     * name promised a mechanic the wave never had. A rain volley now spawns its
     * arrows high above the target and lets gravity carry them down, which is a
     * genuinely different attack: it cannot be dodged sideways from cover and it
     * forces the party to keep moving rather than stand behind the Ram.</p>
     */
    public static final int BONE_RAIN_ARROWS = 3;
    /** Horizontal radius of the landing pattern around the target, in blocks. */
    public static final double BONE_RAIN_SPREAD = 1.7D;
    /** Spawn height above the target's feet, in blocks. */
    public static final double BONE_RAIN_HEIGHT = 11.0D;
    /** Initial downward push, so the drop is readable from the first tick. */
    public static final double BONE_RAIN_SPEED = 0.55D;
    /** How close to the floor the actor must be before a fall counts as landed. */
    public static final double FALL_LANDING_TOLERANCE = 0.9D;
    /**
     * How long a real fall may take before the runtime settles it on the floor.
     *
     * <p>This ceiling prevents a ledge or trench from stranding the actor.</p>
     */
    public static final int FALL_TIMEOUT_TICKS = 60;

    public static final int TRIPLE_SHOT_COOLDOWN_TICKS = 70;
    public static final int BONE_RAIN_COOLDOWN_TICKS = 120;
    public static final int SPIRE_LANCE_COOLDOWN_TICKS = 175;
    /** It repositions this often so it is never a stationary turret. */
    public static final int REPOSITION_TICKS = 50;

    // --- §6.7 sky hail: a real three-volley bombardment --------------------
    /** Three separated volleys, never one long WAVE_WINDUP. */
    public static final int SKY_HAIL_VOLLEYS = 3;
    /** The whole attack releases 18–30 arrows depending on the roster. */
    public static final int SKY_HAIL_MIN_ARROWS = 18;
    public static final int SKY_HAIL_MAX_ARROWS = 30;
    /** Fixed 10×10 area around the locked centre. */
    public static final double SKY_HAIL_AREA_HALF = 5.0D;
    /** First charge stage: the marksman raises the bow and aims upward. */
    public static final int SKY_HAIL_AIM_TICKS = 26;
    /** Second, distinct stage: the held aim flares before the first volley. */
    public static final int SKY_HAIL_HOLD_TICKS = 22;
    /** Gap between the three volleys, so they read as three attacks. */
    public static final int SKY_HAIL_VOLLEY_GAP_TICKS = 16;
    /** Arrows spawn this high above the target, clipped by a real ceiling. */
    public static final double SKY_HAIL_HEIGHT = 12.0D;
    /** Never spawn within this distance of a solid ceiling. */
    public static final double SKY_HAIL_CEILING_MARGIN = 1.5D;
    /** Blast radius of one falling arrow's landing. */
    public static final double SKY_HAIL_IMPACT_RADIUS = 1.35D;
    /** One counted hit per player per volley, no matter how dense the pattern. */
    public static final int SKY_HAIL_MAX_HITS_PER_PLAYER = 1;
    public static final double SKY_HAIL_DAMAGE = 5.0D;
    public static final int SKY_HAIL_COOLDOWN_TICKS = 230;

    // --- §6.7 rupture bolt: a separate heavy charge with a real AoE ---------
    public static final int RUPTURE_CHARGE_TICKS = 34;
    public static final double RUPTURE_RADIUS = 4.0D;
    public static final double RUPTURE_DAMAGE = 8.0D;
    public static final double RUPTURE_SPEED = 1.25D;
    /** Longest a rupture bolt may fly before it expires without damage. */
    public static final int RUPTURE_FLIGHT_TICKS = 70;
    public static final int RUPTURE_COOLDOWN_TICKS = 190;

    /** Arrow lifetime ceiling, so a stray shot can never live forever. */
    public static final int PROJECTILE_LIFETIME_TICKS = 120;

    public static final double HEALTH = 60.0D;
    public static final double ARROW_DAMAGE = 4.0D;
    public static final double SPIRE_LANCE_DAMAGE = 7.0D;
    public static final double SPIRE_LANCE_SPEED = 1.45D;

    private WaveSixPillarSkeletonPolicy() {
    }

    /** Which elite ability the skeleton should use, if any. */
    public enum Ability {
        NONE, TRIPLE_SHOT, BONE_RAIN, SKY_HAIL, RUPTURE_ARROW,
        /** Retired technical id kept so an older checkpoint cannot crash. */
        SPIRE_LANCE
    }

    /**
     * The three §6.7 arrow types.
     *
     * <p>They are explicit, so the host never has to guess a projectile's
     * behaviour from its damage value: the triple fan flies straight, the sky
     * hail falls, and the rupture bolt detonates with its own AoE.</p>
     */
    public enum ArrowKind { TRIPLE, RAIN, RUPTURE }

    public static int warningTicks(Ability ability) {
        return switch (ability) {
            case SKY_HAIL -> SKY_HAIL_AIM_TICKS + SKY_HAIL_HOLD_TICKS;
            case RUPTURE_ARROW, SPIRE_LANCE -> RUPTURE_CHARGE_TICKS;
            case BONE_RAIN -> 32;
            case TRIPLE_SHOT -> 14;
            default -> 0;
        };
    }

    /**
     * The §6.7 rotation: the heavy rupture bolt when it is in range, then the
     * three-volley sky hail, then the basic triple shot. The retired bone rain
     * is no longer selected because the hail supersedes it, but its constants
     * stay so an older checkpoint still deserialises.
     */
    public static Ability nextAbility(int now, int lastTriple, int lastRain, int lastHail,
                                      int lastRupture, boolean hasTarget, double range) {
        if (!hasTarget || now < 0 || !Double.isFinite(range) || range > 29D) return Ability.NONE;
        if (range >= 8D && elapsed(now, lastRupture) >= RUPTURE_COOLDOWN_TICKS) {
            return Ability.RUPTURE_ARROW;
        }
        if (elapsed(now, lastHail) >= SKY_HAIL_COOLDOWN_TICKS) return Ability.SKY_HAIL;
        if (elapsed(now, lastTriple) >= TRIPLE_SHOT_COOLDOWN_TICKS) return Ability.TRIPLE_SHOT;
        return Ability.NONE;
    }

    /**
     * How many arrows one sky-hail attack releases for a given roster.
     *
     * <p>The specification asks for 18–30 arrows across three volleys; the total
     * grows with the number of participants so a full party still faces real
     * density, and it is always divisible by three so every volley is a real
     * volley instead of one heavy release and two empty ones.</p>
     */
    public static int skyHailArrows(int players) {
        int arrows = Math.max(SKY_HAIL_MIN_ARROWS,
                Math.min(SKY_HAIL_MAX_ARROWS, Math.max(1, players) * 4));
        return Math.max(SKY_HAIL_VOLLEYS,
                (arrows / SKY_HAIL_VOLLEYS) * SKY_HAIL_VOLLEYS);
    }

    /**
     * Deterministic landing offsets for one sky-hail attack.
     *
     * <p>Every point sits inside the fixed 10×10 area and the points are spread
     * on a golden-angle spiral, so the three volleys read as overlapping
     * bombardments instead of three identical rings. Volley {@code v} uses only
     * offsets {@code [v*n, (v+1)*n)}; the runtime releases them separately.</p>
     */
    public static double[][] skyHailOffsets(int arrows) {
        int perVolley = Math.max(1, arrows / SKY_HAIL_VOLLEYS);
        double[][] out = new double[perVolley * SKY_HAIL_VOLLEYS][];
        int index = 0;
        for (int volley = 0; volley < SKY_HAIL_VOLLEYS; volley++) {
            for (int slot = 0; slot < perVolley; slot++) {
                double radius = SKY_HAIL_AREA_HALF
                        * Math.sqrt((slot + 0.5D) / perVolley) * 0.97D;
                double angle = slot * 2.399963D + volley * 0.9D;
                out[index++] = new double[]{Math.cos(angle) * radius, Math.sin(angle) * radius};
            }
        }
        return out;
    }

    /**
     * Choose the next ability.
     *
     * <p>The heavier volley is preferred once it is off cooldown so the two
     * abilities actually alternate instead of the triple shot monopolising the
     * fight. Both respect their own cooldown, and neither fires without a live
     * target.</p>
     *
     * @param nowTick      current encounter tick
     * @param lastTriple    tick of the last triple shot, or a sentinel before the first
     * @param lastBoneRain  tick of the last bone rain, or a sentinel before the first
     * @param hasTarget     whether an eligible player is visible and reachable
     */
    public static Ability nextAbility(int nowTick, int lastTriple, int lastBoneRain, boolean hasTarget) {
        // Prefer the heavier attack so the three modes alternate instead of the
        // triple shot monopolising the fight: bone rain, then triple, then rain.
        if (!hasTarget || nowTick < 0) return Ability.NONE;
        if (elapsed(nowTick, lastBoneRain) >= BONE_RAIN_COOLDOWN_TICKS) return Ability.BONE_RAIN;
        if (elapsed(nowTick, lastTriple) >= TRIPLE_SHOT_COOLDOWN_TICKS) return Ability.TRIPLE_SHOT;
        return Ability.NONE;
    }
    private static int elapsed(int now, int last) {
        // A negative or future sentinel means "never used", which is always ready.
        if (last < 0 || last > now) return Integer.MAX_VALUE;
        return now - last;
    }

    /**
     * Horizontal offsets for the triple shot, as unit vectors.
     *
     * <p>The centre arrow is aimed straight at the target; the two flanking
     * arrows are rotated by the spread angle in opposite directions. The caller
     * supplies the already-normalised aim direction so this stays pure.</p>
     *
     * @return {x,z} pairs, always {@link #TRIPLE_SHOT_ARROWS} of them
     */
    public static double[][] tripleShotDirections(double aimX, double aimZ) {
        return spread(aimX, aimZ, TRIPLE_SHOT_ARROWS, TRIPLE_SHOT_SPREAD_DEGREES);
    }

    /**
     * Deterministic landing offsets for one rain volley.
     *
     * <p>The pattern is centred on the target and spread on a golden-angle ring,
     * so a volley always covers the same shape relative to the victim without
     * needing randomness. Offsets are horizontal only; the runtime adds
     * {@link #BONE_RAIN_HEIGHT} above the target's feet.</p>
     *
     * @return {@code {dx,dz}} pairs, always {@link #BONE_RAIN_ARROWS} of them
     */
    public static double[][] boneRainOffsets() {
        double[][] out = new double[BONE_RAIN_ARROWS][];
        for (int i = 0; i < BONE_RAIN_ARROWS; i++) {
            if (i == 0) {
                out[i] = new double[]{0.0D, 0.0D};
                continue;
            }
            double angle = (i - 1) * 2.399963D;
            double radius = BONE_RAIN_SPREAD;
            out[i] = new double[]{Math.cos(angle) * radius, Math.sin(angle) * radius};
        }
        return out;
    }

    /**
     * Fan a set of unit directions symmetrically around the aim vector.
     *
     * <p>A degenerate aim produces no arrows rather than a burst along the axis
     * origin, so a skeleton that has lost its target cannot fire into itself.</p>
     */
    public static double[][] spread(double aimX, double aimZ, int count, double halfAngleDegrees) {
        double length = Math.hypot(aimX, aimZ);
        if (!Double.isFinite(length) || length < 1.0E-6D || count < 1) return new double[0][];
        double baseX = aimX / length;
        double baseZ = aimZ / length;
        double[][] out = new double[count][];
        for (int i = 0; i < count; i++) {
            // Spread evenly across [-half, +half].
            double offset = count == 1 ? 0.0D
                    : -halfAngleDegrees + (2.0D * halfAngleDegrees) * i / (count - 1);
            double radians = Math.toRadians(offset);
            double cos = Math.cos(radians);
            double sin = Math.sin(radians);
            out[i] = new double[]{
                    baseX * cos - baseZ * sin,
                    baseX * sin + baseZ * cos
            };
        }
        return out;
    }

    /**
     * Everything above the arena floor the marksman can legitimately occupy:
     * the floor itself and the whole platform, including the patrol and its
     * pose. A08/V7-86: this is the one restore contract. A hard-coded three
     * blocks rejected a real platform actor and a legitimately landed one.
     */
    public static final double ROLE_VOLUME_ABOVE_FLOOR = 4.0D + RiftRamPolicy.FINAL_PILLAR_HEIGHT;

    /**
     * A08/V7-86: whether a saved feet height is a plausible marksman position.
     * The actor may be on the platform, mid-fall or on the floor; all three are
     * inside the role volume. A position outside it is a corrupt checkpoint,
     * not a mode difference.
     */
    public static boolean savedHeightPlausible(double feetY, double floorY) {
        return Double.isFinite(feetY) && Double.isFinite(floorY)
                && feetY >= floorY + 0.5D
                && feetY <= floorY + ROLE_VOLUME_ABOVE_FLOOR;
    }

    /** Whether the skeleton should pick a new spot on the platform. */
    public static boolean shouldReposition(int nowTick, int lastMoveTick) {
        if (nowTick < 0) return false;
        if (lastMoveTick < 0 || lastMoveTick > nowTick) return true;
        return nowTick - lastMoveTick >= REPOSITION_TICKS;
    }

    /**
     * A patrol offset across the platform, deterministic per step.
     *
     * <p>The skeleton must not stand still, and it must not wander off the
     * pillar either: the offset is always inside {@link #PATROL_RADIUS}.</p>
     */
    public static double[] patrolOffset(int step) {
        double angle = step * 2.399963D; // golden angle, so it never repeats a line
        double radius = PATROL_RADIUS * 0.75D;
        return new double[]{Math.cos(angle) * radius, Math.sin(angle) * radius};
    }

    /**
     * Whether a dropped skeleton has physically reached the arena floor.
     *
     * <p>The shipped drop teleported the actor to the floor and declared itself
     * landed in the same call, so the "fall" was a position write that a client
     * could never render and a checkpoint could record before any physics ran.
     * The fall is now real: gravity is enabled and this predicate observes the
     * actor's own ground contact near the floor before the drop is treated as
     * complete.</p>
     *
     * @param feetY    the actor's current feet Y after physics
     * @param floorY   the encounter floor Y
     * @param grounded whether the server reports the actor on the ground
     */
    public static boolean hasLanded(double feetY, double floorY, boolean grounded) {
        return grounded && Double.isFinite(feetY) && Double.isFinite(floorY)
                && feetY >= floorY - FALL_LANDING_TOLERANCE
                && feetY <= floorY + 1.0D + FALL_LANDING_TOLERANCE;
    }

    /**
     * Whether a survivor drops to the floor.
     *
     * <p>Every accepted collision on the final pillar is checked; only the one
     * that collapses it moves the skeleton. A skeleton already dead never drops,
     * and a drop can only be triggered once because the pillar is gone after.</p>
     */
    public static boolean shouldFall(int acceptedImpacts, boolean skeletonAlive, boolean alreadyFallen) {
        return skeletonAlive && !alreadyFallen && RiftRamPolicy.eliteSkeletonFallsOn(acceptedImpacts);
    }

    /**
     * The encounter may only complete once the skeleton has been dealt with.
     *
     * <p>The Ram cannot be killed while any plate holds, so in practice the
     * skeleton either dies on the pillar or lands on the floor; either way the
     * wave must not leave it behind as a live actor.</p>
     */
    public static boolean encounterMayComplete(boolean skeletonAlive, boolean skeletonOnPillar) {
        // A skeleton still up on a destroyed pillar is an orphan: refuse.
        return !skeletonOnPillar;
    }
}
