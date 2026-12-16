package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import me.copimine.endevent.domain.SpellCastPacket;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Immutable CPU-baked rock, ruins and fault geometry shared by all signed scene instances. */
final class LastSealWorldMesh {
    private static final Identifier MATERIALS = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/world/last_seal_strata.png");
    private static final RenderType LAYER = RenderTypes.entityCutout(MATERIALS);
    private static final int FULL_BRIGHT = 0xf000f0;
    private static final int ROCK_LIGHT = 0xb00070;
    private static final int END_STONE = 0;
    private static final int BASALT = 1;
    private static final int OBSIDIAN = 2;
    private static final int CARVED = 3;
    private static final int CRYSTAL = 4;
    private static final int VEIN = 5;
    private static final int CAVITY = 6;
    private static final Face[][] ISLANDS = { island(31), island(19), island(53) };
    private static final Face[][] DEBRIS = { debris(11), debris(29), debris(61) };
    private static final Face[][] RIBS = { rib(0), rib(1), rib(2) };
    private static final Face[] DAIS = dais();
    private static final Face[] DIADEM = diadem();

    /** Broken double-sided enamel arcs around each keystone, baked once. */
    private static Face[] diadem() {
        var mesh = new ArrayList<Face>();
        for (int sector=0; sector<12; sector++) {
            double a=sector*Math.PI/6, b=a+.39;
            double outer=sector%3==0 ? .304 : .25;
            Vec3 l=new Vec3(.20*Math.cos(a),.20*Math.sin(a),0);
            Vec3 r=new Vec3(.20*Math.cos(b),.20*Math.sin(b),0);
            Vec3 u=new Vec3(outer*Math.cos(a),outer*Math.sin(a),0);
            Vec3 v=new Vec3(.25*Math.cos(b),.25*Math.sin(b),0);
            int material=sector%3==0 ? CRYSTAL : VEIN;
            face(mesh,material,l,u,v,r);
            face(mesh,material,r,v,u,l);
        }
        return mesh.toArray(Face[]::new);
    }
    private static final Face[] CAVITY_MESH = cavity();
    private static final Face[][] SHELL = { shell(6), shell(7), shell(8) };
    private static final Face[][] FRACTURES = { fracture(2), fracture(3), fracture(4) };

    private LastSealWorldMesh() {}

    static boolean recognizes(String token) {
        return switch (token) {
            case "seal_island", "seal_debris", "seal_rib", "seal_dais",
                 "seal_fracture_2", "seal_fracture_3", "seal_fracture_4",
                 "seal_fissure_cavity", "seal_cocoon", "seal_cocoon_break" -> true;
            default -> false;
        };
    }

    static boolean isEnvironment(String token) {
        return recognizes(token) && !isCocoon(token);
    }

    static boolean isCocoon(String token) {
        return token.equals("seal_cocoon") || token.equals("seal_cocoon_break");
    }

    static RenderType layer() { return LAYER; }

    static int draw(PoseStack matrices, VertexConsumer vertices, SpellCastPacket cast,
                    double seconds, Vec3 camera, Vec3 forward, int budget) {
        String token = cast.spellId();
        boolean fault = token.startsWith("seal_fracture_");
        boolean shard = token.equals("seal_debris");
        boolean cavity = token.equals("seal_fissure_cavity");
        boolean rib = token.equals("seal_rib");
        boolean dais = token.equals("seal_dais");
        boolean planar = fault || cavity || dais;
        boolean restoring = cast.stage() == 255;
        int groundCollapse = (cast.stage() & 64) != 0 ? 2 : (cast.stage() & 32) != 0 ? 1 : 0;
        boolean broken = (rib || dais) && (cast.stage() & 3) != 0 && !restoring;
        boolean entering = !restoring && !broken && (cast.stage() & 16) == 0;
        double intro = entering && !planar && !SpellVisualRenderer.reducedMotion()
                ? Math.clamp(seconds / 2.2, 0, 1) : 1;
        double rise = intro * intro * (3 - 2 * intro);
        boolean moving = !SpellVisualRenderer.reducedMotion();
        double retreat = restoring ? Math.clamp(seconds / 2.0, 0, 1) : 0;
        if (retreat >= 1) return 0;
        double breakAge = broken ? Math.clamp(seconds * .55, 0, 1) : 0;
        int drawn = 0;
        int laneIndex = 0;
        for (var lane : cast.lanes()) {
            int variant = Math.floorMod(cast.seed() + laneIndex, 3);
            // Use the immutable signed seed to select the same few falling
            // supports and plates for current players and clients joining late.
            int milestone = SpellCastPacket.lastSealCollapseMilestone(cast.seed(), laneIndex++);
            boolean falling = !restoring && !fault && !cavity && !shard
                    && groundCollapse >= milestone;
            double collapse = !falling ? 0D : !moving || groundCollapse > milestone
                    ? 1D : Math.clamp(seconds / 2.4D, 0D, 1D);
            double dx = lane.x() + lane.dx() * lane.length() / 2D - camera.x;
            double dy = lane.y() - camera.y;
            double dz = lane.z() + lane.dz() * lane.length() / 2D - camera.z;
            double extent = Math.max(lane.radius() * 1.2, lane.length() / 2D + 3);
            double range = shard ? 60 : 132;
            if (dx * dx + dy * dy + dz * dz > range * range
                    || dx * forward.x + dy * forward.y + dz * forward.z < -extent) continue;
            Face[] mesh = fault ? FRACTURES[token.charAt(token.length() - 1) - '2']
                    : rib ? RIBS[variant] : dais ? DAIS : cavity ? CAVITY_MESH : shard ? DEBRIS[variant] : ISLANDS[variant];
            int cost = 4 * mesh.length;
            if (drawn + cost > budget) break;
            // Each rib opens on its own beat. The offset is stable across viewers.
            double spread = entering && !planar && moving
                    ? Math.clamp((seconds - variant * .21D) / 1.68D, 0D, 1D) : 1D;
            double opened = spread * spread * (3D - 2D * spread);
            double release = moving && !planar ? Math.sin(Math.PI * collapse) : 0D;
            double drift = moving && !planar ? Math.sin(lane.x() * .61 + lane.z() * .21
                    + seconds * (shard ? .87 : .43)) * (shard ? .24D : .34D) : 0;
            // Floating islands and broken ribs hover on their own slow wave and
            // bank slightly; collapse turns that breathing into a visible heave.
            double bob = moving && !planar && !shard
                    ? Math.sin(lane.x() * .29 + lane.z() * .23 + seconds * .62D) * (.18D + .18D * collapse) : 0D;
            double bank = moving && !planar && !shard
                    ? Math.sin(lane.x() * .17 - lane.z() * .31 + seconds * .41D) * (.045D + .06D * collapse) : 0D;
            double separation = planar ? 0D : breakAge * breakAge * .85;
            double drop = planar ? 0D : collapse * collapse * lane.radius() * (rib ? .26D : .44D);
            matrices.pushPose();
            matrices.translate(lane.x(), lane.y() + drift + bob - drop
                    - (planar ? 0 : (retreat * .27 + (1 - rise) * .29) * lane.radius()), lane.z());
            matrices.rotate(Axis.YP, (float) (-Math.atan2(lane.dz(), lane.dx())
                    + (moving ? drift * .09 + Math.sin(seconds * .33D + lane.x() * .19D) * .035D : 0)
                    + separation * .36));
            if (bank != 0D) matrices.rotate(Axis.XP, (float) bank);
            // The central seal is assembled sector by sector as the square falls away.
            // Keep the walkable inlay in place, moving only its separated stone splinters.
            if (dais && entering && moving && seconds < 3.8) {
                double delay = Math.floorMod(cast.seed(),8)*.16 + variant*.09;
                double t = Math.clamp((seconds-delay)/2.25,0,1);
                int budgetLeft = budget-drawn-cost;
                if (t>0 && t<1) for (int splinter=0;splinter<3;splinter++) {
                    Face[] bits = DEBRIS[(variant+splinter)%3];
                    if (bits.length*4>budgetLeft) break;
                    double arc = Math.sin(t*Math.PI);
                    double sign = splinter==1 ? -1 : 1;
                    float size = (float)((.45+splinter*.16)*Math.sqrt(arc));
                    matrices.pushPose();
                    matrices.translate(lane.length()*(splinter+1)/4D,
                            .2+arc*(2.5+splinter*1.7),sign*arc*(.8+1.55*t));
                    matrices.rotate(Axis.ZP,(float)(sign*t*5.7));
                    matrices.rotate(Axis.YP,(float)(variant+sign*t*3.4));
                    matrices.scale(size,size,size);
                    for (Face bit: bits) emit(vertices,matrices.last(),bit,224,
                            bit.material()==CRYSTAL ? FULL_BRIGHT : ROCK_LIGHT);
                    matrices.popPose();
                    budgetLeft-=bits.length*4;
                    drawn+=bits.length*4;
                }
            }
            if (dais || fault) {
                matrices.scale(lane.length(), (float) (1 - retreat), lane.radius());
            } else if (cavity) {
                matrices.scale(lane.radius(), (float) (1 - retreat), lane.radius());
            } else {
                matrices.translate(separation, 0, 0);
                double hand = milestone == 1 ? -1D : 1D;
                matrices.rotate(Axis.YP, (float) (hand * ((1D - opened) * (shard ? 1.24 : .34) + release * .26)));
                matrices.rotate(Axis.XP, (float) (hand * ((1D - opened) * .52 + release * .21)));
                if (shard && moving) matrices.rotate(Axis.ZP, (float) (.4 * Math.sin(seconds * .92 + variant)));
                float size = (float) (lane.radius() * (1 - retreat * retreat) * (.62 + .38 * rise));
                matrices.scale(size, size, size);
                if (moving || broken || falling) {
                    double tilt = collapse * (milestone == 1 ? -.38 : .32);
                    matrices.rotate(Axis.ZP, (float) (drift * .25 + separation * .35 + tilt));
                }
            }
            PoseStack.Pose pose = matrices.last();
            for (Face face : mesh) {
                boolean emissive = face.material() == VEIN || face.material() == CRYSTAL;
                if (dais && emissive && (broken || falling)
                        && face.a().x < Math.max(breakAge, collapse) * .88D) continue;
                double pulse = .7 + .28 * Math.cos(seconds * 2.7 - face.a().x * 15);
                if (emissive && moving) {
                    if ((dais || fault) && entering && seconds < 4.5) {
                        double wave = seconds*.46 - Math.floorMod(cast.seed(),8)*.075;
                        pulse += .8 * Math.max(0,1-Math.abs(face.a().x-wave)*5);
                    }
                    double charge = Math.max(0D, 1D - Math.abs(face.a().x + .5D - opened) * 4D);
                    pulse += .48D * charge * (1D - opened) + release * .38D;
                    if (fault && groundCollapse > 0) pulse += .18D * (1D + Math.cos(
                            6D * seconds - face.a().x * 13D + variant));
                }
                if (fault && (cast.stage() & 15) > 0 && !restoring && seconds < 1.4) {
                    pulse += .7 * Math.max(0, 1 - Math.abs(seconds * .85 - face.a().x) * 6);
                }
                double intensity = emissive ? (moving ? pulse : .9) * (1 - retreat)
                        * (broken ? .55 : 1) * (1 - collapse * .48) : 1 - retreat * .4;
                emit(vertices, pose, face, Math.clamp((int) (255 * intensity), 32, 255),
                        emissive ? FULL_BRIGHT : ROCK_LIGHT);
            }
            if (rib) {
                int rings = groundCollapse == 0 ? 1 : 2;
                for (int ring=0; ring<rings && drawn+cost+DIADEM.length*4<=budget; ring++) {
                    matrices.pushPose();
                    matrices.translate(variant==1 ? .13 : -.08, .68-collapse*.31, -.155);
                    double turn = !moving ? 0 : seconds*(.46+.18*groundCollapse);
                    matrices.rotate(Axis.YP, (float)(ring==0 ? .29 : -1.02));
                    matrices.rotate(Axis.ZP, (float)(variant+(ring==0 ? turn : -turn)+collapse*1.6));
                    float size=(float)((ring==0 ? 1 : .79)*(1-.68*collapse));
                    matrices.scale(size,size,size);
                    for (int i=0; i<DIADEM.length; i++) {
                        if (collapse>.5 && (i/2)%2==0) continue;
                        double glow=moving ? .76+.23*Math.cos(turn*3-i/2) : .85;
                        emit(vertices, matrices.last(), DIADEM[i], (int)(255*glow*(1-retreat)),FULL_BRIGHT);
                    }
                    matrices.popPose();
                    drawn+=DIADEM.length*4;
                }
            }
            matrices.popPose();
            drawn += cost;
            // Small fragments peel away along ballistic arcs only while their parent is moving.
            // Their vertices count against the same budget as the signed environment mesh.
            if (!planar && !shard && moving && !restoring && (release > .001D || opened < 1D)) {
                double time = release > .001D ? collapse : opened;
                int count = rib ? 5 : 3;
                for (int chip = 0; chip < count; chip++) {
                    Face[] bits = DEBRIS[(variant + chip) % DEBRIS.length];
                    int chipCost = bits.length * 4;
                    if (drawn + chipCost > budget) break;
                    double flight = Math.clamp((time - chip * .05D) / .78D, 0D, 1D);
                    if (flight <= 0D || flight >= 1D) continue;
                    double angle = chip * 2.39996D + lane.x() * .28D + lane.z();
                    double reach = lane.radius() * (.13D + .29D * flight);
                    double height = lane.radius() * (.34D * flight - .64D * flight * flight);
                    float scale = (float) (lane.radius() * .135D * Math.sin(flight * Math.PI));
                    matrices.pushPose();
                    matrices.translate(lane.x() + Math.cos(angle) * reach, lane.y() + height - drop,
                            lane.z() + Math.sin(angle) * reach);
                    matrices.rotate(Axis.YP, (float) (angle + flight * 3.2D));
                    matrices.rotate(Axis.ZP, (float) (flight * (chip % 2 == 0 ? 4D : -4D)));
                    matrices.scale(scale, scale, scale);
                    for (Face bit : bits) emit(vertices, matrices.last(), bit, 225,
                            bit.material() == CRYSTAL ? FULL_BRIGHT : ROCK_LIGHT);
                    matrices.popPose();
                    drawn += chipCost;
                }
            }
        }
        return drawn;
    }

    static int drawCavityFloor(PoseStack matrices, VertexConsumer vertices, SpellCastPacket cast,
                               double seconds, Vec3 camera, int budget) {
        double retreat = cast.stage() == 255 ? Math.clamp(seconds / 2D, 0D, 1D) : 0D;
        if (retreat >= 1D) return 0;
        int drawn = 0;
        PoseStack.Pose pose = matrices.last();
        for (var lane : cast.lanes()) {
            if (drawn + 4 > budget) break;
            if (camera.distanceToSqr(lane.x(), lane.y(), lane.z()) > 96 * 96) continue;
            for (int corner = 3; corner >= 0; corner--) {
                Vec3 point = cavityCorner(corner, -.86, .60);
                vertices.addVertex(pose, (float) (lane.x() + point.x * lane.radius()),
                        (float) (lane.y() + point.y * (1 - retreat)),
                        (float) (lane.z() + point.z * lane.radius()));
            }
            drawn += 4;
        }
        return drawn;
    }

    static int drawCocoon(PoseStack matrices, VertexConsumer vertices, SpellCastPacket cast,
                          double seconds, Vec3 camera, int budget) {
        var lane = cast.lanes().getFirst();
        int roster = (int) lane.length();
        if (roster < 6 || roster > 8 || lane.radius() < 2 || lane.radius() > 10.25F
                || camera.distanceToSqr(lane.x(), lane.y(), lane.z()) > 96 * 96) return 0;
        int mask = cast.stage();
        boolean rupture = cast.spellId().equals("seal_cocoon_break") || mask == 0;
        boolean reducedMotion = SpellVisualRenderer.reducedMotion();
        float burst = (float) Math.clamp(seconds / .95, 0, 1);
        int alpha = rupture ? (int) (135 * (1 - burst))
                : reducedMotion ? 110
                : (int) (106 + 16 * (0.5 + 0.5 * Math.sin(seconds * 2.1)));
        if (alpha <= 0) return 0;
        Face[] section = SHELL[roster - 6];
        int drawn = 0;
        for (int slot = 0; slot < roster; slot++) {
            if (mask != 0 && (mask & (1 << slot)) == 0) continue;
            if (drawn + section.length * 4 > budget) break;
            matrices.pushPose();
            matrices.translate(lane.x(), lane.y(), lane.z());
            matrices.rotate(Axis.YP, (float) -(Math.PI * 2D * slot / roster));
            if (rupture && !reducedMotion) {
                matrices.translate(burst * 2.4F, burst * .55F, 0);
                matrices.rotate(Axis.ZP, burst * .9F);
            }
            matrices.scale(lane.radius(), lane.radius(), lane.radius());
            PoseStack.Pose pose = matrices.last();
            for (Face face : section) {
                int tint = switch (face.material()) {
                    case VEIN -> alpha << 24 | 0xe8d5ff;
                    case CRYSTAL -> alpha << 24 | 0xab85e1;
                    default -> (alpha / 2) << 24 | 0x8864bd;
                };
                shellVertex(vertices, pose, face.a(), face.normal(), .46F, .46F, tint);
                shellVertex(vertices, pose, face.b(), face.normal(), .54F, .46F, tint);
                shellVertex(vertices, pose, face.c(), face.normal(), .54F, .54F, tint);
                shellVertex(vertices, pose, face.d(), face.normal(), .46F, .54F, tint);
            }
            matrices.popPose();
            drawn += section.length * 4;
        }
        return drawn;
    }

    private static void shellVertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, Vec3 normal,
                                    float u, float v, int color) {
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                .setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT).setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static Face[] shell(int roster) {
        List<Face> mesh = new ArrayList<>();
        double span = Math.PI * 2 / roster;
        // Four concentric membranes and ten vertical rings: the cocoon now
        // reads as a layered living shell instead of three thin bands.
        int rings = 10;
        for (int layer = 0; layer < 4; layer++) {
            Vec3[][] ring = new Vec3[rings + 1][5];
            for (int y = 0; y <= rings; y++) {
                double height = y / (double) rings;
                double arc = Math.pow(Math.sin(Math.PI * (.045 + .91 * height)), .72);
                double radius = arc * (1 - layer * .09) + .10;
                for (int x = 0; x < 5; x++) {
                    double angle = (x / 4D - .5) * span * (.95 - layer * .16) + .055 * Math.sin(height * 9);
                    ring[y][x] = new Vec3(radius * Math.cos(angle),
                            (height - .5) * (2.09 - layer * .24), radius * Math.sin(angle));
                }
            }
            for (int y = 0; y < rings; y++) {
                for (int x = 0; x < 4; x++) {
                    if (layer > 0 && (x == 1 || x == 2)) continue;
                    int material = x == (y % 4) ? VEIN : layer > 0 ? CRYSTAL : OBSIDIAN;
                    face(mesh, material, ring[y][x], ring[y + 1][x],
                            ring[y + 1][x + 1], ring[y][x + 1]);
                }
            }
        }
        return mesh.toArray(Face[]::new);
    }

    private static Face[] cavity() {
        var mesh = new ArrayList<Face>();
        for (int side = 0; side < 4; side++) {
            Vec3 a = cavityCorner(side, 0, .96);
            Vec3 b = cavityCorner(side + 1, 0, .96);
            Vec3 A = cavityCorner(side, -.83, .59);
            Vec3 B = cavityCorner(side + 1, -.83, .59);
            Vec3 ledgeA = cavityCorner(side, -.31, .77);
            Vec3 ledgeB = cavityCorner(side + 1, -.31, .77);
            face(mesh, BASALT, b, a, ledgeA, ledgeB);
            face(mesh, OBSIDIAN, ledgeB, ledgeA, A, B);
            face(mesh, VEIN, ledgeB.add(0, -.06, 0), ledgeA.add(0, -.06, 0),
                    ledgeA.scale(1.02), ledgeB.scale(1.02));
        }
        return mesh.toArray(Face[]::new);
    }

    private static Vec3 cavityCorner(int i, double y, double size) {
        double angle = Math.PI / 4 + Math.PI / 2 * i;
        return new Vec3(Math.cos(angle) * size, y, Math.sin(angle) * size);
    }

    private record Face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal, int material) {}

    private static void face(List<Face> mesh, int material, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        Vec3 normal = b.subtract(a).cross(c.subtract(a)).normalize();
        mesh.add(new Face(a, b, c, d, normal, material));
    }

    private static void emit(VertexConsumer out, PoseStack.Pose pose, Face face, int intensity, int light) {
        float u = ((face.material() % 4) * 16 + .5F) / 64;
        float v = ((face.material() / 4) * 16 + .5F) / 32;
        float right = u + 15F / 64;
        float bottom = v + 15F / 32;
        vertex(out, pose, face.a(), face.normal(), u, v, intensity, light);
        vertex(out, pose, face.b(), face.normal(), right, v, intensity, light);
        vertex(out, pose, face.c(), face.normal(), right, bottom, intensity, light);
        vertex(out, pose, face.d(), face.normal(), u, bottom, intensity, light);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, Vec3 n,
                               float u, float v, int intensity, int light) {
        out.addVertex(pose, (float)p.x, (float)p.y, (float)p.z)
                .setColor(intensity, intensity, intensity, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float)n.x, (float)n.y, (float)n.z);
    }

    private static Face[] island(long seed) {
        var mesh = new ArrayList<Face>();
        Random r = new Random(seed);
        rock(mesh, r, 0, 0, 0, .46, .32, .36);
        rock(mesh, r, -.22, .09, -.12, .25, .18, .15);
        rock(mesh, r, .29, .06, .17, .21, .19, .19);
        for (int i = 0; i < 4; i++) {
            double x = -.27 + i * .13;
            double z = -.12 + x * .3;
            block(mesh, CARVED, x, .125, z, .115, .055 + .025 * i, .15);
            if (i != 1) block(mesh, OBSIDIAN, x, .205 + i * .015, z, .095, .12, .105);
        }
        block(mesh, CARVED, -.27, .27, -.2, .12, .06, .13);
        // A cracked outer colonnade, stepped altar and three taller resonance
        // crystals give each floating island a readable silhouette from the
        // far rim without changing its signed placement envelope.
        for (int i = 0; i < 12; i++) {
            double angle = i * Math.PI / 6.0;
            double radius = .33 + .025 * Math.sin(i * 2.1);
            double x = Math.cos(angle) * radius, z = Math.sin(angle) * radius;
            double height = .05 + .035 * (i % 3);
            block(mesh, i % 4 == 0 ? CARVED : END_STONE, x, .14, z,
                    .058, height, .062);
            if (i % 3 == 0) {
                block(mesh, OBSIDIAN, x * 1.06, .14 + height + .035, z * 1.06,
                        .045, .07, .045);
                block(mesh, CRYSTAL, x * .92, .16 + height + .075, z * .92,
                        .022, .075, .022);
            }
        }
        for (int step = 0; step < 3; step++) {
            double width = .19D - step * .045D;
            block(mesh, step == 2 ? CRYSTAL : CARVED, 0, .285 + step * .045, -.02,
                    width, .034, width);
        }
        crystal(mesh, r, -.12, .27, .16, .06, .25);
        crystal(mesh, r, .25, .21, -.15, .052, .21);
        crystal(mesh, r, .04, .34, .03, .045, .27);
        for (int i = 0; i < 7; i++) crystal(mesh, r, .09 + r.nextDouble() * .32,
                .12, -.08 + r.nextDouble() * .31, .035 + r.nextDouble() * .025, .06 + r.nextDouble() * .16);
        return mesh.toArray(Face[]::new);
    }

    private static Face[] debris(long seed) {
        var mesh = new ArrayList<Face>();
        var random = new Random(seed);
        rock(mesh, random, 0, 0, 0, .37, .3, .49);
        crystal(mesh, random, .08, .09, 0, .12, .22);
        // A second, smaller shard cluster makes the larger debris read as a
        // broken piece of the world rather than a floating pebble.
        crystal(mesh, random, -.13, .05, .12, .08, .15);
        block(mesh, CARVED, -.17, .07, -.12, .115, .055, .13);
        block(mesh, OBSIDIAN, .18, .03, .13, .10, .075, .11);
        block(mesh, END_STONE, .02, -.04, -.21, .15, .05, .12);
        crystal(mesh, random, .22, .09, -.08, .06, .17);
        return mesh.toArray(Face[]::new);
    }

    private static void rock(List<Face> mesh, Random r, double x, double y, double z,
                             double width, double depth, double drop) {
        final int sides = 9;
        Vec3[][] rings = new Vec3[4][sides];
        double[] sizes = {.80, 1, .73, .25};
        double[] heights = {.13, .01, -drop * .55, -drop};
        int[] stratum = {END_STONE, BASALT, OBSIDIAN};
        Vec3 offset = new Vec3(x, y, z);
        for (int j = 0; j < sides; j++) {
            double angle = Math.PI * 2 * j / sides;
            double jag = .72 + r.nextDouble() * .25;
            for (int i = 0; i < rings.length; i++) {
                double skew = i * .037;
                rings[i][j] = offset.add(Math.cos(angle) * width * sizes[i] * jag + skew,
                        heights[i] + r.nextDouble() * .052, Math.sin(angle) * depth * sizes[i] * jag);
            }
        }
        for (int j = 0; j < sides; j++) {
            int k = (j + 1) % sides;
            Vec3 summit = offset.add(0, .14, 0);
            face(mesh, END_STONE, rings[0][k], rings[0][j], summit, summit);
            for (int i = 0; i < 3; i++) {
                int material = i == 1 && j % 4 == 0 ? CARVED : stratum[i];
                face(mesh, material, rings[i][j], rings[i][k], rings[i+1][k], rings[i+1][j]);
            }
            Vec3 bottom = offset.add(.11, -drop - .02, 0);
            face(mesh, OBSIDIAN, rings[3][j], rings[3][k], bottom, bottom);
        }
    }

    private static void crystal(List<Face> mesh, Random random, double x, double y, double z,
                                double radius, double height) {
        Vec3 tip = new Vec3(x + radius * (random.nextFloat() - .2), y + height, z + radius * .3);
        for (int i = 0; i < 5; i++) {
            double angle = i * Math.PI * .4;
            double next = (i + 1) * Math.PI * .4;
            Vec3 a = new Vec3(x + Math.cos(angle) * radius, y, z + Math.sin(angle) * radius);
            Vec3 b = new Vec3(x + Math.cos(next) * radius, y, z + Math.sin(next) * radius);
            face(mesh, i % 2 == 0 ? CRYSTAL : OBSIDIAN, b, a, tip, tip);
        }
    }

    private static Face[] rib(int variant) {
        var mesh = new ArrayList<Face>();
        // The three silhouettes share the same signed placement envelope.
        // One retains the keystone, another a broken right pier, and the last
        // carries a displaced crown above a low run of sanctuary steps. Nine
        // courses and a higher crown make the broken seal read as a monument
        // even at the far rim of the 69-block arena.
        int leftCourses = variant == 1 ? 5 : 9;
        int rightCourses = variant == 1 ? 9 : variant == 2 ? 4 : 6;
        block(mesh, BASALT, -.35, -.39, .03, .31, .19, .40);
        block(mesh, BASALT, .32, -.38, .08, .27, .18, .34);
        block(mesh, END_STONE, -.35, -.25, .03, .25, .12, .32);
        block(mesh, END_STONE, .32, -.25, .08, .24, .12, .29);
        for (int step = 0; step < 9; step++) {
            double progress = step / 8D;
            double leftX = -.35 + progress * progress * .30;
            double rightX = .32 - progress * progress * .20;
            double y = -.17 + progress * .80;
            double taper = .25 - progress * .10;
            if (step < leftCourses) {
                block(mesh, OBSIDIAN, leftX, y, .03 - progress * .06, taper, .147, taper);
                block(mesh, step % 3 == 0 ? CARVED : END_STONE,
                        leftX, y + .028, -.09, taper * .88, .059, .053);
                if (step > 1) block(mesh, VEIN, leftX + taper * .41, y, -.10, .032, .10, .044);
            }
            if (step < rightCourses) {
                block(mesh, BASALT, rightX, y, .08 + progress * .05, taper * .94, .147, taper * 1.1);
                block(mesh, CARVED, rightX, y + .031, -.02, taper * .92, .055, .061);
                if (variant == 1 && step > 2) block(mesh, VEIN, rightX - taper * .36, y, -.04, .030, .096, .046);
            }
        }
        double crownX = variant == 1 ? .13D : -.08D;
        var fractureRng = new Random(41L + variant * 17L);
        rock(mesh, fractureRng, crownX, variant == 2 ? .66D : .60D, .03, .19, .14, .16);
        crystal(mesh, fractureRng, crownX, .70, .02, .087, .13);
        crystal(mesh, fractureRng, variant == 1 ? -.23D : .19D, .38, .08, .073, .16);
        crystal(mesh, fractureRng, .02D, .54, -.06, .055, .12);
        for (int step = 0; step < 4; step++) {
            double x = variant == 1 ? -.29D : .28D;
            double z = -.29D + step * .066D;
            block(mesh, step == 3 ? CARVED : BASALT, x, -.465D + step * .031D,
                    z, .29D - step * .021D, .071D, .115D);
        }
        return mesh.toArray(Face[]::new);
    }

    private static void block(List<Face> mesh, int material, double x, double y, double z,
                              double w, double h, double d) {
        Vec3 a = new Vec3(x-w/2, y-h/2, z-d/2);
        Vec3 b = a.add(w,0,0), c = a.add(w,0,d), e = a.add(0,0,d);
        Vec3 A = a.add(0,h,0), B = b.add(0,h,0), C = c.add(0,h,0), E = e.add(0,h,0);
        face(mesh, material, a, b, c, e);
        face(mesh, material, E, C, B, A);
        face(mesh, material, b, a, A, B);
        face(mesh, material, c, b, B, C);
        face(mesh, material, e, c, C, E);
        face(mesh, material, a, e, E, A);
    }

    /** Floor-level masonry inlays. All silhouettes stay inside the admitted course. */
    private static Face[] dais() {
        var mesh = new ArrayList<Face>();
        for (int tile = 0; tile < 10; tile++) {
            double x = tile / 10D, next = (tile + .97D) / 10D;
            double edge = tile == 0 || tile == 9 ? .65D : .96D;
            inlay(mesh, tile % 3 == 1 ? OBSIDIAN : BASALT, x, next, -edge, edge, .008D);
            inlay(mesh, CARVED, x + .008D, next - .008D, -.68D, -.51D, .016D);
            inlay(mesh, END_STONE, x + .011D, next - .011D, .53D, .76D, .018D);
            if (tile % 2 == 0) {
                double middle = (x + next) / 2D;
                face(mesh, VEIN, new Vec3(middle - .031D, .026D, 0D),
                        new Vec3(middle, .026D, .39D),
                        new Vec3(middle + .031D, .026D, 0D),
                        new Vec3(middle, .026D, -.39D));
            } else {
                inlay(mesh, CRYSTAL, x + .02D, next - .017D, -.08D, .08D, .023D);
            }
        }
        return mesh.toArray(Face[]::new);
    }

    private static void inlay(List<Face> mesh, int material, double x, double next,
                              double left, double right, double y) {
        face(mesh, material, new Vec3(x, y, left), new Vec3(x, y, right),
                new Vec3(next, y, right), new Vec3(next, y, left));
    }

    private static Face[] fracture(int branches) {
        var mesh = new ArrayList<Face>();
        var random = new Random(30 + branches);
        Vec3[] spine = new Vec3[15];
        for (int i = 0; i < spine.length; i++) {
            double progress = i / (double) (spine.length - 1);
            spine[i] = new Vec3(progress, 0,
                    Math.sin(progress * 7) * .25 + (random.nextDouble() - .5) * .21);
        }
        faultPath(mesh, spine, .19, .31);
        for (int branch = 1; branch <= branches; branch++) {
            Vec3 anchor = spine[branch * 12 / (branches + 1) + 1];
            Vec3[] leg = {anchor,
                    anchor.add(.06, 0, branch % 2 == 0 ? .26 : -.26),
                    anchor.add(.11, 0, branch % 2 == 0 ? .48 : -.48),
                    anchor.add(.19, 0, branch % 2 == 0 ? .57 : -.57)};
            faultPath(mesh, leg, .085, .21);
        }
        return mesh.toArray(Face[]::new);
    }

    private static void faultPath(List<Face> mesh, Vec3[] path, double width, double height) {
        for (int i = 1; i < path.length; i++) {
            Vec3 a = path[i - 1];
            Vec3 b = path[i];
            double end = i == path.length - 1 ? width * .16 : width;
            Vec3 l = a.add(0, height, -width), r = a.add(0, height * .7, width);
            Vec3 L = b.add(0, height, -end), R = b.add(0, height * .7, end);
            Vec3 left = a.add(0, .035, -width * .26), right = a.add(0, .036, width * .26);
            Vec3 eLeft = b.add(0, .035, -end * .26), eRight = b.add(0, .036, end * .26);
            face(mesh, BASALT, l, L, b.add(0, 0, -end * 1.44), a.add(0, 0, -width * 1.44));
            face(mesh, CARVED, left, eLeft, L, l);
            face(mesh, OBSIDIAN, r, R, eRight, right);
            face(mesh, BASALT, a.add(0, 0, width * 1.44), b.add(0, 0, end * 1.44), R, r);
            face(mesh, CAVITY, a.add(0, .026, .8 * width), b.add(0, .026, .8 * end),
                    b.add(0, .026, -.8 * end), a.add(0, .026, -.8 * width));
            face(mesh, VEIN, right, eRight, eLeft, left);
        }
    }
}
