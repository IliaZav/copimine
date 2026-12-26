package me.copimine.fabric.event;

import com.mojang.math.Transformation;
import java.util.*;
import me.copimine.fabric.caldera.mixin.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Native displays: used only to present precomputed authoritative geometry. Actual World/PvP never trusts an entity display. */
final class ForgeMesh {
    static final String TAG = "copimine_kiln_link";
    static boolean spawning;
    static final Set<UUID> live = new HashSet<>();

    static Display.ItemDisplay item(ServerLevel w, Vec3 v, String model, ItemStack own, boolean lit) {
        var e = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, w);
        e.setPos(v);
        e.addTag(TAG);
        e.setNoGravity(true);
        var s = own != null ? own : new ItemStack(Items.IRON_NUGGET);
        if (model != null) s.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("copimine", model));
        ((ItemRig) e).cm$model(s);
        var m = (DisplayRig) e;
        m.cm$range(2.4f);
        if (lit) m.cm$light(new Brightness(15, 15));
        m.cm$travel(1);
        m.cm$duration(1);
        spawning = true;
        try {
            if (!w.addFreshEntity(e)) return null;
            live.add(e.getUUID());
            return e;
        } finally {
            spawning = false;
        }
    }

    static void remove(Display.ItemDisplay e) {
        if (e != null) {
            live.remove(e.getUUID());
            if (e.isAlive()) e.discard();
        }
    }

    static void pruneLive(ServerLevel w) {
        if (w == null || live.isEmpty()) return;
        live.removeIf(id -> {
            Entity e = w.getEntity(id);
            return e == null || !e.isAlive();
        });
    }

    /** Minimal-angle rotation from unit vector 'from' to unit vector 'to', with deterministic antiparallel fallback. */
    static Quaternionf alignFromTo(Vector3f from, Vector3f to, Vector3f fallbackOrtho) {
        float dot = Math.clamp(from.dot(to), -1f, 1f);
        if (dot > 0.99999f) return new Quaternionf();
        if (dot < -0.99999f) {
            Vector3f ax = new Vector3f(fallbackOrtho);
            if (ax.lengthSquared() < 1e-6f) ax.set(1, 0, 0);
            ax.normalize();
            return new Quaternionf().rotationAxis((float) Math.PI, ax);
        }
        return new Quaternionf().rotationTo(from, to).normalize();
    }

    static void pose(Display.ItemDisplay e, Vec3 v, Vec3 axis, float scaleX, float len, float scaleZ, float twist) {
        if (e == null || !e.isAlive() || !ChainDynamics.finite(v)) return;
        double n = ChainDynamics.finite(axis) ? axis.length() : 0.0;
        Quaternionf q;
        if (n < 1e-4 || !Double.isFinite(n)) {
            q = new Quaternionf();
        } else {
            Vector3f dir = new Vector3f((float) (axis.x / n), (float) (axis.y / n), (float) (axis.z / n));
            q = alignFromTo(new Vector3f(0, 1, 0), dir, new Vector3f(1, 0, 0));
        }
        if (Float.isFinite(twist)) q.rotateY(twist);
        pose(e, v, q, scaleX, len, scaleZ);
    }

    static void pose(Display.ItemDisplay e, Vec3 v, Quaternionf rot, float scaleX, float len, float scaleZ) {
        if (e == null || !e.isAlive() || !ChainDynamics.finite(v)) return;
        double dSq = v.distanceToSqr(e.position());
        boolean snap = !Double.isFinite(e.getX() + e.getY() + e.getZ()) || dSq > 9.0;
        if (dSq > 0.00012) e.setPos(v);
        Quaternionf q = (rot != null && Float.isFinite(rot.x + rot.y + rot.z + rot.w)) ? new Quaternionf(rot).normalize() : new Quaternionf();
        float sx = Float.isFinite(scaleX) ? Math.max(0f, scaleX) : 0f;
        float sy = Float.isFinite(len) ? Math.max(0f, len) : 0f;
        float sz = Float.isFinite(scaleZ) ? Math.max(0f, scaleZ) : 0f;
        var m = (DisplayRig) e;
        m.cm$duration(snap ? 0 : 1);
        m.cm$travel(snap ? 0 : 1);
        m.cm$shape(new Transformation(new Vector3f(), q, new Vector3f(sx, sy, sz), new Quaternionf()));
        m.cm$delay(0);
    }

    static final class Rope {
        final List<Display.ItemDisplay> links = new ArrayList<>(ChainDynamics.N);
        Display.ItemDisplay tip;
        boolean armed;
        List<Vec3> nodes = List.of(), prior = List.of();
        final ChainDynamics dynamics = new ChainDynamics();
        private Quaternionf prevRootFrame = new Quaternionf();
        private boolean hasFrame;
        private boolean hidden;

        void clear() {
            dynamics.reset();
            for (var e : links) remove(e);
            links.clear();
            remove(tip);
            tip = null;
            nodes = prior = List.of();
            armed = false;
            hasFrame = false;
            hidden = false;
            prevRootFrame = new Quaternionf();
        }

        private void hidePool() {
            for (var e : links) {
                if (e != null && e.isAlive()) pose(e, e.position(), prevRootFrame, 0f, 0f, 0f);
            }
            if (tip != null && tip.isAlive()) pose(tip, tip.position(), prevRootFrame, 0f, 0f, 0f);
            hidden = true;
        }

        void whipImpulse(Vec3 dir, double strength) {
            dynamics.whipImpulse(dir, strength);
        }

        void recoilImpulse(Vec3 dir, double strength) {
            dynamics.recoilImpulse(dir, strength);
        }

        /** Radius-aware voxel-slab/AABB normal resolution. Returns adjusted position + outward normal. */
        ChainDynamics.Hit contactHit(ServerLevel w, Vec3 old, Vec3 v, double radius) {
            if (!ChainDynamics.finite(v)) return new ChainDynamics.Hit(old, new Vec3(0, 1, 0));
            double r = Math.clamp(radius, 0.05, 0.45);
            Vec3 cur = v;
            Vec3 outNormal = null;
            boolean hitAny = false;

            for (int iter = 0; iter < 2; iter++) {
                int minX = (int) Math.floor(cur.x - r);
                int maxX = (int) Math.floor(cur.x + r);
                int minY = (int) Math.floor(cur.y - r);
                int maxY = (int) Math.floor(cur.y + r);
                int minZ = (int) Math.floor(cur.z - r);
                int maxZ = (int) Math.floor(cur.z + r);

                double bestPen = Double.MAX_VALUE;
                Vec3 bestPos = null;
                Vec3 bestNorm = null;

                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            BlockPos cell = new BlockPos(x, y, z);
                            if (!w.hasChunkAt(cell)) {
                                return new ChainDynamics.Hit(old, ChainDynamics.safeNorm(old.subtract(cur), new Vec3(0, 1, 0)));
                            }
                            var state = w.getBlockState(cell);
                            if (state.isAir()) continue;
                            VoxelShape shape = state.getCollisionShape(w, cell);
                            if (shape.isEmpty()) continue;
                            for (AABB local : shape.toAabbs()) {
                                AABB box = local.move(x, y, z).inflate(r);
                                if (!box.contains(cur)) continue;
                                double dxMin = cur.x - box.minX;
                                double dxMax = box.maxX - cur.x;
                                double dyMin = cur.y - box.minY;
                                double dyMax = box.maxY - cur.y;
                                double dzMin = cur.z - box.minZ;
                                double dzMax = box.maxZ - cur.z;

                                // Pick minimum penetration face (biased slightly toward +Y on ties to stay atop floors).
                                double pen = dyMax;
                                Vec3 candidate = new Vec3(cur.x, box.maxY + 0.008, cur.z);
                                Vec3 norm = new Vec3(0, 1, 0);

                                if (dxMin < pen) { pen = dxMin; candidate = new Vec3(box.minX - 0.008, cur.y, cur.z); norm = new Vec3(-1, 0, 0); }
                                if (dxMax < pen) { pen = dxMax; candidate = new Vec3(box.maxX + 0.008, cur.y, cur.z); norm = new Vec3(1, 0, 0); }
                                if (dzMin < pen) { pen = dzMin; candidate = new Vec3(cur.x, cur.y, box.minZ - 0.008); norm = new Vec3(0, 0, -1); }
                                if (dzMax < pen) { pen = dzMax; candidate = new Vec3(cur.x, cur.y, box.maxZ + 0.008); norm = new Vec3(0, 0, 1); }
                                if (dyMin < pen) { pen = dyMin; candidate = new Vec3(cur.x, box.minY - 0.008, cur.z); norm = new Vec3(0, -1, 0); }

                                if (pen < bestPen) {
                                    bestPen = pen;
                                    bestPos = candidate;
                                    bestNorm = norm;
                                }
                            }
                        }
                    }
                }
                if (bestPos == null) break;
                cur = bestPos;
                outNormal = bestNorm;
                hitAny = true;
            }
            return hitAny ? new ChainDynamics.Hit(cur, outNormal) : new ChainDynamics.Hit(cur, null);
        }

        Vec3 contact(ServerLevel w, Vec3 old, Vec3 v) {
            return contactHit(w, old, v, 0.14).pos();
        }

        void place(ServerLevel w, Vec3 a, Vec3 b, double sag, double wave, double clock, double spacing, double thick, boolean hook) {
            if (!ChainDynamics.finite(a) || !ChainDynamics.finite(b) || a.distanceToSqr(b) < 0.0256) {
                if (!links.isEmpty() || tip != null) hidePool();
                nodes = prior = List.of();
                return;
            }
            double contactRadius = Math.clamp(thick * 0.45, 0.08, 0.36);
            dynamics.solveSurface(a, b, sag, wave, clock, (old, v) -> contactHit(w, old, v, contactRadius));
            var out = dynamics.fixedLinks();
            if (out.size() < ChainDynamics.N + 1) {
                hidePool();
                nodes = prior = List.of();
                return;
            }

            // Maintain fixed-size pool of N links (no dynamic spawn/despawn popping).
            int count = ChainDynamics.N;
            while (links.size() < count) {
                int j = links.size();
                links.add(item(w, out.get(j).lerp(out.get(j + 1), 0.5), "kiln_chain_link", null, false));
            }
            for (int i = 0; i < count; i++) {
                var e = links.get(i);
                if (e == null || !e.isAlive()) {
                    links.set(i, item(w, out.get(i).lerp(out.get(i + 1), 0.5), "kiln_chain_link", null, false));
                }
            }

            // Parallel-transport quaternion propagation across consecutive links (eliminates 180° flips).
            Quaternionf frame = hasFrame ? new Quaternionf(prevRootFrame) : new Quaternionf();
            Vector3f curUp = new Vector3f(0, 1, 0);
            Vector3f curOrtho = new Vector3f(1, 0, 0);
            Vector3f segDir = new Vector3f();
            Quaternionf lastFrame = frame;

            for (int i = 0; i < count; i++) {
                Vec3 x = out.get(i);
                Vec3 y = out.get(i + 1);
                Vec3 seg = y.subtract(x);
                double l = seg.length();
                if (l > 1e-4 && Double.isFinite(l)) {
                    segDir.set((float) (seg.x / l), (float) (seg.y / l), (float) (seg.z / l));
                    frame.transform(curUp.set(0, 1, 0));
                    frame.transform(curOrtho.set(1, 0, 0));
                    Quaternionf step = alignFromTo(curUp, segDir, curOrtho);
                    frame = step.mul(frame).normalize();
                    if (i == 0) {
                        prevRootFrame = new Quaternionf(frame);
                        hasFrame = true;
                    }
                    lastFrame = frame;
                    float twist = (float) ((i & 1) * Math.PI * 0.5 + 0.18 * Math.sin(clock * 0.38 + i * 0.36));
                    Quaternionf linkQ = new Quaternionf(frame).rotateY(twist);
                    float linkLen = (float) Math.max(l * 1.48, 0.08);
                    var ent = links.get(i);
                    if (hidden && ent != null && ent.isAlive()) ent.setPos(x.lerp(y, 0.5));
                    pose(ent, x.lerp(y, 0.5), linkQ, (float) thick, linkLen, (float) thick);
                } else {
                    pose(links.get(i), x, frame, 0f, 0f, 0f);
                }
            }

            if (hook) {
                if (tip == null || !tip.isAlive()) tip = item(w, b, "kiln_chain_hook", null, false);
                if (hidden && tip != null && tip.isAlive()) tip.setPos(b);
                pose(tip, b, lastFrame, (float) (thick * 1.42), (float) (spacing * 1.55), (float) (thick * 1.42));
            } else if (tip != null) {
                remove(tip);
                tip = null;
            }
            hidden = false;
            prior = nodes;
            nodes = out;
        }
    }
}
