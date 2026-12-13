package me.copimine.endevent.domain;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Samples the generated server copy of the artist-authored boss animation.
 *
 * <p>The client model is a Bedrock bone hierarchy.  A child track is not an
 * independent world transform: it is composed after every animated parent.
 * This policy keeps that rule on the server by evaluating the generated
 * pivot/parent metadata into one affine transform for each hitbox segment.
 * The animated world transform is compared with the generated bind transform,
 * so the result is a relative pose applied to the already bind-derived
 * hitbox profile. It keeps its composed rotation matrix in
 * {@link BossHitboxPose} until the OBB is built, without loading client
 * classes or resources. A legacy Euler view remains available through
 * {@link #sample(String, double)} for callers that still need the
 * renderer-facing pose shape.</p>
 */
public final class BossAnimationPosePolicy {
    private static final BossHitboxProfile PROFILE = BossHitboxProfile.canonical();
    private static final Map<BossHitboxProfile.PartKey, String> SOURCE_BONES = Map.ofEntries(
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.HEAD, 0), "head"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.CHEST, 0), "body"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.PELVIS, 0), "body"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.LEFT_UPPER_ARM, 0), "left_hand"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.LEFT_FOREARM, 0), "left_hand_low"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.RIGHT_UPPER_ARM, 0), "right_hand"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.RIGHT_FOREARM, 0), "right_hand_low"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.LEFT_LEG, 0), "group6"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.LEFT_LEG, 1), "group2"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.RIGHT_LEG, 0), "group5"),
            Map.entry(new BossHitboxProfile.PartKey(BossHitboxProfile.PartId.RIGHT_LEG, 1), "group"));

    static {
        validateSourceBoneMapping();
    }

    private BossAnimationPosePolicy() {
    }

    public static String sourceDigest() {
        return GeneratedBossAnimationPoses.SOURCE_DIGEST;
    }

    /**
     * Returns one pose for every canonical hitbox segment.  Missing tracks,
     * missing clips, and malformed animation ids deliberately resolve to the
     * bind pose rather than to guessed combat-state offsets.
     */
    public static Map<BossHitboxProfile.PartKey, BossHitboxPose> sampleSegments(
            String animationId, double elapsedTicks) {
        return sampleSegments(animationId,elapsedTicks,0D);
    }

    public static Map<BossHitboxProfile.PartKey, BossHitboxPose> sampleSegments(
            String animationId, double elapsedTicks, double beamWeight) {
        if (!Double.isFinite(elapsedTicks) || elapsedTicks < 0.0D) {
            throw new IllegalArgumentException("elapsedTicks must be finite and non-negative");
        }
        LinkedHashMap<BossHitboxProfile.PartKey, BossHitboxPose> result =
                new LinkedHashMap<>();
        for (BossHitboxProfile.Part part : PROFILE.parts()) {
            result.put(new BossHitboxProfile.PartKey(part.id(), part.segmentIndex()),
                    BossHitboxPose.NONE);
        }

        BossAnimationId canonical = BossAnimationId.fromWire(animationId);
        GeneratedBossAnimationPoses.Clip clip =
                GeneratedBossAnimationPoses.clip(canonical.wireId());
        if (clip == null) {
            return Map.copyOf(result);
        }
        double time = clip.loop()
                ? elapsedTicks % clip.lengthTicks()
                : Math.min(elapsedTicks, clip.lengthTicks());
        Map<String, Affine> animatedCache = new HashMap<>();
        Map<String, Affine> bindCache = new HashMap<>();
        for (Map.Entry<BossHitboxProfile.PartKey, String> entry : SOURCE_BONES.entrySet()) {
            BossHitboxProfile.Part part = partFor(entry.getKey());
            Affine animated = composedTransform(entry.getValue(), clip, time, canonical==BossAnimationId.CHEST_STRIKE ? smooth(beamWeight) : 0D,
                    animatedCache, new HashSet<>());
            Affine bind = composedTransform(entry.getValue(), null, 0.0D, 0D,
                    bindCache, new HashSet<>());
            if (part != null && animated != null && bind != null) {
                result.put(entry.getKey(), toPose(part, animated.compose(bind.inverse())));
            }
        }
        return Map.copyOf(result);
    }

    /**
     * Compatibility view for callers that only need the first segment of each
     * role.  Runtime hitbox code uses {@link #sampleSegments(String, double)} so
     * repeated leg roles cannot overwrite one another.
     */
    public static Map<BossHitboxProfile.PartId, BossHitboxTransformPolicy.PoseOffset> sample(
            String animationId, double elapsedTicks) {
        Map<BossHitboxProfile.PartKey, BossHitboxPose> segments =
                sampleSegments(animationId, elapsedTicks);
        EnumMap<BossHitboxProfile.PartId, BossHitboxTransformPolicy.PoseOffset> result =
                new EnumMap<>(BossHitboxProfile.PartId.class);
        for (Map.Entry<BossHitboxProfile.PartKey, BossHitboxPose> entry
                : segments.entrySet()) {
            BossHitboxProfile.Part part = partFor(entry.getKey());
            if (part != null) {
                result.putIfAbsent(entry.getKey().partId(), toPoseOffset(entry.getValue()));
            }
        }
        for (BossHitboxProfile.PartId partId : BossHitboxProfile.PartId.values()) {
            result.putIfAbsent(partId, BossHitboxTransformPolicy.PoseOffset.NONE);
        }
        return Map.copyOf(result);
    }

    private static BossHitboxProfile.Part partFor(BossHitboxProfile.PartKey key) {
        for (BossHitboxProfile.Part part : PROFILE.parts()) {
            if (new BossHitboxProfile.PartKey(part.id(), part.segmentIndex()).equals(key)) {
                return part;
            }
        }
        return null;
    }

    private static void validateSourceBoneMapping() {
        if (SOURCE_BONES.size() != PROFILE.parts().size()) {
            throw new IllegalStateException("boss animation source mapping does not cover every hitbox segment");
        }
        for (BossHitboxProfile.Part part : PROFILE.parts()) {
            BossHitboxProfile.PartKey key = new BossHitboxProfile.PartKey(
                    part.id(), part.segmentIndex());
            String boneName = SOURCE_BONES.get(key);
            if (boneName == null || GeneratedBossAnimationPoses.bone(boneName) == null) {
                throw new IllegalStateException("missing generated source bone for hitbox segment: " + key);
            }
        }
    }

    private static double smooth(double x) {
        double t=Math.min(1,Math.max(0,x));
        return t*t*(3-2*t);
    }

    // Mirrors UserEndBossAnimationPlayer.standingSlam at the authored 20 Hz clock.
    private static GeneratedBossAnimationPoses.Vec3 slamRotation(String bone, double time) {
        double coil=smooth(time/2.3)*(1-smooth((time-3.8)/1.45));
        double lift=smooth((time-1.6)/3.35)*(1-smooth((time-4.95)/.55));
        double hit=smooth((time-5)/.5)*(1-smooth((time-5.8)/2.8));
        double echo=smooth((time-5.25)/.48)*(1-smooth((time-5.9)/1.7));
        int sign=bone.startsWith("right_") ? -1 : 1;
        return switch (bone) {
            case "body" -> new GeneratedBossAnimationPoses.Vec3(9*coil-21*lift+54*hit,24*coil-8*hit,4*coil);
            case "head" -> new GeneratedBossAnimationPoses.Vec3(-6*coil+13*lift-30*hit,-20*coil+5*hit,0);
            case "left_leg", "right_leg" -> new GeneratedBossAnimationPoses.Vec3(-7*hit,sign*4*coil,0);
            case "left_leg_low", "right_leg_low" -> new GeneratedBossAnimationPoses.Vec3(9*hit,0,0);
            case "left_hand", "right_hand" -> new GeneratedBossAnimationPoses.Vec3(-124*lift-32*hit,sign*12*coil,sign*(31*coil+13*lift));
            case "left_hand_low", "right_hand_low" -> new GeneratedBossAnimationPoses.Vec3(-78*lift+12*echo,sign*26*lift,sign*(43*coil-10*echo));
            default -> new GeneratedBossAnimationPoses.Vec3(0,0,0);
        };
    }

    private static GeneratedBossAnimationPoses.Vec3 weighted(GeneratedBossAnimationPoses.Vec3 v,double weight) {
        return new GeneratedBossAnimationPoses.Vec3(v.x()*weight,v.y()*weight,v.z()*weight);
    }

    private static Affine composedTransform(
            String boneName,
            GeneratedBossAnimationPoses.Clip clip,
            double time, double beamWeight,
            Map<String, Affine> cache,
            Set<String> visiting) {
        Affine cached = cache.get(boneName);
        if (cached != null) {
            return cached;
        }
        GeneratedBossAnimationPoses.BoneDefinition definition =
                GeneratedBossAnimationPoses.bone(boneName);
        if (definition == null || !visiting.add(boneName)) {
            return null;
        }
        GeneratedBossAnimationPoses.BoneTrack track = clip == null ? null : clip.bones().get(boneName);
        GeneratedBossAnimationPoses.Vec3 bindRotation = definition.bindRotation();
        GeneratedBossAnimationPoses.Vec3 animationRotation = sample(
                track == null ? null : track.rotation(), time);
        GeneratedBossAnimationPoses.Vec3 position = sample(
                track == null ? null : track.position(), time);
        if (clip!=null && clip==GeneratedBossAnimationPoses.clip("GROUND_SLAM")) {
            animationRotation=slamRotation(boneName,time/20D);
            position=new GeneratedBossAnimationPoses.Vec3(0,0,0);
        } else if (beamWeight>0 && (boneName.contains("leg") || boneName.startsWith("group"))) {
            var brace=GeneratedBossAnimationPoses.clip("GROUND_SLAM").bones().get(boneName);
            if (brace!=null) {
                animationRotation=weighted(sample(brace.rotation(),60D),beamWeight);
                position=weighted(sample(brace.position(),60D),beamWeight);
            }
        }
        BossOrientedHitboxPolicy.Matrix3 localRotation = BossOrientedHitboxPolicy.Matrix3.euler(
                new BossOrientedHitboxPolicy.Euler(
                        component(bindRotation, 0) + component(animationRotation, 0),
                        component(bindRotation, 1) + component(animationRotation, 1),
                        component(bindRotation, 2) + component(animationRotation, 2)));
        BossOrientedHitboxPolicy.Vec3 pivot = toOriented(definition.pivot());
        BossOrientedHitboxPolicy.Vec3 localTranslation = pivot
                .subtract(localRotation.transform(pivot))
                .add(toOriented(position));
        Affine local = new Affine(localRotation, localTranslation);
        Affine result;
        if (definition.parent() == null) {
            result = local;
        } else {
            Affine parent = composedTransform(definition.parent(), clip, time, beamWeight, cache, visiting);
            if (parent == null) {
                visiting.remove(boneName);
                return null;
            }
            result = parent.compose(local);
        }
        visiting.remove(boneName);
        cache.put(boneName, result);
        return result;
    }

    private static BossHitboxPose toPose(
            BossHitboxProfile.Part part, Affine transform) {
        BossOrientedHitboxPolicy.Vec3 pivot = new BossOrientedHitboxPolicy.Vec3(
                part.posePivotModel().x(), part.posePivotModel().y(), part.posePivotModel().z());
        BossOrientedHitboxPolicy.Vec3 movedPivot = transform.apply(pivot);
        BossOrientedHitboxPolicy.Vec3 translation = movedPivot.subtract(pivot);
        return new BossHitboxPose(translation.x(), translation.y(), translation.z(),
                transform.linear());
    }

    private static BossHitboxTransformPolicy.PoseOffset toPoseOffset(BossHitboxPose pose) {
        BossOrientedHitboxPolicy.Euler euler = toEuler(pose.rotation());
        return new BossHitboxTransformPolicy.PoseOffset(
                pose.translationModelX(), pose.translationModelY(), pose.translationModelZ(),
                euler.pitchDegrees(), euler.yawDegrees(), euler.rollDegrees());
    }

    private static BossOrientedHitboxPolicy.Euler toEuler(BossOrientedHitboxPolicy.Matrix3 matrix) {
        // Matrix3.euler uses Rx * Ry * Rz.  This is the same inverse order
        // used by the client coordinate helper: m02 is sin(yaw), while the
        // pitch/roll pairs share cos(yaw).  Do not use hypot(m02,m22) here;
        // it mixes the yaw and pitch terms and is wrong for combined poses.
        double yaw = Math.asin(Math.max(-1.0D, Math.min(1.0D, matrix.m02())));
        double cosineYaw = Math.cos(yaw);
        double pitch;
        double roll;
        if (Math.abs(cosineYaw) > 1.0E-8D) {
            pitch = Math.atan2(-matrix.m12(), matrix.m22());
            roll = Math.atan2(-matrix.m01(), matrix.m00());
        } else {
            pitch = 0.0D;
            roll = Math.atan2(matrix.m10(), matrix.m11());
        }
        return new BossOrientedHitboxPolicy.Euler(
                Math.toDegrees(pitch), Math.toDegrees(yaw), Math.toDegrees(roll));
    }

    private static double component(GeneratedBossAnimationPoses.Vec3 vector, int axis) {
        return switch (axis) {
            case 0 -> vector.x();
            case 1 -> vector.y();
            case 2 -> vector.z();
            default -> throw new IllegalArgumentException("unknown vector axis: " + axis);
        };
    }

    private static BossOrientedHitboxPolicy.Vec3 toOriented(
            GeneratedBossAnimationPoses.Vec3 vector) {
        return new BossOrientedHitboxPolicy.Vec3(vector.x(), vector.y(), vector.z());
    }

    private static GeneratedBossAnimationPoses.Vec3 sample(
            GeneratedBossAnimationPoses.Channel channel, double time) {
        if (channel == null || channel.frames().isEmpty()) {
            return new GeneratedBossAnimationPoses.Vec3(0.0D, 0.0D, 0.0D);
        }
        List<GeneratedBossAnimationPoses.Keyframe> frames = channel.frames();
        if (time <= frames.get(0).timeTicks()) {
            return frames.get(0).vector();
        }
        GeneratedBossAnimationPoses.Keyframe last = frames.get(frames.size() - 1);
        if (time >= last.timeTicks()) {
            return last.vector();
        }
        for (int index = 1; index < frames.size(); index++) {
            GeneratedBossAnimationPoses.Keyframe next = frames.get(index);
            if (time <= next.timeTicks()) {
                GeneratedBossAnimationPoses.Keyframe previous = frames.get(index - 1);
                double span = next.timeTicks() - previous.timeTicks();
                double amount = span <= 0.0D ? 1.0D
                        : (time - previous.timeTicks()) / span;
                return lerp(previous.vector(), next.vector(), amount);
            }
        }
        return last.vector();
    }

    private static GeneratedBossAnimationPoses.Vec3 lerp(
            GeneratedBossAnimationPoses.Vec3 first,
            GeneratedBossAnimationPoses.Vec3 second,
            double amount) {
        return new GeneratedBossAnimationPoses.Vec3(
                first.x() + (second.x() - first.x()) * amount,
                first.y() + (second.y() - first.y()) * amount,
                first.z() + (second.z() - first.z()) * amount);
    }

    private record Affine(BossOrientedHitboxPolicy.Matrix3 linear,
                          BossOrientedHitboxPolicy.Vec3 translation) {
        private Affine {
            if (linear == null || translation == null) {
                throw new IllegalArgumentException("affine transform is required");
            }
        }

        private BossOrientedHitboxPolicy.Vec3 apply(BossOrientedHitboxPolicy.Vec3 point) {
            return linear.transform(point).add(translation);
        }

        private Affine compose(Affine child) {
            return new Affine(linear.multiply(child.linear),
                    linear.transform(child.translation).add(translation));
        }

        private Affine inverse() {
            BossOrientedHitboxPolicy.Matrix3 inverse = linear.transpose();
            return new Affine(inverse, inverse.transform(translation.scale(-1.0D)));
        }
    }
}
