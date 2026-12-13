package me.copimine.endevent.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.copimine.client.EndRiftTentacleAnimator;
import me.copimine.client.EndRiftTentaclePose.BoneTransform;
import me.copimine.client.EndRiftTentaclePose.TentaclePose;
import me.copimine.client.EndRiftTentacleWorldScalePolicy;
import me.copimine.client.KaguneModelImporter;
import me.copimine.client.KaguneModelImporter.Vec3;
import me.copimine.client.TentacleRigTransformPolicy;
import org.bukkit.Location;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Evaluates the six visible cuboids of the active 26.3 Kagune rig. */
public final class PermanentKaguneRig {
    public static final int BODY_SECTION = 2;
    public static final int GRIP_SECTION = 4;
    public static final double SLIME_SIZE_ONE_WIDTH = 0.52D;
    private static final double PICK_MARGIN = 0.12D;
    private static final KaguneModelImporter.ImportedModel MODEL = KaguneModelImporter.load();
    private static final List<String> GROUPS = List.of(
            "1layer", "1layer2", "2layer", "2layer2", "3layer", "3layer2");

    private PermanentKaguneRig() {}

    public static int sectionCount() {
        return GROUPS.size();
    }

    public static List<Section> sample(Location root, UUID id, String animation,
                                       double elapsedTicks, int durationTicks) {
        return sample(root, id, animation, elapsedTicks, durationTicks, "PERMANENT");
    }

    public static List<Section> sample(Location root, UUID id, String animation,
                                       double elapsedTicks, int durationTicks, String role) {
        long seed = EndRiftTentacleAnimator.stableSeed(id.toString());
        TentaclePose pose = EndRiftTentacleAnimator.poseAt(
                animation, Math.round(Math.max(0D, elapsedTicks) * 50D), durationTicks * 50L, seed);
        if ("UNDER_PLAYER".equals(role)) {
            pose=EndRiftTentacleAnimator.ambushPose(animation,Math.round(Math.max(0D,elapsedTicks)*50D),
                    durationTicks*50L,seed);
        }
        return samplePose(root, pose, role);
    }

    /** Project an already-sampled pose, so the server sweep and its client share one bend. */
    public static List<Section> samplePose(Location root, TentaclePose pose, String role) {
        float width = EndRiftTentacleWorldScalePolicy.widthScaleForRole(pose.rigScale(), role);
        float height = EndRiftTentacleWorldScalePolicy.lengthScaleForRole(pose.rigScale(), role);
        Matrix4f rootMatrix = new Matrix4f().rotateY((float) Math.toRadians(-root.getYaw()))
                .rotateX((float) Math.toRadians(root.getPitch()))
                .scale(width, height, width).mul(delta(pose.root(), Vec3.ZERO, Vec3.ZERO));
        Map<String, Matrix4f> matrices = new HashMap<>();
        List<BoneTransform> transforms = List.of(pose.base(), pose.seg_01(), pose.seg_02(),
                pose.seg_03(), pose.seg_04(), pose.seg_05());
        for (KaguneModelImporter.Bone bone : MODEL.bones()) {
            String parent = bone.parentName();
            Vec3 parentOrigin = parent == null ? Vec3.ZERO : MODEL.bonesByName().get(parent).origin();
            Matrix4f parentMatrix = parent == null ? rootMatrix : matrices.get(parent);
            int index = GROUPS.indexOf(bone.name());
            BoneTransform transform = index < 0 ? BoneTransform.identity() : transforms.get(index);
            matrices.put(bone.name(), new Matrix4f(parentMatrix)
                    .mul(delta(transform, bone.origin().subtract(parentOrigin), bone.rotation())));
        }
        List<Section> sections = new ArrayList<>(GROUPS.size());
        for (KaguneModelImporter.Cuboid cuboid : MODEL.elements()) {
            KaguneModelImporter.Bone bone = MODEL.bonesByName().get(cuboid.boneName());
            Matrix4f matrix = new Matrix4f(matrices.get(cuboid.boneName()))
                    .mul(delta(BoneTransform.identity(),
                            cuboid.origin().subtract(bone.origin()), cuboid.rotation()));
            Vec3 min = cuboid.from().subtract(cuboid.origin());
            Vec3 max = cuboid.to().subtract(cuboid.origin());
            if (!sections.isEmpty()) {
                Section previous = sections.getLast();
                double[] joint = TentacleRigTransformPolicy.jointOffset(previous.transform().get(new float[16]),
                        previous.min().coordinates(), previous.max().coordinates(),
                        matrix.get(new float[16]), min.coordinates(), max.coordinates());
                matrix.m30(matrix.m30() + (float) joint[0]);
                matrix.m31(matrix.m31() + (float) joint[1]);
                matrix.m32(matrix.m32() + (float) joint[2]);
            }
            BoundingBox broad = worldAlignedBounds(root, matrix, min, max).expand(PICK_MARGIN);
            sections.add(new Section(GROUPS.indexOf(bone.name()), root.toVector(), matrix, min, max, broad));
        }
        return List.copyOf(sections);
    }

    private static Matrix4f delta(BoneTransform pose, Vec3 origin, Vec3 rest) {
        // The policy returns a column-major 4x4 array; JOML's 16-float constructor
        // takes the same column-major order. The array constructor is missing in
        // the JOML build CI compiles against, so pass the components explicitly.
        float[] local = TentacleRigTransformPolicy.local(
                origin.x() + pose.translationX(), origin.y() + pose.translationY(),
                origin.z() + pose.translationZ(), Math.toRadians(rest.x()) + pose.pitch(),
                Math.toRadians(rest.y()) + pose.yaw(), Math.toRadians(rest.z()) + pose.roll(), 1.0D);
        return new Matrix4f(
                local[0], local[1], local[2], local[3],
                local[4], local[5], local[6], local[7],
                local[8], local[9], local[10], local[11],
                local[12], local[13], local[14], local[15])
                .scale(pose.scaleX(), pose.scaleY(), pose.scaleZ());
    }

    private static BoundingBox worldAlignedBounds(Location root, Matrix4f matrix, Vec3 min, Vec3 max) {
        BoundingBox bounds = null;
        for (float x : new float[]{min.x(), max.x()}) {
            for (float y : new float[]{min.y(), max.y()}) {
                for (float z : new float[]{min.z(), max.z()}) {
                    Vector3f corner = matrix.transformPosition(x, y, z, new Vector3f());
                    Vector point = root.toVector().add(new Vector(corner.x, corner.y, corner.z));
                    bounds = bounds == null ? BoundingBox.of(point, point) : bounds.union(point);
                }
            }
        }
        return bounds;
    }

    public record Section(int index, Vector root, Matrix4f transform, Vec3 min, Vec3 max,
                          BoundingBox bounds) {
        /** Native entities use a feet anchor and one scale for their cubic dimensions. */
        public double carrierScale() {
            return Math.max(bounds.getHeight(), Math.max(bounds.getWidthX(), bounds.getWidthZ()))
                    / SLIME_SIZE_ONE_WIDTH;
        }

        public Location carrierFeet(Location base) {
            double halfHeight = SLIME_SIZE_ONE_WIDTH * carrierScale() / 2.0D;
            Vector center = bounds.getCenter();
            return new Location(base.getWorld(), center.getX(),
                    center.getY() - halfHeight, center.getZ());
        }

        public Vector sectionCenter() {
            return bounds.getCenter();
        }

        /** Exact cuboid/AABB overlap. The three transformed edges can be skewed by the rig's nonuniform scale. */
        public boolean overlaps(BoundingBox body) {
            if (!bounds.overlaps(body)) return false;
            Vector3f center = transform.transformPosition((min.x() + max.x()) / 2F,
                    (min.y() + max.y()) / 2F, (min.z() + max.z()) / 2F, new Vector3f());
            Vector[] edges = {
                    new Vector(transform.m00(), transform.m01(), transform.m02()).multiply((max.x() - min.x()) / 2D),
                    new Vector(transform.m10(), transform.m11(), transform.m12()).multiply((max.y() - min.y()) / 2D),
                    new Vector(transform.m20(), transform.m21(), transform.m22()).multiply((max.z() - min.z()) / 2D)
            };
            Vector offset = body.getCenter().subtract(root).subtract(new Vector(center.x, center.y, center.z));
            Vector half = new Vector(body.getWidthX() / 2D, body.getHeight() / 2D, body.getWidthZ() / 2D);
            Vector[] axes = {new Vector(1, 0, 0), new Vector(0, 1, 0), new Vector(0, 0, 1)};
            for (int i = 0; i < 3; i++) {
                if (separated(axes[i], offset, half, edges)
                        || separated(edges[i].getCrossProduct(edges[(i + 1) % 3]), offset, half, edges)) return false;
                for (Vector edge : edges) {
                    if (separated(axes[i].getCrossProduct(edge), offset, half, edges)) return false;
                }
            }
            return true;
        }

        private static boolean separated(Vector axis, Vector offset, Vector half, Vector[] edges) {
            double radius = half.getX() * Math.abs(axis.getX()) + half.getY() * Math.abs(axis.getY())
                    + half.getZ() * Math.abs(axis.getZ());
            for (Vector edge : edges) radius += Math.abs(edge.dot(axis));
            return Math.abs(offset.dot(axis)) > radius + 1.0E-8D;
        }

        /** Transform the world segment into the visible cuboid's own coordinate system. */
        public boolean intersects(Vector from, Vector to) {
            Matrix4f inverse = new Matrix4f(transform).invert();
            Vector start = local(inverse, from);
            Vector finish = local(inverse, to);
            double tolerance = PICK_MARGIN / EndRiftTentacleWorldScalePolicy.BASE_RENDER_SCALE
                    / EndRiftTentacleWorldScalePolicy.PERMANENT_MODEL_MULTIPLIER;
            BoundingBox local = new BoundingBox(min.x(), min.y(), min.z(), max.x(), max.y(), max.z())
                    .expand(tolerance);
            Vector ray = finish.subtract(start);
            return local.contains(start) || ray.lengthSquared() > 0.0D
                    && local.rayTrace(start, ray, ray.length()) != null;
        }

        private Vector local(Matrix4f inverse, Vector world) {
            Vector point = world.clone().subtract(root);
            Vector3f local = inverse.transformPosition(
                    (float) point.getX(), (float) point.getY(), (float) point.getZ(), new Vector3f());
            return new Vector(local.x, local.y, local.z);
        }
    }
}
