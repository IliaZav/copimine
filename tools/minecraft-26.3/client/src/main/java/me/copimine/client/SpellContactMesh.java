package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.endevent.domain.SpellCastPacket;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Short meshes that start on the server's committed swing, landing or collision tick. */
enum SpellContactMesh {
    TIDE("rift_arrival_1", 0x11657b, 0x8cfff9),
    WINGS("rift_arrival_2", 0x321146, 0xfb58ba),
    MAWS("rift_arrival_3", 0x480d73, 0xe7a1ff),
    SPIRES("rift_arrival_4", 0x211c64, 0xffdd94),
    SHROUD("rift_arrival_5", 0x27124a, 0x9775ff),
    BASTION("rift_arrival_6", 0x822031, 0xffbd61),
    MIRRORS("rift_arrival_7", 0x352591, 0xcdf9ff),
    RAM_QUAKE("ram_quake", 0x69319e, 0xf1adff),
    RAM_FINISH("ram_finish", 0xb23718, 0xffe699),
    RAM_IMPACT("ram_impact", 0x962940, 0xffba57),
    RAM_DRIVE("ram_drive", 0x751bae, 0xffddb5),
    AWAKENING("phase_awakening_contact", 0x4d2794, 0xffbbf4),
    RIFT("phase_rift_contact", 0xd84823, 0xffbc79),
    OVERLOAD("phase_overload_contact", 0xa62515, 0xffeb82),
    LAST_SEAL("phase_last_seal_contact", 0x5130b2, 0xefd9ff),
    GUARDIAN_BASIC("guardian_basic_contact", 0x398d82, 0xb0fff2),
    GUARDIAN_LANCE("guardian_lance_contact", 0x3750f4, 0xcffbff),
    GUARDIAN_FIREBALL("guardian_fireball_contact", 0xba210f, 0xffde73),
    GUARDIAN_FAN("guardian_cleave_contact", 0x86eaff, 0xe3faff),
    GUARDIAN_HEAVY("guardian_heavy_contact", 0xfe8439, 0xffe7a0),
    SCULK("trial_sculk", 0x126576, 0x78ffec),
    VOLLEY("trial_volley", 0xf17531, 0xffef99),
    PRISM("trial_prism", 0x9828ff, 0xffabfa),
    WARDEN_ECHO("warden_echo_contact", 0x16aeba, 0xa4fff7),
    MINI_PULSE("mini_pulse_contact", 0x3d61ca, 0xb8deff),
    SNARE("snare_contact", 0x423292, 0xcc9bff),
    WITHER("wither_contact", 0x518abd, 0xcbeaff),
    MAGMA("magma_contact", 0xb3230b, 0xffbf39),
    INFERNO_VORTEX("inferno_vortex", 0x762041, 0xffb850),
    INFERNO_FRONT("inferno_front", 0x6e233f, 0xffa142),
    INFERNO_VENT("inferno_vent_contact", 0x672340, 0xffc768),
    INFERNO_CINDER("inferno_cinder_contact", 0xcb3617, 0xffdf80),
    VOID("void_contact", 0x8428d9, 0xf1c9ff),
    BOLT("bolt_contact", 0x5474ff, 0xf5e9ff),
    BREATH("breath_contact", 0xb12d80, 0xffa9e3),
    WEB("web_contact", 0x786ce7, 0xf2ebff);

    private static final double TAU = Math.PI * 2;
    private static final List<List<Face>> SHELLS = List.of(
            sphereMesh(32, 14), sphereMesh(24, 10), sphereMesh(16, 7));

    private record Face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal, boolean accent) { }
    private static final SpellContactMesh[] FAMILIES = values();
    private final String token;
    private final int body;
    private final int core;

    SpellContactMesh(String token, int body, int core) {
        this.token = token;
        this.body = body;
        this.core = core;
    }

    static SpellContactMesh find(String token) {
        for (SpellContactMesh family : FAMILIES) {
            if (family.token.equals(token)) return family;
        }
        return null;
    }

    int draw(PoseStack.Pose pose, VertexConsumer buffer, SpellCastPacket cast, double time,
             SpellVisualGeometry.Quality quality, boolean reducedMotion, int budget) {
        if (cast.lanes().isEmpty() || cast.stage() != 2) return 0;
        if (this == INFERNO_FRONT || this == INFERNO_VENT)
            return drawFireFront(pose, buffer, cast, time, quality, reducedMotion, budget);
        if (cast.lanes().size() != 1) return 0;
        SpellCastPacket.Lane lane = cast.lanes().getFirst();
        Vec3 origin = new Vec3(lane.x(), lane.y(), lane.z());
        double[] progress = {Math.min(1, time * 3.1), Math.pow(1 - time, 1.35)};
        return switch (this) {
            case TIDE, WINGS, MAWS, SPIRES, SHROUD, BASTION, MIRRORS ->
                    arrival(pose,buffer,origin,time,reducedMotion,quality,budget);
            case RAM_QUAKE, RAM_FINISH, RAM_IMPACT, RAM_DRIVE ->
                    drawSiege(pose, buffer, origin, lane, time, quality, reducedMotion, budget);
            case AWAKENING, RIFT, OVERLOAD, LAST_SEAL ->
                    drawPhase(pose, buffer, origin, lane.radius(), time, quality, reducedMotion, budget);
            case INFERNO_FRONT, INFERNO_VENT -> 0;
            case INFERNO_VORTEX -> drawVortex(pose, buffer, origin, lane.radius(), lane.length(),
                    time, quality, reducedMotion, budget);
            case SCULK, VOLLEY, PRISM ->
                    release(pose,buffer,origin,lane,time,quality,reducedMotion,budget);
            case WARDEN_ECHO, MINI_PULSE, VOID -> drawShell(pose, buffer, origin, lane.radius(), progress,
                    quality, budget);
            case GUARDIAN_BASIC, GUARDIAN_FAN, GUARDIAN_HEAVY, WITHER -> drawCleave(pose, buffer, origin, lane,
                    progress, quality, budget);
            case GUARDIAN_LANCE, GUARDIAN_FIREBALL, MAGMA, INFERNO_CINDER, BOLT, BREATH, WEB, SNARE -> drawFilaments(pose, buffer, origin, lane.radius(),
                    cast.seed(), time, progress, quality, reducedMotion, budget);
        };
    }

    // Cast in the mob's aim plane so the muzzle, sonar rings and focus follow pitch.
    private int release(PoseStack.Pose pose, VertexConsumer out, Vec3 origin, SpellCastPacket.Lane lane,
                        double time, SpellVisualGeometry.Quality quality, boolean calm, int budget) {
        Vec3 aim = new Vec3(lane.dx(),lane.dy(),lane.dz()).normalize();
        if (aim.lengthSqr() < .9) return 0;
        Vec3 right = aim.cross(Math.abs(aim.y) > .97 ? new Vec3(1,0,0) : new Vec3(0,1,0)).normalize();
        Vec3 up = right.cross(aim);
        int pieces = this==SCULK ? 3 : this==VOLLEY ? 5 : 6;
        double[][] section = SpellVisualRenderer.profile(quality,false);
        int used=0, nodes=this==SCULK ? 17 : 6;
        for(int p=0;p<pieces && used+(nodes+1)*section.length*4<=budget;p++){
            double lead = calm ? .66 : Math.min(1,time*1.6);
            double alpha = Math.min(1,(1-time)*2.1);
            Vec3[] curve = new Vec3[nodes];
            var widths = new ArrayList<Float>(nodes);
            int[] colors = new int[nodes];
            for(int n=0;n<nodes;n++){
                double t=n/(nodes-1.), angle=TAU*p/pieces;
                double x,y,z;
                if(this==SCULK){
                    double radius=(.26+lead*1.85)*(1-.24*p);
                    x=Math.cos(t*TAU)*radius;
                    y=Math.sin(t*TAU)*radius;
                    z=.18+lead*(2.5-p*.78);
                } else if(this==VOLLEY){
                    z=.28+(t*.6+lead*.4)*lane.length();
                    x=(p-2)*z*.18;
                    y=.18*Math.sin(t*Math.PI)-.08*(p%2);
                } else {
                    angle+=t*1.35+(calm ? 0 : lead*1.8);
                    double radius=.08+Math.sin(Math.PI*t)*(.32+lead);
                    x=Math.cos(angle)*radius;
                    y=Math.sin(angle)*radius;
                    z=.3+t*(.65+lead*1.65);
                }
                curve[n]=origin.add(right.scale(x)).add(up.scale(y)).add(aim.scale(z));
                widths.add((float)((this==SCULK ? .068 : .02+.07*Math.sin(t*Math.PI))*alpha));
                colors[n]=argb(n%4==0 || n==nodes-1 ? core : body,alpha*230);
            }
            used+=SpellVisualRenderer.tube(out,pose,curve,widths,colors,section);
        }
        return used;
    }

    // One cast per wave. Keep the centre clear for the objective and player silhouettes.
    private int arrival(PoseStack.Pose pose, VertexConsumer out, Vec3 origin, double time,
                        boolean calm, SpellVisualGeometry.Quality quality, int budget) {
        double[][] section=SpellVisualRenderer.profile(quality,false);
        int pieces=switch(this) {
            case MIRRORS -> 8;
            case SPIRES, WINGS -> 6;
            case MAWS -> 4;
            default -> 10;
        };
        int used=0;
        for(int i=0;i<pieces && used+section.length*40<=budget;i++){
            double a=TAU*i/pieces;
            double growth=calm ? 1 : Math.clamp(time*3.2-(i%3)*.19,0.,1.);
            if(growth<=.01) continue;
            double fade=Math.min(1,(1-time)*3.2)*growth;
            Vec3[] curve=new Vec3[9];
            var radii=new ArrayList<Float>(9);
            int[] colors=new int[9];
            for(int n=0;n<9;n++){
                double t=n/8., arc=Math.sin(t*Math.PI), u=t-.5;
                double r=6+growth*10, bearing=a+u*.57, height=.28+arc*.45;
                switch(this) {
                    case WINGS -> { r=10+Math.abs(u)*8; bearing=a+u*.92;
                        height=5+growth*(Math.abs(u)*8+Math.sin(arc*6)*.8); }
                    case MAWS -> { bearing=a+u*.58; height=1+growth*arc*9; }
                    case SPIRES -> { r=16+1.6*Math.sin(t*TAU); bearing=a+u*.19; height=.25+t*growth*11; }
                    case SHROUD -> { r=17-growth*9; bearing+=growth*.92+t*.4; height=.8+3*arc; }
                    case BASTION -> { r=14; height=.4+growth*(n==0||n==8?0:n==4?6:3); }
                    case MIRRORS -> { r=(i%2==0?10:15); bearing=a+Math.sin(t*TAU)*.19;
                        height=.5+growth*(1-Math.cos(t*TAU))*3.8; }
                    default -> { }
                }
                curve[n]=origin.add(Math.cos(bearing)*r,height,Math.sin(bearing)*r);
                radii.add((float)((.028+arc*.19)*fade));
                colors[n]=argb(n==4 || n==1 || n==7 ? core : body, 225*fade);
            }
            used+=SpellVisualRenderer.tube(out,pose,curve,radii,colors,section);
        }
        return used;
    }

    /** Two connected bands: a fractured stone lip and a hot sloping inner face.
     * Each band is drawn on both sides, without spawning terrain entities. */
    private int drawSiege(PoseStack.Pose pose, VertexConsumer out, Vec3 origin, SpellCastPacket.Lane lane,
                          double t, SpellVisualGeometry.Quality quality, boolean calm, int budget) {
        boolean drive = this == RAM_DRIVE;
        boolean burst = this == RAM_IMPACT;
        int n = Math.min(budget / 16, quality == SpellVisualGeometry.Quality.REDUCED ? 32 : 80);
        if (n < 12) return 0;
        double r = lane.radius() * (drive ? 1-.64*t : burst ? Math.sqrt(t) : Math.min(1,t+1./36));
        double heading = Math.atan2(lane.dz(),lane.dx());
        double gain = Math.min(1, (1-t)*9);
        double height = (this == RAM_FINISH ? 1.65 : drive ? 2.2 : burst ? 2.9 : .81)
                * (calm ? .54 : 1) * gain;
        Vec3 oldLip=null, oldPeak=null, oldRoot=null, oldWake=null;
        for (int i=0;i<=n;i++) {
            double a=heading + (drive ? 2.8*(i/(double)n-.5) : TAU*i/n);
            double split=.5+.5*Math.cos(a*17);
            double h=height*(.26+.74*split)*(burst ? Math.sin(Math.PI*t) : 1);
            Vec3 radial=new Vec3(Math.cos(a),0,Math.sin(a));
            Vec3 lip=origin.add(radial.scale(r+.09)).add(0,.08,0);
            Vec3 peak=origin.add(radial.scale(r-.08+split*.13)).add(0,.12+h,0);
            Vec3 root=origin.add(radial.scale(Math.max(.01,r-.56))).add(0,.055,0);
            if (!drive && !burst) {
                // Three faceted strips: sheared basalt, molten crown and the
                // cooling fault behind it. The outer lip stays at hit radius.
                Vec3 wake = origin.add(radial.scale(Math.max(.01, r - (this == RAM_FINISH ? 2.45 : 1.65))))
                        .add(0, .037, 0);
                if (i > 0) {
                    int rock = argb(0x776889, 235*gain), fire = argb(core, 255*gain);
                    int seam = argb(body, 205*gain);
                    SpellVisualRenderer.quad(out,pose,oldLip,lip,peak,oldPeak,radial,rock,fire);
                    SpellVisualRenderer.quad(out,pose,oldPeak,peak,root,oldRoot,radial.scale(-1),fire,seam);
                    SpellVisualRenderer.quad(out,pose,oldRoot,root,wake,oldWake,new Vec3(0,1,0),seam,argb(body,0));
                }
                oldWake=wake;
            } else if(i>0) {
                int stone=argb(0x261834,192*gain), rim=argb(core,231*gain), glow=argb(body,145*gain);
                Vec3 back=radial.scale(-1);
                SpellVisualRenderer.quad(out,pose,oldLip,lip,peak,oldPeak,radial,stone,rim);
                SpellVisualRenderer.quad(out,pose,lip,oldLip,oldPeak,peak,back,stone,rim);
                SpellVisualRenderer.quad(out,pose,oldPeak,peak,root,oldRoot,back,rim,glow);
                SpellVisualRenderer.quad(out,pose,peak,oldPeak,oldRoot,root,radial,rim,glow);
            }
            oldLip=lip; oldPeak=peak; oldRoot=root;
        }
        return n * (drive || burst ? 16 : 12);
    }

    private int drawFireFront(PoseStack.Pose pose, VertexConsumer buffer, SpellCastPacket cast, double time,
                              SpellVisualGeometry.Quality quality, boolean calm, int budget) {
        double[][] section = SpellVisualRenderer.profile(quality, false);
        int emitted = 0;
        int nodes = quality.samples();
        int required = section.length * (nodes + 1) * 4;
        int index = 0;
        double rise = Math.min(1D, .2 + time * 3.3);
        double fade = Math.min(1D, (1 - time) * 2.1);
        for (var lane : cast.lanes()) {
            if (emitted + required > budget) break;
            Vec3[] centers = new Vec3[nodes];
            int[] colors = new int[nodes];
            var radii = new ArrayList<Float>(nodes);
            double heading = index++ * 2.39996;
            if (this == INFERNO_VENT) heading += (cast.seed() & 7) * TAU / 8;
            for (int i = 0; i < nodes; i++) {
                double t = i / (double) (nodes - 1);
                double oscillation = Math.sin(heading + 5 * t - (calm ? 0 : time * 12));
                double shift = lane.radius() * (this==INFERNO_VENT ? .48 : .23) * oscillation * t;
                heading += (this==INFERNO_VENT ? .24 : .06);
                centers[i] = new Vec3(lane.x() + shift * Math.cos(heading), lane.y() + lane.length() * t * rise,
                        lane.z() + shift * Math.sin(heading));
                radii.add((float) (lane.radius() * (.04 + .82 * Math.pow(1 - t, .65))));
                colors[i] = argb(t < .18 ? 0xffe5a2 : t < .62 ? core : body, 231 * (1 - t) * fade);
            }
            emitted += SpellVisualRenderer.tube(buffer, pose, centers, radii, colors, section);
        }
        return emitted;
    }

    private int drawVortex(PoseStack.Pose pose, VertexConsumer buffer, Vec3 origin, double radius,
                           double height, double time, SpellVisualGeometry.Quality quality,
                           boolean calm, int budget) {
        if (height < 2 || radius < 2) return 0;
        double[][] section = SpellVisualRenderer.profile(quality, true);
        int nodes = quality.samples() * 2 + 3;
        int required = section.length * (nodes + 1) * 4;
        int strands = quality == SpellVisualGeometry.Quality.REDUCED ? 3 : 6;
        double reveal = Math.min(1, time * 5);
        double fade = Math.min(reveal, (1 - time) * 6);
        double spin = calm ? 0 : time * TAU * 0.67;
        int emitted = 0;
        // A furnace iris viewed from directly below. Each tooth descends as the
        // aperture closes. Leave room for at least two of the rising columns.
        int teeth = quality == SpellVisualGeometry.Quality.REDUCED ? 6 : 10;
        int count = 4*teeth + 1;
        double breath = calm ? .5 : Math.sin(Math.PI * time);
        for (int rim = 0; rim < 2 && emitted + (count+1)*section.length*4 + 2*required <= budget; rim++) {
            Vec3[] path = new Vec3[count];
            var widths = new ArrayList<Float>(count);
            int[] tint = new int[count];
            for (int i=0; i<count; i++) {
                double angle = TAU*i/(count-1) + (rim == 0 ? spin : -spin*.57);
                double notch = i%4 == 2 ? 1 : (i%2 == 1 ? .24 : 0);
                double r = radius * (rim == 0 ? .50-.21*breath-.12*notch : .79-.095*notch);
                double y = height * (rim == 0 ? .37+.10*breath : .78)
                        - height * notch * (.09+.16*breath);
                path[i] = origin.add(r*Math.cos(angle),y,r*Math.sin(angle));
                widths.add((float)((rim==0 ? .24 : .42) * (1-.76*notch) * reveal + .015));
                tint[i] = argb(notch==1 ? 0xfff0aa : rim==0 ? 0xff9926 : 0xb42318, 210*fade);
            }
            emitted += SpellVisualRenderer.tube(buffer,pose,path,widths,tint,section);
            if (quality == SpellVisualGeometry.Quality.REDUCED) break;
        }
        for (int arm = 0; arm < strands && emitted + required <= budget; arm++) {
            Vec3[] centers = new Vec3[nodes];
            int[] colors = new int[nodes];
            var radii = new ArrayList<Float>(nodes);
            boolean ash = (arm & 1) != 0;
            for (int i = 0; i < nodes; i++) {
                double t = i / (double) (nodes - 1);
                double taper = Math.sin(Math.PI * t);
                double heading = TAU * arm / strands + (ash ? -spin*.72 : spin) + t * TAU * (ash ? -.9 : 1.2);
                double opening = radius * (.19 + .81 * Math.pow(t, .88)) * (.75 + .25 * reveal);
                // Ash falls from the perimeter while hot arcs climb from the centre.
                double tooth = Math.pow(Math.max(0,Math.cos(heading*7)),4);
                double lift = height * (.12 + .82 * t) + height * .035 * taper * Math.sin(heading * 2);
                if (ash) {
                    opening = radius*(.86+.10*Math.sin(heading*3)*taper);
                    lift = height*(.92-.44*t-.3*tooth*taper);
                }
                centers[i] = origin.add(Math.cos(heading) * opening, lift, Math.sin(heading) * opening);
                radii.add((float) ((.12 + .88 * taper) * (ash ? .78+tooth*.74 : .37) * reveal + .02));
                double ember = calm ? taper : taper * (.5 + .5 * Math.sin(t * 17 - spin * 2 + arm));
                colors[i] = argb(ash ? (tooth>.45 ? 0xff4420 : 0x51132e) : ember > .55 ? 0xffe5a3 : core,
                        (ash ? 102 : 209) * taper * fade);
            }
            emitted += SpellVisualRenderer.tube(buffer, pose, centers, radii, colors, section);
        }
        return emitted;
    }

    private int drawPhase(PoseStack.Pose pose, VertexConsumer buffer, Vec3 origin, double scale,
                          double time, SpellVisualGeometry.Quality quality, boolean calm, int budget) {
        int desired = switch (this) {
            case LAST_SEAL -> 12;
            case RIFT, OVERLOAD -> 8;
            default -> 6;
        };
        int strands = quality == SpellVisualGeometry.Quality.REDUCED ? desired / 2 : desired;
        int nodes = quality.samples() + 2;
        double[][] section = SpellVisualRenderer.profile(quality, this == LAST_SEAL);
        int required = (nodes + 1) * section.length * 4;
        int emitted = 0;
        double grow = Math.min(1, time * 3);
        double fade = Math.min(1, (1 - time) * 2.4);
        for (int i = 0; i < strands && emitted + required <= budget; i++) {
            double heading = TAU * i / strands;
            double delayed = Math.max(0, (grow - (i % 3) * 0.13) / (1 - (i % 3) * 0.13));
            var path = new Vec3[nodes];
            var radii = new ArrayList<Float>(nodes);
            var colors = new int[nodes];
            for (int n = 0; n < nodes; n++) {
                double t = n / (double) (nodes - 1);
                double arch = Math.sin(Math.PI * t);
                double travel = switch (this) {
                    case AWAKENING -> (1 - t) * 0.88;
                    case RIFT -> t * (0.72 + (i & 1) * 0.18);
                    case OVERLOAD -> 0.7 - arch * .30;
                    default -> 0.87 + arch * .09 - t * .17;
                };
                double bend = switch (this) {
                    case RIFT -> (i%2==0?1:-1)*.43 * Math.sin(t * 3 * Math.PI);
                    case OVERLOAD -> (i%2==0?1:-1) * 1.32 * t;
                    default -> .53 * arch;
                };
                double lift = switch (this) {
                    case RIFT -> .20 + arch * (i % 3 + 1) * .83;
                    case OVERLOAD -> arch * 3.7;
                    case LAST_SEAL -> arch * (8.5 + (i%3)*1.8) + t * .6;
                    default -> arch * 4.1 + (1-t)*1.8;
                };
                double angle = heading + bend + (calm ? 0 : 0.2 * time * arch);
                double radius = scale * (0.24 + 0.76 * delayed) * travel;
                path[n] = origin.add(Math.cos(angle) * radius, .08 + lift * delayed, Math.sin(angle) * radius);
                radii.add((float) ((.035 + .15 * arch) * (.45 + delayed * .55)));
                colors[n] = argb(arch > .77 ? core : body, (65 + 145 * arch) * fade * delayed);
            }
            emitted += SpellVisualRenderer.tube(buffer, pose, path, radii, colors, section);
        }
        return emitted;
    }

    private int drawShell(PoseStack.Pose pose, VertexConsumer buffer, Vec3 origin, double radius,
                          double[] progress, SpellVisualGeometry.Quality quality, int budget) {
        int tier = quality.ordinal();
        while (tier + 1 < SHELLS.size() && SHELLS.get(tier).size() * 4 > budget) {
            tier++;
        }
        List<Face> mesh = SHELLS.get(tier);
        if (mesh.size() * 4 > budget || radius <= 0) return 0;
        double shellRadius = radius * (0.13 + 0.87 * progress[0]);
        int tint = argb(body, (this == WARDEN_ECHO ? 70 : 93) * progress[1]);
        int edge = argb(core, (this == WARDEN_ECHO ? 170 : 128) * progress[1]);
        for (Face face : mesh) {
            SpellVisualRenderer.quad(buffer, pose, origin.add(face.a.scale(shellRadius)),
                    origin.add(face.b.scale(shellRadius)), origin.add(face.c.scale(shellRadius)),
                    origin.add(face.d.scale(shellRadius)), face.normal, face.accent ? edge : tint, tint);
        }
        return mesh.size() * 4;
    }

    private static List<Face> sphereMesh(int slices, int bands) {
        var faces = new ArrayList<Face>(slices * bands);
        for (int row = 0; row < bands; row++) {
            double bottom = Math.PI * row / bands - Math.PI / 2;
            double top = Math.PI * (row + 1) / bands - Math.PI / 2;
            for (int i = 0; i < slices; i++) {
                double left = TAU * i / slices;
                double right = TAU * (i + 1) / slices;
                Vec3 a = spherePoint(left, bottom);
                Vec3 b = spherePoint(left, top);
                Vec3 c = spherePoint(right, top);
                Vec3 d = spherePoint(right, bottom);
                faces.add(new Face(a, b, c, d, a.add(b).add(c).add(d).normalize(),
                        (row + (i & 1)) % 4 == 0));
            }
        }
        return List.copyOf(faces);
    }

    private int drawCleave(PoseStack.Pose pose, VertexConsumer buffer, Vec3 origin,
                           SpellCastPacket.Lane lane, double[] progress,
                           SpellVisualGeometry.Quality quality, int budget) {
        double[][] section = SpellVisualRenderer.profile(quality, this == GUARDIAN_FAN || this == GUARDIAN_HEAVY);
        int samples = quality.samples() * 2;
        int required = section.length * (samples + 2) * 4;
        if (required > budget || lane.length() == 0) return 0;
        double heading = Math.atan2(lane.dz(), lane.dx());
        double sweep = lane.radius();
        double reach = lane.length() * (0.35 + 0.65 * progress[0]);
        int count = 0;
        boolean heavy = this == GUARDIAN_HEAVY;
        boolean fan = this == GUARDIAN_FAN;
        int passes = heavy || fan ? 3 : 2;
        if ((heavy || fan) && budget - count >= section.length * 28) {
            // A fast expanding ground ring sells the impact beyond the blade arc:
            // amber for the heavy landing, blue-white for the cleave fan.
            double radius = Math.max(.35D, reach * (.34D + .46D * progress[0]));
            int nodes = quality == SpellVisualGeometry.Quality.REDUCED ? 13 : 23;
            Vec3[] ring = new Vec3[nodes + 1];
            var widths = new ArrayList<Float>(nodes + 1);
            int[] tones = new int[nodes + 1];
            for (int i = 0; i <= nodes; i++) {
                double a = heading - sweep + (2D * sweep * i / nodes);
                double r = radius * (1D + .035D * Math.sin(a * 5D + origin.x * 0.37D + origin.z * 0.61D));
                ring[i] = origin.add(Math.cos(a) * r, .13D + .05D * Math.sin(i * 1.7D), Math.sin(a) * r);
                double edge = Math.sin(Math.PI * i / nodes);
                widths.add((float) ((heavy ? .075D : .052D) * (.25D + .75D * edge)
                        * (1D - .42D * progress[0])));
                tones[i] = argb(i % 3 == 0 ? core : body, (130 + 95 * edge) * progress[1]);
            }
            count += SpellVisualRenderer.tube(buffer, pose, ring, widths, tones, section);
        }
        for (int pass = 0; pass < passes && budget - count >= required; pass++) {
            Vec3[] path = new Vec3[samples + 1];
            var radii = new ArrayList<Float>(path.length);
            int[] tones = new int[path.length];
            for (int i = 0; i < path.length; i++) {
                double t = i / (double) samples;
                double shoulder = Math.sin(Math.PI * t);
                double angle = heading + sweep * (2 * t - 1);
                double radial = reach * (0.78 + 0.22 * shoulder) * (1 - pass * .14);
                double lift = .5 * shoulder;
                if (heavy) {
                    // A falling blade followed by two low, diverging shock fronts.
                    lift = pass==0 ? 2.8*(1-progress[0])*shoulder :
                            .12 + .28*shoulder*Math.abs(Math.sin(t*7*Math.PI));
                    radial *= 1 - pass*.10*(1-progress[0]);
                } else if (fan) {
                    lift = .64 + (pass-1)*.52*(2*t-1)+.26*shoulder;
                } else if (this==GUARDIAN_BASIC) {
                    lift = .95 - .81*t + shoulder*.33;
                    angle -= .12*(1-progress[0]);
                }
                path[i] = origin.add(Math.cos(angle) * radial, 0.21 + lift + (heavy ? .01 : .17) * pass,
                        Math.sin(angle) * radial);
                radii.add((float) ((pass == 0 ? 0.21 : 0.053) * (0.14 + 0.86 * shoulder)));
                tones[i] = argb(pass == 0 ? body : core,
                        (pass == 0 ? 155 : 230) * progress[1] * (0.35 + 0.65 * shoulder));
            }
            count += SpellVisualRenderer.tube(buffer, pose, path, radii, tones, section);
        }
        return count;
    }

    private int drawFilaments(PoseStack.Pose pose, VertexConsumer buffer, Vec3 origin,
                              double radius, long seed, double time, double[] progress,
                              SpellVisualGeometry.Quality quality, boolean reducedMotion, int budget) {
        double[][] section = SpellVisualRenderer.profile(quality, false);
        int count = 0;
        int arms = switch (this) {
            case WEB, SNARE -> 8;
            case BREATH -> 5;
            case MAGMA -> 7;
            case GUARDIAN_LANCE -> 9;
            case GUARDIAN_FIREBALL -> 12;
            default -> 6;
        };
        int knots = this == WEB || this == SNARE ? 5 : 4;
        int required = (knots + 1) * section.length * 4;
        int[] nodes = new int[knots];
        for (int i = 0; i < arms && budget - count >= required; i++) {
            double noise = SpellVisualGeometry.splitUnit(seed, i + 403L);
            double angle = TAU * (i + noise * 0.26) / arms;
            Vec3[] path = new Vec3[knots];
            var radii = new ArrayList<Float>(knots);
            for (int j = 0; j < knots; j++) {
                double t = j / (double) (knots - 1);
                double turn = angle + switch (this) {
                    case WEB -> 0.15 * Math.sin(3 * Math.PI * t);
                    case BREATH -> 1.3 * t;
                    case SNARE -> -0.7 * t;
                    default -> (noise - 0.5) * 0.6 * (j & 1);
                };
                double spread = radius * t * (this == SNARE ? 1 - 0.72 * progress[0]
                        : 0.3 + 0.7 * progress[0]);
                double rise = switch (this) {
                    case WEB -> 0.26 * Math.sin(Math.PI * t);
                    case SNARE -> 1.2 * (1 - t) * progress[1];
                    case MAGMA -> 0.13 + 0.68 * Math.sin(Math.PI * t) * progress[1];
                    case GUARDIAN_LANCE -> t * (0.4 + noise * 1.8) * progress[0];
                    case GUARDIAN_FIREBALL -> 0.17 + (1.4 + noise) * Math.sin(Math.PI * t) * progress[1];
                    case BREATH -> t * (1.2 + noise * 0.8) * progress[0];
                    default -> t * (0.65 + noise) * progress[0];
                };
                if (!reducedMotion && this == BREATH) turn += time * 1.2;
                path[j] = origin.add(Math.cos(turn) * spread, rise, Math.sin(turn) * spread);
                radii.add((float) ((this == WEB ? 0.045 : 0.21) * (0.08 + 0.92 * (1 - t))));
                nodes[j] = argb(j == 1 ? core : body, (235 - j * 28) * progress[1]);
            }
            count += SpellVisualRenderer.tube(buffer, pose, path, radii, nodes, section);
        }
        return count;
    }

    private static Vec3 spherePoint(double longitude, double latitude) {
        double band = Math.cos(latitude);
        return new Vec3(Math.cos(longitude) * band, Math.sin(latitude), Math.sin(longitude) * band);
    }

    private static int argb(int color, double alpha) {
        return (int) Math.clamp(alpha, 0, 255) << 24 | color;
    }
}
