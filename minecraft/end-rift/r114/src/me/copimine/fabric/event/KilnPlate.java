package me.copimine.fabric.event;

import java.util.*;
import me.copimine.fabric.KilnMotion;
import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static me.copimine.fabric.event.CalderaDuel.fx;
import static me.copimine.fabric.event.CalderaDuel.sound;
import static me.copimine.fabric.event.ForgeChains.*;

/** A single heated plate. The vein, grapple point, moving fragments, landing warning ring and hit volume share one center. */
final class KilnPlate {
    record Chip(Display.ItemDisplay display, Vec3 offset, float scale, double seed) {}

    final ArrayList<Chip> chips = new ArrayList<>();
    final ArrayList<Vec3> chipPos = new ArrayList<>();
    final ArrayList<Vec3> chipVel = new ArrayList<>();
    final ArrayList<Quaternionf> chipRot = new ArrayList<>();
    final ArrayList<Vector3f> chipSpin = new ArrayList<>();

    final int index;
    final Vec3 n, side, up, root;
    final int sign;
    Vec3 center, finish, release;
    Display.ItemDisplay targetRing, shockRing;
    int impact = -1;
    boolean torn, aborted;

    KilnPlate(int i, BlockPos pos, Vec3 normal) {
        index = i;
        n = normal;
        side = new Vec3(-n.z, 0, n.x).normalize();
        up = side.cross(n).normalize(); // True right-handed frame (side, up, n) with up = (0, 1, 0).
        sign = i == 0 ? -1 : 1;
        root = Vec3.atCenterOf(pos).add(n.scale(0.53));
        center = root;
    }

    void clear() {
        for (var c : chips) ForgeMesh.remove(c.display());
        chips.clear();
        chipPos.clear();
        chipVel.clear();
        chipRot.clear();
        chipSpin.clear();
        ForgeMesh.remove(targetRing);
        targetRing = null;
        ForgeMesh.remove(shockRing);
        shockRing = null;
        torn = false;
        aborted = false;
        impact = -1;
        center = root;
        finish = null;
        release = null;
    }

    void add(ItemStack stack, Vec3 off, float size, boolean bright) {
        var e = ForgeMesh.item(world, root.add(off), null, stack, bright);
        chips.add(new Chip(e, off, size, 0.74 + chips.size() * 2.4));
    }

    void vein() {
        // 1 + 8 glowing cluster so chips.size() >= 9 even before wall debris joins on tear.
        add(new ItemStack(Items.MAGMA_BLOCK), n.scale(0.30), 1.24f, true);
        for (int j = 0; j < 8; j++) {
            double a = (Math.PI * 2.0 / 8.0) * j;
            add(
                new ItemStack((j & 1) == 0 ? Items.MAGMA_BLOCK : Items.BLACKSTONE),
                side.scale(0.84 * Math.cos(a)).add(up.scale(0.86 * Math.sin(a))).add(n.scale(0.24 + 0.12 * (j % 3))),
                (float) (0.58 + 0.14 * (j % 3)),
                (j & 1) == 0
            );
        }
    }

    /** Strictly clamp candidate landing seat inside plan.legal() when available. */
    private Vec3 legalSeat(double x, double z, double wantedY) {
        var plan = CalderaDuel.plan;
        if (plan != null) {
            var g = plan.grid();
            int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
            for (int e = 0; e <= 6; e++) {
                for (int dz = -e; dz <= e; dz++) {
                    for (int dx = -e; dx <= e; dx++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != e) continue;
                        int idx = g.at(cx + dx, cz + dz);
                        if (idx < 0 || !plan.legal().get(idx)) continue;
                        double fy = g.floor()[idx] / 16.0;
                        if (Math.abs(fy - wantedY) > 3.5) continue;
                        return new Vec3(g.cx(idx), fy + 0.06, g.cz(idx));
                    }
                }
            }
        }
        return CalderaDuel.seat(x, z, wantedY, false);
    }

    /** Lock landing target & release point at latch time (age == 24..33), NOT at tear time (age == 58). */
    void lockLanding(Guardian g) {
        if (finish != null && release != null) return;
        double y = g.getY();
        var aim = root.add(n.scale(reach(index) + 3.6)).add(side.scale(sign * 3.35));
        finish = legalSeat(aim.x, aim.z, y);
        if (finish == null) finish = legalSeat(root.x + n.x * reach(index), root.z + n.z * reach(index), y);
        if (finish == null) finish = legalSeat(root.x + n.x * 4.5, root.z + n.z * 4.5, y);
        if (finish == null) {
            finish = new Vec3(
                root.x + n.x * Math.max(4.5, reach(index) * 0.6),
                y + 0.06,
                root.z + n.z * Math.max(4.5, reach(index) * 0.6)
            );
        }
        release = chooseRelease(g, finish);
    }

    private boolean legClear(Guardian g, Vec3 from, Vec3 to, Vec3[] offsets) {
        for (Vec3 off : offsets) {
            if (world.clip(new ClipContext(from.add(off), to.add(off), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g)).getType() != HitResult.Type.MISS) {
                return false;
            }
        }
        return true;
    }

    private double legClearDist(Guardian g, Vec3 from, Vec3 to, Vec3[] offsets) {
        double worst = from.distanceTo(to);
        for (Vec3 off : offsets) {
            var hit = world.clip(new ClipContext(from.add(off), to.add(off), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
            if (hit.getType() != HitResult.Type.MISS) {
                worst = Math.min(worst, hit.getLocation().subtract(off).distanceTo(from));
            }
        }
        return worst;
    }

    private Vec3 chooseRelease(Guardian g, Vec3 landing) {
        Vec3 bestRelease = null;
        double bestClear = -1;
        var origin = root.add(n.scale(0.35));
        var landClear = landing.add(0, 0.45, 0);
        Vec3[] legOffsets = {Vec3.ZERO, side.scale(0.55), side.scale(-0.55), up.scale(0.45)};
        var candidates = new Vec3[]{
            root.add(n.scale(4.5)).add(side.scale(sign * 1.1)).add(0, 0.35, 0),
            root.add(n.scale(4.8)).add(0, -0.35, 0),
            root.add(n.scale(4.2)).add(0, 0.15, 0),
            root.add(n.scale(4.5)).add(side.scale(-sign * 1.1)).add(0, -0.2, 0),
            root.add(n.scale(3.6)).add(0, -1.0, 0),
            root.add(n.scale(5.2)).add(side.scale(sign * 1.6)).add(0, 0.85, 0)
        };
        for (var cand : candidates) {
            // Match flight() parabola midpoint: 3.2 * 0.5 * 0.5 = 0.8 above midpoint.
            var apex = cand.lerp(landClear, 0.5).add(0, 0.8, 0);
            if (legClear(g, origin, cand, legOffsets)
                && legClear(g, cand, apex, legOffsets)
                && legClear(g, apex, landClear, legOffsets)) {
                return cand;
            }
            double d1 = legClearDist(g, origin, cand, legOffsets);
            double d2 = d1 >= origin.distanceTo(cand) - 0.05 ? legClearDist(g, cand, apex, legOffsets) : 0.0;
            double d3 = (d2 >= cand.distanceTo(apex) - 0.05 && d2 > 0.0) ? legClearDist(g, apex, landClear, legOffsets) : 0.0;
            double score = d1 + d2 + d3;
            if (score > bestClear) {
                bestClear = score;
                bestRelease = cand;
            }
        }
        return bestRelease != null ? bestRelease : root.add(n.scale(4.2));
    }

    private Quaternionf wallBasis() {
        // Columns: X = side, Y = up, Z = n.
        org.joml.Matrix3f mat = new org.joml.Matrix3f(
            (float) side.x, (float) side.y, (float) side.z,
            (float) up.x, (float) up.y, (float) up.z,
            (float) n.x, (float) n.y, (float) n.z
        );
        return new Quaternionf().setFromNormalized(mat).normalize();
    }

    private void drawLandingWarning(int age) {
        if (finish == null || aborted || impact >= 0 || age < 24) {
            ForgeMesh.remove(targetRing);
            targetRing = null;
            return;
        }
        double progress = Math.clamp((age - 24) / 62.0, 0.0, 1.0);
        if (targetRing == null || !targetRing.isAlive()) {
            targetRing = ForgeMesh.item(world, finish.add(0, 0.05, 0), "kiln_target_ring", null, true);
        }
        if (targetRing != null) {
            float ringSize = (float) (5.4 * (1.0 - 0.52 * progress) + 0.25 * Math.sin(age * 0.45));
            ForgeMesh.pose(targetRing, finish.add(0, 0.05, 0), new Quaternionf().rotateY((float) (age * 0.09 * sign)), ringSize, 1.0f, ringSize);
        }
        int stride = age >= 58 ? 1 : 2;
        if (age % stride != 0) return;
        int count = age >= 58 ? 16 : 12;
        double outer = 2.65; // Matches strike() damage radius.
        double inner = outer * (1.0 - 0.72 * progress);
        double spin = age * 0.08 * sign;
        for (int j = 0; j < count; j++) {
            double a = spin + j * (Math.PI * 2.0 / count);
            Vec3 pOut = finish.add(Math.cos(a) * outer, 0.12, Math.sin(a) * outer);
            fx(j % 4 == 0 && progress > 0.5 ? ParticleTypes.LAVA : ParticleTypes.FLAME, pOut, 1, 0.03, 0.04, 0.03, 0.004);
            if (j % 2 == 0) {
                Vec3 pIn = finish.add(Math.cos(a) * inner, 0.14, Math.sin(a) * inner);
                fx(progress > 0.70 ? ParticleTypes.LAVA : ParticleTypes.FLAME, pIn, 1, 0.03, 0.04, 0.03, 0.008);
            }
        }
        if (age >= 58 && torn && age % 2 == 0) {
            double dropY = 3.8 * (1.0 - Math.clamp((age - 58) / 28.0, 0.0, 1.0));
            fx(ParticleTypes.FALLING_LAVA, finish.add(0, dropY + 0.35, 0), 2, 0.25, 0.15, 0.25, 0.01);
            fx(ParticleTypes.SMALL_FLAME, finish.add(0, dropY + 0.2, 0), 2, 0.32, 0.12, 0.32, 0.015);
        }
        if (age == 28 || age == 48) {
            sound(finish, ForgeChains.sound("block.lava.pop"), 0.85f, age == 28 ? 0.62f : 0.78f);
        }
    }

    void breakFree(Map<BlockPos, BlockState> pieces, Guardian g) {
        if (!ventOpen(index) || pieces == null || pieces.isEmpty()) {
            // Abort the rip beat cleanly with wall-spark rebound — never pull thin air.
            aborted = true;
            torn = false;
            Vec3 sparkAt = root.add(n.scale(0.32));
            sound(sparkAt, ForgeChains.sound("block.chain.break"), 1.15f, 1.28f);
            sound(sparkAt, ForgeChains.sound("block.anvil.hit"), 0.9f, 1.42f);
            fx(ParticleTypes.CRIT, sparkAt, 16, 0.45, 0.45, 0.45, 0.12);
            fx(ParticleTypes.LAVA, sparkAt, 8, 0.35, 0.35, 0.35, 0.05);
            fx(ParticleTypes.LARGE_SMOKE, sparkAt, 10, 0.4, 0.4, 0.4, 0.04);
            for (var c : chips) ForgeMesh.remove(c.display());
            chips.clear();
            return;
        }
        if (chips.isEmpty()) vein();
        if (finish == null || release == null) lockLanding(g);
        torn = true;
        for (var part : pieces.entrySet()) {
            var offset = Vec3.atCenterOf(part.getKey()).subtract(root);
            add(new ItemStack(part.getValue().getBlock().asItem()), offset, 0.98f, false);
        }
    }

    Vec3 flight(int tick) {
        Vec3 r = release != null ? release : root.add(n.scale(4.2));
        Vec3 f = finish != null ? finish : root.add(n.scale(Math.max(4.5, reach(index) * 0.6)));
        if (tick <= 11) {
            double t = Math.clamp(tick / 11.0, 0.0, 1.0);
            Vec3 start = root.add(n.scale(0.52));
            return start.lerp(r, 0.36 * t + 0.64 * t * t).add(0, 0.18 * Math.sin(Math.PI * t), 0);
        }
        double t = Math.clamp((tick - 11) / 17.0, 0.0, 1.0);
        return r.lerp(f, t).add(0, 3.2 * t * (1.0 - t), 0);
    }

    /** Swept cluster collision (~1.1 block radius) checking center + perimeter rays so torn slab never clips into pillars/floor,
     *  using center-ray guidance while clearing its own jagged wall opening (flightTick < 11). */
    private Vec3 sweptClusterClip(Vec3 from, Vec3 to, Guardian g, int flightTick) {
        if (flightTick <= 5 || from.distanceToSqr(root) < 6.25) {
            return null;
        }
        // Only engage perimeter slab radius well clear of the wall opening so plates NEVER shatter at travel=1.91.
        double r = flightTick < 13 ? 0.0 : Math.min(0.85, 0.85 * ((flightTick - 12) / 5.0));
        Vec3 bestLoc = null;
        double bestDistSq = Double.MAX_VALUE;
        Vec3[] offsets = r <= 0.05
            ? new Vec3[]{Vec3.ZERO}
            : new Vec3[]{Vec3.ZERO, side.scale(r), side.scale(-r), up.scale(r), up.scale(-r)};
        for (Vec3 off : offsets) {
            var ray = world.clip(new ClipContext(from.add(off), to.add(off), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
            if (ray.getType() != HitResult.Type.MISS) {
                Vec3 centerAtHit = ray.getLocation().subtract(off);
                double dSq = from.distanceToSqr(centerAtHit);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    bestLoc = centerAtHit;
                }
            }
        }
        return bestLoc;
    }

    private double chipFloorY(Guardian g, Vec3 pos, double fallbackY) {
        var ray = world.clip(new ClipContext(
            new Vec3(pos.x, pos.y + 0.75, pos.z),
            new Vec3(pos.x, pos.y - 3.5, pos.z),
            ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE,
            g
        ));
        return ray.getType() != HitResult.Type.MISS ? ray.getLocation().y : fallbackY;
    }

    private void initShatter(Vec3 incomingVel) {
        chipPos.clear();
        chipVel.clear();
        chipRot.clear();
        chipSpin.clear();
        Quaternionf qBase = wallBasis();
        for (int i = 0; i < chips.size(); i++) {
            var c = chips.get(i);
            Vec3 at = c.display() != null && c.display().isAlive() ? c.display().position() : center.add(c.offset());
            double spread = 0.20 + 0.14 * Math.abs(Math.sin(c.seed()));
            double upBurst = 0.26 + 0.18 * Math.abs(Math.cos(c.seed() * 1.3));
            Vec3 v = new Vec3(
                Math.cos(c.seed()) * spread + incomingVel.x * 0.18,
                upBurst,
                Math.sin(c.seed()) * spread + incomingVel.z * 0.18
            );
            chipPos.add(at);
            chipVel.add(v);
            chipRot.add(new Quaternionf(qBase));
            chipSpin.add(new Vector3f(
                (float) (0.22 * Math.sin(c.seed() * 1.7)),
                (float) (0.19 * Math.cos(c.seed() * 1.1)),
                (float) (0.24 * Math.sin(c.seed() * 2.3))
            ));
        }
    }

    Vec3 step(RiftService r, Guardian g, int age) {
        if (aborted) return root.add(n.scale(0.15));
        if (chips.isEmpty() && age < 58) vein();
        if (age >= 24 && age <= 33 && finish == null) lockLanding(g);
        drawLandingWarning(age);

        double growth = KilnMotion.ease((age - 4) / 21.0);
        double pull = KilnMotion.ease((age - 33) / 24.0);
        Vec3 prevCenter = center;

        if (!torn) {
            if (age >= 58) {
                clear();
                return root;
            }
            // Progressive outward shear + tense vibration before tearing free.
            double recoil = Math.sin(Math.PI * pull);
            double shear = .52 * pull + .09 * recoil * Math.sin(age * 1.36);
            if(age>=33 && age<57){
                // Paired fault fronts descend along the sill and meet at the final wrench.
                for(int sign:new int[]{-1,1}){
                    double angle = sign * Math.PI * pull;
                    Vec3 edge=root.add(up.scale(1.48*Math.cos(angle))).add(side.scale(1.30*Math.sin(angle)));
                    fx(ParticleTypes.CRIT,edge.add(n.scale(shear)),2,.045,.045,.045,.025);
                    if(age%4==0)fx(ParticleTypes.FALLING_LAVA,edge,2,.07,.07,.07,.012);
                }
            }
            center = root.add(n.scale(shear));
            if (age == 23 || age == 38 || age == 46 || age == 52 || age == 56) {
                sound(center, ForgeChains.sound("block.deepslate.break"), 1.1f, 1.34f - (float) pull * 0.68f);
            }
            if (age >= 33) {
                // Progressive crack fissures & glowing magma sparks around the prying edge.
                double a = (age - 33) * 0.57;
                double rad = 0.65 + 0.45 * pull;
                Vec3 seam = root.add(n.scale(0.08 + 0.14 * pull));
                if (age % 2 == 0) {
                    for (int k = 0; k < 2; k++) {
                        double ang = a + k * Math.PI;
                        Vec3 fissurePt = seam.add(side.scale(Math.cos(ang) * rad)).add(up.scale(Math.sin(ang) * rad));
                        fx(k == 0 ? ParticleTypes.LAVA : ParticleTypes.CRIT, fissurePt, 1 + (int) (pull * 2), 0.08, 0.08, 0.08, 0.03);
                    }
                    fx(ParticleTypes.FALLING_LAVA, center.add(side.scale(Math.cos(a))).add(up.scale(Math.sin(a))), 2, 0.12, 0.10, 0.12, 0.015);
                }
                if (age % 3 == 0) {
                    fx(ParticleTypes.SMALL_FLAME, seam, 2 + (int) (pull * 3), 0.45 * rad, 0.45 * rad, 0.12, 0.02);
                }
            }
        } else if (impact < 0) {
            int flightTick = age - 58;
            Vec3 next = flight(flightTick);
            Vec3 hitCenter = sweptClusterClip(center, next, g, flightTick);
            boolean contact = hitCenter != null;
            if (contact) {
                Vec3 dir = next.subtract(center);
                double len = dir.length();
                center = len > 1e-4 ? hitCenter.subtract(dir.scale(0.18 / len)) : hitCenter;
                impact = age;
                initShatter(next.subtract(prevCenter));
                strike(r, g, age);
            } else {
                center = next;
                if (age == 60 || age == 72) {
                    sound(center, net.minecraft.sounds.SoundEvents.BLAZE_SHOOT.value(), 1.05f, age == 60 ? 0.58f : 0.46f);
                }
                if (age >= 86) {
                    impact = age;
                    initShatter(next.subtract(prevCenter));
                    strike(r, g, age);
                } else {
                    for(int j=0;j<4;j++){
                        double u=j*.25, a=(flightTick-1+u)*.38;
                        Vec3 rim=prevCenter.lerp(center,u).add(side.scale(1.2*Math.cos(a))).add(up.scale(1.2*Math.sin(a)));
                        fx(ParticleTypes.SMALL_FLAME,rim,1,.04,.04,.04,.012);
                    }
                    fx(ParticleTypes.FLAME, center, 4, 0.36, 0.32, 0.36, 0.04);
                    fx(ParticleTypes.FALLING_LAVA, center, 4, 0.32, 0.25, 0.32, 0.015);
                    if (age % 2 == 0) fx(ParticleTypes.LAVA, center, 3, 0.28, 0.24, 0.28, 0.025);
                    fx(ParticleTypes.LARGE_SMOKE, center, 3, 0.40, 0.34, 0.40, 0.022);
                }
            }
        }

        double t = impact < 0 ? 0 : age - impact;
        if (t >= 18) {
            clear();
            return center;
        }
        if (impact >= 0 && shockRing != null && shockRing.isAlive()) {
            float prog = (float) Math.clamp(t / 16.0, 0.0, 1.0);
            float sr = 1.4f + 5.6f * (float) KilnMotion.ease(prog);
            float sy = Math.max(0.05f, 1.0f - prog * 0.85f);
            if(t<=10&&((int)t&1)==0){
                for(int k=0;k<8;k++){
                    double a=k*Math.PI*.25+sign*.17;
                    double d=.35+2.9*(1-Math.pow(1-t/11.,2));
                    var at=center.add(d*Math.cos(a),.12+.82*Math.sin(Math.PI*t/11),d*Math.sin(a));
                    fx(k%2==0?ParticleTypes.FALLING_LAVA:ParticleTypes.SMOKE,at,1,.05,.06,.05,.014);
                }
            }
            ForgeMesh.pose(shockRing, center.add(0, 0.08, 0), new Quaternionf().rotateY((float) (t * 0.14 * sign)), sr, sy, sr);
        }

        Quaternionf qWall = wallBasis();
        Vector3f sideAxis = new Vector3f((float) side.x, (float) side.y, (float) side.z);
        Vector3f upAxis = new Vector3f((float) up.x, (float) up.y, (float) up.z);

        if (impact < 0) {
            // Rotate cluster strictly around the plate's wall tangent (side, up) using quaternion composition.
            // Before tear (age < 58), compute minimum outward clearance so ZERO chip ever clips behind the wall.
            float tiltAngle = torn ? (float) (Math.max(0, age - 58) * 0.11 * sign) : (float) (pull * 0.26);
            float yawAngle = torn ? (float) (Math.max(0, age - 58) * 0.065 * sign) : 0f;
            Quaternionf qCluster = new Quaternionf().rotationAxis(tiltAngle, sideAxis);
            if (yawAngle != 0f) qCluster.premul(new Quaternionf().rotationAxis(yawAngle, upAxis));
            Quaternionf qFinal = new Quaternionf(qCluster).mul(qWall).normalize();

            double wallPush = 0.0;
            Vec3[] positions = new Vec3[chips.size()];
            Vector3f tmp = new Vector3f();
            for (int i = 0; i < chips.size(); i++) {
                var c = chips.get(i);
                double os = c.offset.dot(side) * growth;
                double ou = c.offset.dot(up) * growth;
                double on = c.offset.dot(n) * growth;
                // Unzip the edges before the central slab, then let its weight catch up.
                if(!torn){
                    double travel=Math.clamp((pull-.18*(1+ou))/ .57,0,1);
                    double seam=Math.sin(Math.PI*travel)*Math.sin(Math.PI*pull);
                    on+=seam*(.12+.18*Math.abs(os));
                    os*=1+.105*seam;
                    ou+=.085*seam*Math.sin(age*.62+c.seed);
                }
                Vec3 local = side.scale(os).add(up.scale(ou)).add(n.scale(on));
                tmp.set((float) local.x, (float) local.y, (float) local.z);
                qCluster.transform(tmp);
                Vec3 at = center.add(tmp.x, tmp.y, tmp.z);
                positions[i] = at;
                if (!torn) {
                    double minOut = Math.max(0.08, c.scale * growth * 0.25);
                    double depth = at.subtract(root).dot(n);
                    if (depth < minOut) wallPush = Math.max(wallPush, minOut - depth);
                }
            }
            Vec3 pushVec = n.scale(wallPush);
            for (int i = 0; i < chips.size(); i++) {
                var c = chips.get(i);
                float size = (float) (c.scale * growth);
                Quaternionf chipQ = new Quaternionf(qFinal).rotateZ((float) (c.seed * 0.12));
                ForgeMesh.pose(c.display, positions[i].add(pushVec), chipQ, size, size, size);
            }
            return center.add(pushVec).add(n.scale(0.74 * growth));
        }

        // Post-impact ballistic scatter with real gravity & per-chip floor height bounce.
        if (chipPos.size() != chips.size()) initShatter(Vec3.ZERO);
        float fade = (float) (1.0 - KilnMotion.ease((t - 8.0) / 10.0));
        for (int i = 0; i < chips.size(); i++) {
            var c = chips.get(i);
            float size = (float) (c.scale * growth * fade);
            double half = Math.max(0.06, size * 0.35);
            Vec3 pos = chipPos.get(i);
            Vec3 vel = chipVel.get(i).multiply(0.97, 0.98, 0.97).add(0, -0.055, 0);
            Vec3 next = pos.add(vel);
            double floorY = chipFloorY(g, next, center.y);
            if (next.y - half < floorY) {
                next = new Vec3(next.x, floorY + half, next.z);
                double vy = Math.abs(vel.y);
                if (vy > 0.09) fx(ParticleTypes.SMALL_FLAME, next, 1, 0.05, 0.04, 0.05, 0.02);
                vel = new Vec3(vel.x * 0.64, vy * 0.36, vel.z * 0.64);
                chipSpin.get(i).mul(0.72f);
            }
            chipPos.set(i, next);
            chipVel.set(i, vel);
            Vector3f sp = chipSpin.get(i);
            Quaternionf q = chipRot.get(i);
            q.rotateXYZ(sp.x, sp.y, sp.z).normalize();
            ForgeMesh.pose(c.display, next, q, size, size, size);
        }

        if (t < 9) {
            for (int j = 0; j < 12; j++) {
                double a = j * Math.PI / 6.0, rad = 0.45 + 0.29 * t;
                fx(
                    j % 3 == 0 ? ParticleTypes.LAVA : ParticleTypes.SMALL_FLAME,
                    center.add(Math.cos(a) * rad, 0.12 + 0.24 * Math.sin(t * 0.4), Math.sin(a) * rad),
                    1, 0.03, 0.05, 0.03, 0.008
                );
            }
        }
        return center.add(n.scale(0.74 * growth));
    }

    void strike(RiftService r, Guardian g, int age) {
        ForgeMesh.remove(targetRing);
        targetRing = null;
        ForgeMesh.remove(shockRing);
        shockRing = ForgeMesh.item(world, center.add(0, 0.08, 0), "kiln_shock_ring", null, true);
        if (shockRing != null) ForgeMesh.pose(shockRing, center.add(0, 0.08, 0), new Quaternionf(), 1.4f, 1.0f, 1.4f);
        sound(center, ForgeChains.sound("block.anvil.land"), 1.45f, 0.50f);
        sound(center, ForgeChains.sound("entity.generic.explode"), 1.25f, 0.64f);
        sound(center, ForgeChains.sound("block.fire.extinguish"), 1.1f, 0.77f);
        fx(ParticleTypes.EXPLOSION_EMITTER, center.add(0, 0.55, 0), 1, 0, 0, 0, 0);
        fx(ParticleTypes.LARGE_SMOKE, center, 18, 0.80, 0.32, 0.80, 0.072);
        fx(ParticleTypes.LAVA, center, 22, 0.85, 0.28, 0.85, 0.088);
        fx(ParticleTypes.FLAME, center, 16, 0.90, 0.22, 0.90, 0.065);
        long now = world.getGameTime();
        if (CalderaDuel.plan != null) {
            CalderaLakes.add(world, CalderaDuel.plan, center, serial * 313L + index * 97L, now + 100);
        }
        int damaged = 0;
        for (var p : r.bossPlayers()) {
            if (!CalderaDuel.validVictim(p)
                || center.distanceToSqr(p.position()) > 2.65 * 2.65
                || now - plateHit.getOrDefault(p.getUUID(), -1000L) < 18
                || now - lastHazardHit.getOrDefault(p.getUUID(), -1000L) < 6) {
                continue;
            }
            var los = world.clip(new ClipContext(center.add(0, 0.28, 0), p.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
            if (los.getType() != HitResult.Type.MISS) continue;
            if (r.bossDamage(p, g, 8.0)) {
                p.igniteForTicks(30);
                plateHit.put(p.getUUID(), now);
                lastHazardHit.put(p.getUUID(), now);
                waveHit.put(p.getUUID(), now);
                var raw = p.position().subtract(center).multiply(1, 0, 1);
                var v = raw.lengthSqr() > 1e-6 ? raw.normalize() : n;
                p.push(0.36 * v.x, 0.22, 0.36 * v.z);
                p.syncVelocity = true;
                damaged++;
            }
        }
        CalderaDuel.LOG.info("KILN_PLATE_IMPACT side={} age={} pieces={} travel={} hit={}", index, age, chips.size(), root.distanceTo(center), damaged);
    }
}
