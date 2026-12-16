package me.copimine.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Plays the animation clips supplied with the End Rift boss asset. */
final class UserEndBossAnimationPlayer {
    private static final String RESOURCE_PREFIX =
            "/assets/copimineclient/models/entity/end_rift_guardian/animations/";
    private static final Map<String, Clip> CLIPS = loadClips();

    private UserEndBossAnimationPlayer() {
    }

    static boolean hasClip(String animationId) {
        return CLIPS.containsKey(canonical(animationId));
    }

    /**
     * How long a switch into {@code toAnimation} should blend, in ticks.
     *
     * <p>A blend is only worth it where a snap would be seen: into a contact
     * move or a defeat the rig would otherwise jump. Looping locomotion
     * (idle/run) and the short hurt flinch blend faster so input never feels
     * laggy, and a switch into the same clip is not a switch at all.</p>
     */
    static float blendTicks(String fromAnimation, String toAnimation) {
        // Compare the clips that will actually play, not the wire ids: two
        // different spell names share one authored clip, and re-blending the
        // same clip against itself every beat would stutter the rig.
        String to = clipFor(toAnimation);
        if (to.equals(clipFor(fromAnimation))) return 0.0F;
        return switch (to) {
            case "DYING", "DEFEAT_COLLAPSE" -> 8.0F;
            case "MELEE_SWIPE", "CHEST_STRIKE", "GROUND_SLAM" -> 5.0F;
            case "HURT" -> 2.0F;
            case "COCOON_FALL" -> 4.0F;
            case "COCOON_LAND", "CAST_RELEASE", "RECOVERY" -> 2.0F;
            case "IDLE_BREATH", "RUN" -> 6.0F;
            default -> 4.0F;
        };
    }

    /**
     * Linear blend between two sampled poses.
     *
     * <p>Bone sets may differ between clips — {@code hurt.json} only animates
     * the head — so a bone missing from one side falls back to the other
     * side's value rather than to zero: snapping an unanimated bone to the
     * rest pose is exactly the invisible-but-wrong pop this exists to avoid.</p>
     */
    static ChameleonGuardianGeometry.GuardianPose blend(
            ChameleonGuardianGeometry.GuardianPose from,
            ChameleonGuardianGeometry.GuardianPose to, float weight) {
        if (from == null || to == null) return to == null ? from : to;
        float w = Math.max(0.0F, Math.min(1.0F, Float.isFinite(weight) ? weight : 1.0F));
        if (w <= 0.0F) return from;
        if (w >= 1.0F) return to;
        Map<String, ChameleonGuardianGeometry.BoneDelta> merged = new HashMap<>();
        Set<String> bones = new HashSet<>();
        bones.addAll(from.deltas().keySet());
        bones.addAll(to.deltas().keySet());
        for (String bone : bones) {
            ChameleonGuardianGeometry.BoneDelta a = from.deltas().get(bone);
            ChameleonGuardianGeometry.BoneDelta b = to.deltas().get(bone);
            if (a == null) { merged.put(bone, b); continue; }
            if (b == null) { merged.put(bone, a); continue; }
            merged.put(bone, new ChameleonGuardianGeometry.BoneDelta(
                    lerp(a.translation(), b.translation(), w),
                    lerp(a.rotation(), b.rotation(), w),
                    lerp(a.scale(), b.scale(), w)));
        }
        return ChameleonGuardianGeometry.GuardianPose.of(merged);
    }

    private static ChameleonGuardianGeometry.Point lerp(ChameleonGuardianGeometry.Point a,
                                                        ChameleonGuardianGeometry.Point b, float w) {
        return new ChameleonGuardianGeometry.Point(
                a.x() + (b.x() - a.x()) * w,
                a.y() + (b.y() - a.y()) * w,
                a.z() + (b.z() - a.z()) * w);
    }

    static float clipLengthSeconds(String animationId) {
        Clip clip = CLIPS.get(canonical(animationId));
        return clip == null ? 0.0F : clip.lengthSeconds();
    }

    /**
     * Samples source-space deltas for the direct Chameleon renderer.  Values
     * intentionally remain in the supplied Bedrock coordinate system; the
     * geometry evaluator applies the source-to-Fabric basis exactly once at
     * the absolute-pivot transform boundary.
     */
    /**
     * The supplied asset ships seven clips, but the server names twenty-five
     * animations. A missing clip used to fall back to the identity pose, so
     * eighteen of them — every spell, every cast beat, the phase shift, the
     * final strike — rendered as a frozen body: the boss looked unanimated
     * exactly when it was doing something.
     *
     * <p>Falling back to the closest authored clip keeps the rig honest: a
     * spell cast plays the chest strike, a phase shift plays the ground slam,
     * a teleport plays the swipe. The actor never invents a pose the artist
     * did not draw, and no beat is silently null.</p>
     */
    private static String clipFor(String animationId) {
        String canonicalId = canonical(animationId);
        if (CLIPS.containsKey(canonicalId)) return canonicalId;
        return switch (canonicalId) {
            case "CAST_IMPACT" -> "CAST_RELEASE";
            case "MARK_CONTROL", "SUMMON_CHANNEL", "SPELL_VOID_BLAST",
                 "SPELL_RIFT_PROJECTILE", "SPELL_RIFT_ARROWS", "SPELL_ARROW_SALVO",
                 "SPELL_VOID_MARK", "SPELL_SUMMON_SERVANTS", "SPELL_SUMMON",
                 "SPELL_RIFT_OBELISKS", "SPELL_ARENA_INFERNO" -> "CAST_CHARGE";
            case "PHASE_TRANSITION", "FINAL_STRIKE" -> "GROUND_SLAM";
            case "TELEPORT_RIP" -> "MELEE_SWIPE";
            default -> "IDLE_BREATH";
        };
    }

    static ChameleonGuardianGeometry.GuardianPose sample(String animationId, float animationProgressTicks) {
        Clip clip = CLIPS.get(clipFor(animationId));
        if (clip == null) {
            return ChameleonGuardianGeometry.GuardianPose.identity();
        }
        float seconds = (float) me.copimine.protocol.BossAnimationPlayback.authoredTicks(
                canonical(animationId), animationProgressTicks) / 20.0F;
        float time = clip.loop()
                ? (float) (seconds % Math.max(clip.lengthSeconds(), 0.001F))
                : Math.min(seconds, clip.lengthSeconds());
        Map<String, ChameleonGuardianGeometry.BoneDelta> deltas = new HashMap<>();
        for (Map.Entry<String, BoneTrack> entry : clip.bones().entrySet()) {
            BoneTrack track = entry.getValue();
            Vector rotation = track.rotation().sample(time);
            Vector position = track.position().sample(time);
            Vector scale = track.scale().sample(time);
            if (rotation == null && position == null && scale == null) {
                continue;
            }
            deltas.put(entry.getKey(), new ChameleonGuardianGeometry.BoneDelta(
                    point(position, 0.0F, 0.0F, 0.0F),
                    point(rotation, 0.0F, 0.0F, 0.0F),
                    point(scale, 1.0F, 1.0F, 1.0F)));
        }
        if (!clip.loop() && clip.lengthSeconds() > 0) {
            // The release track holds its last authored key beyond the 8-tick
            // handoff. End the added motion at that key, before recovery takes over.
            String id = canonical(animationId);
            float progress = switch (id) {
                case "CAST_RELEASE", "CAST_IMPACT" -> animationProgressTicks / 8F;
                case "CAST_CHARGE" -> animationProgressTicks / 20F;
                case "RECOVERY" -> animationProgressTicks / 12F;
                default -> time / clip.lengthSeconds();
            };
            if ("GROUND_SLAM".equals(id)) return standingSlam(time);
            accentAttack(deltas, id, progress);
        }
        return ChameleonGuardianGeometry.GuardianPose.of(deltas);
    }

    private static float smooth(float x) {
        float t = Math.clamp(x,0F,1F);
        return t*t*(3-2*t);
    }

    // Same 110th authored tick of contact, both feet planted. Lead with the
    // shoulders, then bring the lower hands down a fraction of a beat later.
    private static ChameleonGuardianGeometry.GuardianPose standingSlam(float time) {
        Map<String, ChameleonGuardianGeometry.BoneDelta> pose = new HashMap<>();
        float coil = smooth(time/2.3F)*(1-smooth((time-3.8F)/1.45F));
        float lift = smooth((time-1.6F)/3.35F)*(1-smooth((time-4.95F)/.55F));
        float hit = smooth((time-5F)/.5F)*(1-smooth((time-5.8F)/2.8F));
        float echo = smooth((time-5.25F)/.48F)*(1-smooth((time-5.9F)/1.7F));
        rotate(pose,"body",9*coil-21*lift+54*hit,24*coil-8*hit,4*coil);
        rotate(pose,"head",-6*coil+13*lift-30*hit,-20*coil+5*hit,0);
        for (int sign : new int[]{-1,1}) {
            String side = sign<0 ? "right_" : "left_";
            rotate(pose,side+"leg",-7*hit,sign*4*coil,0);
            rotate(pose,side+"leg_low",9*hit,0,0);
            rotate(pose,side+"hand",-124*lift-32*hit,sign*12*coil,sign*(31*coil+13*lift));
            rotate(pose,side+"hand_low",-78*lift+12*echo,sign*26*lift,sign*(43*coil-10*echo));
        }
        return ChameleonGuardianGeometry.GuardianPose.of(pose);
    }

    static ChameleonGuardianGeometry.GuardianPose combatStance(ChameleonGuardianGeometry.GuardianPose source,
            String id, float walk, float speed) {
        boolean stride = "RUN".equals(id) || "IDLE_BREATH".equals(id);
        boolean strike = "MELEE_SWIPE".equals(id) || "TELEPORT_RIP".equals(id) ||
                "CHEST_STRIKE".equals(id) || "GROUND_SLAM".equals(id) || "FINAL_STRIKE".equals(id)
                || id.startsWith("CAST_") || id.startsWith("SPELL_") || "RECOVERY".equals(id);
        if (!strike && !stride) return source; // Preserve the landing and death choreography.
        if (speed <= .001F && !source.hasBoneDelta("right_leg") && !source.hasBoneDelta("left_leg")
                && !source.hasBoneDelta("left_leg_low") && !source.hasBoneDelta("right_leg_low")
                && !source.hasBoneDelta("group5") && !source.hasBoneDelta("group6")) return source;
        var pose = new HashMap<>(source.deltas());
        pose.keySet().removeIf(k -> k.startsWith("group") || k.contains("leg"));
        float drive = Math.clamp(speed*1.65F,0F,1F);
        if ("GROUND_SLAM".equals(id) || "CHEST_STRIKE".equals(id)) drive=0;
        float phase = walk*.69F;
        float swing = (float)Math.sin(phase)*drive;
        for(int side : new int[]{-1,1}){
            String key = side<0 ? "right_" : "left_";
            float lift = Math.max(0,(float)Math.cos(phase)*side)*drive;
            float bend = 5+lift*22;
            rotate(pose,key+"leg",side*24*swing-bend*.52F,side*4,side*2);
            rotate(pose,key+"leg_low",bend,0,0);
            if(stride){
                rotate(pose,key+"hand",-side*15*swing,0,side*(3+lift*5));
                rotate(pose,key+"hand_low",-7-lift*12,side*4,0);
            }
        }
        if(stride) {
            rotate(pose,"body",drive*5,swing*8,swing*2.7F);
            rotate(pose,"head",-drive*3,-swing*7,-swing*2);
        }
        return ChameleonGuardianGeometry.GuardianPose.of(pose);
    }

    static ChameleonGuardianGeometry.GuardianPose braceBeam(ChameleonGuardianGeometry.GuardianPose source,
                                                            float weight) {
        if (weight<=0) return source;
        var pose = new HashMap<>(source.deltas());
        // Reuse the authored kneeling lower body, leaving the firing socket and aim intact.
        for (var entry : CLIPS.get("GROUND_SLAM").bones().entrySet()) {
            String bone = entry.getKey();
            if (!bone.contains("leg") && !bone.startsWith("group")) continue;
            BoneTrack track = entry.getValue();
            pose.put(bone,new ChameleonGuardianGeometry.BoneDelta(
                    point(track.position().sample(3F),0,0,0),point(track.rotation().sample(3F),0,0,0),null));
        }
        rotate(pose,"left_hand_low",18,22,32);
        rotate(pose,"right_hand_low",18,-22,-32);
        var base = new HashMap<>(source.deltas());
        pose.keySet().forEach(b -> base.putIfAbsent(b,new ChameleonGuardianGeometry.BoneDelta(null,null,null)));
        return blend(ChameleonGuardianGeometry.GuardianPose.of(base),
                ChameleonGuardianGeometry.GuardianPose.of(pose),smooth(weight));
    }

    // Add weight transfer to the authored track. Preserve its duration, root and end poses.
    private static void accentAttack(Map<String, ChameleonGuardianGeometry.BoneDelta> pose,
                                     String id, float t) {
        if (t <= 0 || t >= 1) return;
        float turn, dip, open, hit;
        switch (id) {
            case "MELEE_SWIPE", "TELEPORT_RIP" -> { turn=14; dip=4; open=6; hit=.46F; }
            case "CHEST_STRIKE", "SPELL_VOID_BLAST" -> { turn=0; dip=10; open=16; hit=.55F; }
            case "FINAL_STRIKE" -> { turn=18; dip=24; open=26; hit=.72F; }
            case "PHASE_TRANSITION" -> { turn=-12; dip=10; open=22; hit=.47F; }
            case "LAST_STAND_INTRO" -> { turn=16; dip=17; open=27; hit=.59F; }
            case "SPELL_ARENA_INFERNO" -> { turn=6; dip=18; open=28; hit=.63F; }
            case "SPELL_RIFT_PROJECTILE", "SPELL_RIFT_ARROWS", "SPELL_ARROW_SALVO" -> {
                turn=-10; dip=5; open=11; hit=.42F;
            }
            case "SPELL_SUMMON_SERVANTS", "SPELL_SUMMON", "SPELL_RIFT_OBELISKS", "SUMMON_CHANNEL" -> {
                turn=-3; dip=7; open=18; hit=.69F;
            }
            case "MARK_CONTROL", "SPELL_VOID_MARK", "CAST_CHARGE" -> { turn=8; dip=6; open=10; hit=.74F; }
            case "CAST_RELEASE", "CAST_IMPACT", "RECOVERY" -> { turn=-4; dip=7; open=8; hit=.28F; }
            default -> { return; }
        }
        float windup = smooth(t/(hit*.7F))*(1-smooth((t-hit*.7F)/(hit*.3F)));
        float impact = smooth((t-hit+.09F)/.09F)*(1-smooth((t-hit)/.23F));
        float trailing = smooth((t-hit)/.12F)*(1-smooth((t-hit-.12F)/.21F));
        boolean slash = "MELEE_SWIPE".equals(id) || "TELEPORT_RIP".equals(id);
        float torque = slash ? 26 : 9;
        rotate(pose,"body",-7*windup+8*impact,torque*(windup-impact),-5*trailing);
        rotate(pose,"head",4*windup-5*impact,-torque*.65F*(windup-impact),3*trailing);
        rotate(pose,"right_hand",-16*windup+14*impact,-torque*windup,10*trailing);
        rotate(pose,"left_hand",12*windup-8*impact,torque*.7F*impact,-12*trailing);
        rotate(pose,"right_hand_low",-22*windup+18*trailing,torque*impact,-12*impact);
        rotate(pose,"left_hand_low",-13*windup+12*impact,-torque*trailing,9*impact);
        float weight = beat(t,hit);
        float follow = beat(t,hit+.07F);
        rotate(pose,"body",-dip*weight,turn*weight,-turn*.28F*weight);
        rotate(pose,"head",dip*.63F*weight,-turn*.74F*weight,0);
        rotate(pose,"left_hand",dip*weight,open*weight,open*.52F*weight);
        rotate(pose,"right_hand",dip*weight,-open*weight,-open*.52F*weight);
        rotate(pose,"left_hand_low",-dip*follow,open*.65F*follow,-open*follow);
        rotate(pose,"right_hand_low",-dip*follow,-open*.65F*follow,open*follow);
    }

    private static float beat(float t, float hit) {
        double u=t<hit ? t/hit : (t-hit)/(1-hit);
        double arc=Math.sin(Math.PI*u);
        return (float)(arc*arc*(t<hit ? 1 : -.62));
    }

    private static void rotate(Map<String, ChameleonGuardianGeometry.BoneDelta> pose,
                               String bone, float pitch, float yaw, float roll) {
        var old = pose.get(bone);
        if (old == null) old = new ChameleonGuardianGeometry.BoneDelta(null,null,null);
        var r = old.rotation();
        pose.put(bone,new ChameleonGuardianGeometry.BoneDelta(old.translation(),
                new ChameleonGuardianGeometry.Point(r.x()+pitch,r.y()+yaw,r.z()+roll),old.scale()));
    }

    private static ChameleonGuardianGeometry.Point point(Vector value,
                                                          float fallbackX, float fallbackY, float fallbackZ) {
        return value == null
                ? new ChameleonGuardianGeometry.Point(fallbackX, fallbackY, fallbackZ)
                : new ChameleonGuardianGeometry.Point(value.x(), value.y(), value.z());
    }

    private static Map<String, Clip> loadClips() {
        Map<String, Clip> clips = new HashMap<>();
        load(clips, "idle.json", "IDLE_BREATH", true);
        load(clips, "running.json", "RUN", true);
        load(clips, "swipe.json", "MELEE_SWIPE", false);
        load(clips, "hurt.json", "HURT", false);
        load(clips, "dying.json", "DYING", false);
        load(clips, "death_stagger.animation.json", "DEATH_STAGGER", false);
        load(clips, "death_kneel.animation.json", "DEATH_KNEEL", false);
        load(clips, "death_shatter.animation.json", "DEATH_SHATTER", false);
        load(clips, "udar_iz_grudi.json", "CHEST_STRIKE", false);
        load(clips, "udar_po_zemle.animation.json", "GROUND_SLAM", false);
        load(clips, "phase_shift.animation.json", "PHASE_TRANSITION", false);
        load(clips, "last_stand.animation.json", "LAST_STAND_INTRO", false);
        load(clips, "cocoon_fall.animation.json", "COCOON_FALL", false);
        load(clips, "cocoon_land.animation.json", "COCOON_LAND", false);
        load(clips, "cast_charge.animation.json", "CAST_CHARGE", false);
        load(clips, "cast_release.animation.json", "CAST_RELEASE", false);
        load(clips, "cast_recovery.animation.json", "RECOVERY", false);
        load(clips, "final_strike.animation.json", "FINAL_STRIKE", false);
        load(clips, "spell_void_blast.animation.json", "SPELL_VOID_BLAST", false);
        load(clips, "spell_rift_projectile.animation.json", "SPELL_RIFT_PROJECTILE", false);
        load(clips, "spell_rift_arrows.animation.json", "SPELL_RIFT_ARROWS", false);
        load(clips, "spell_rift_arrows.animation.json", "SPELL_ARROW_SALVO", false);
        load(clips, "spell_void_mark.animation.json", "SPELL_VOID_MARK", false);
        load(clips, "spell_summon_servants.animation.json", "SPELL_SUMMON_SERVANTS", false);
        load(clips, "spell_summon_servants.animation.json", "SPELL_SUMMON", false);
        load(clips, "spell_summon_servants.animation.json", "SPELL_RIFT_OBELISKS", false);
        load(clips, "spell_arena_inferno.animation.json", "SPELL_ARENA_INFERNO", false);
        return Map.copyOf(clips);
    }

    private static void load(Map<String, Clip> clips, String fileName,
                             String canonicalId, boolean loop) {
        String resource = RESOURCE_PREFIX + fileName;
        try (InputStream stream = UserEndBossAnimationPlayer.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalStateException("Missing supplied End Rift animation resource: " + resource);
            }
            JsonObject document = JsonParser.parseReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject animations = document.getAsJsonObject("animations");
            if (animations == null || animations.entrySet().size() != 1) {
                throw new IllegalStateException("Expected one animation in " + resource);
            }
            BedrockAssetValidator.AnimationManifest manifest = BedrockAssetValidator.validateAnimation(
                    document, resource, UserEndBossModelData.sourceBoneNames());
            Map.Entry<String, JsonElement> animationEntry = animations.entrySet().iterator().next();
            JsonObject animation = animationEntry.getValue().getAsJsonObject();
            float length = (float) manifest.lengthSeconds();
            Map<String, BoneTrack> bones = new HashMap<>();
            JsonObject boneObject = animation.getAsJsonObject("bones");
            if (boneObject != null) {
                for (Map.Entry<String, JsonElement> boneEntry : boneObject.entrySet()) {
                    bones.put(boneEntry.getKey(), parseTrack(boneEntry.getValue().getAsJsonObject(),
                            resource, "animations." + animationEntry.getKey()
                                    + ".bones." + boneEntry.getKey()));
                }
            }
            BedrockAssetValidator.requireBoneClosure(resource, canonicalId,
                    manifest.boneNames(), bones.keySet());
            clips.put(canonicalId, new Clip(length, loop, Map.copyOf(bones)));
        } catch (IOException | RuntimeException error) {
            if (error instanceof IllegalStateException state) {
                throw state;
            }
            throw new IllegalStateException("Unable to load supplied End Rift animation: " + resource, error);
        }
    }

    private static BoneTrack parseTrack(JsonObject source, String resource, String path) {
        return new BoneTrack(
                parseChannel(source.get("rotation"), resource, path + ".rotation"),
                parseChannel(source.get("position"), resource, path + ".position"),
                parseChannel(source.get("scale"), resource, path + ".scale"));
    }

    private static Channel parseChannel(JsonElement source, String resource, String path) {
        if (source == null || source.isJsonNull()) {
            return Channel.EMPTY;
        }
        if (source.isJsonArray()) {
            return new Channel(List.of(new Keyframe(0.0F, readVector(source, resource, path))));
        }
        if (!source.isJsonObject()) {
            fail(resource, path + " must be an object or vector");
        }
        JsonObject keyframes = source.getAsJsonObject();
        List<Keyframe> frames = new ArrayList<>();
        Set<Double> times = new HashSet<>();
        for (Map.Entry<String, JsonElement> entry : keyframes.entrySet()) {
            if ("lerp_mode".equals(entry.getKey())) {
                fail(resource, path + ".lerp_mode is unsupported until interpolation modes are implemented");
            }
            double time;
            try {
                time = Double.parseDouble(entry.getKey());
            } catch (NumberFormatException ignored) {
                fail(resource, path + "." + entry.getKey() + " is not a numeric keyframe time");
                return Channel.EMPTY;
            }
            if (!Double.isFinite(time) || time < 0.0D || !times.add(time)) {
                fail(resource, path + "." + entry.getKey() + " is an invalid or duplicate keyframe time");
            }
            frames.add(new Keyframe((float) time, readVector(entry.getValue(), resource,
                    path + "." + entry.getKey())));
        }
        if (frames.isEmpty()) {
            fail(resource, path + " contains no keyframes");
        }
        frames.sort(Comparator.comparingDouble(Keyframe::time));
        return new Channel(List.copyOf(frames));
    }

    private static Vector readVector(JsonElement element, String resource, String path) {
        if (element == null || element.isJsonNull()) {
            fail(resource, path + " must contain a vector");
        }
        if (element.isJsonArray()) {
            return vector(element.getAsJsonArray(), resource, path);
        }
        if (!element.isJsonObject()) {
            fail(resource, path + " must contain a vector array");
        }
        JsonObject object = element.getAsJsonObject();
        if (object.has("pre") || object.has("post")) {
            fail(resource, path
                    + " uses pre/post keyframes, which are unsupported until interpolation is implemented");
        }
        if (object.size() != 1 || !object.has("vector")) {
            fail(resource + " " + path, "unsupported keyframe object fields: " + object.keySet());
        }
        return readVector(object.get("vector"), resource, path + ".vector");
    }

    private static Vector vector(JsonArray array, String resource, String path) {
        if (array.size() != 3) {
            fail(resource, path + " must contain three numbers");
        }
        float x = finite(array.get(0), resource, path + "[0]");
        float y = finite(array.get(1), resource, path + "[1]");
        float z = finite(array.get(2), resource, path + "[2]");
        return new Vector(x, y, z);
    }

    private static float finite(JsonElement element, String resource, String path) {
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()
                || !Float.isFinite(element.getAsFloat())) {
            fail(resource, path + " must be a finite number");
        }
        return element.getAsFloat();
    }

    private static void fail(String resource, String message) {
        throw new IllegalStateException("End Rift animation validation failed source="
                + resource + ": " + message);
    }

    private static String canonical(String animationId) {
        if (animationId == null || animationId.isBlank()) {
            return "IDLE_BREATH";
        }
        return animationId.trim().toUpperCase(Locale.ROOT);
    }

    private record Clip(float lengthSeconds, boolean loop, Map<String, BoneTrack> bones) {
    }

    private record BoneTrack(Channel rotation, Channel position, Channel scale) {
    }

    private record Keyframe(float time, Vector vector) {
    }

    private record Vector(float x, float y, float z) {
    }

    private static final class Channel {
        private static final Channel EMPTY = new Channel(List.of());
        private final List<Keyframe> frames;

        private Channel(List<Keyframe> frames) {
            this.frames = frames;
        }

        private Vector sample(float time) {
            if (frames.isEmpty()) {
                return null;
            }
            if (time <= frames.get(0).time()) {
                return frames.get(0).vector();
            }
            Keyframe last = frames.get(frames.size() - 1);
            if (time >= last.time()) {
                return last.vector();
            }
            for (int index = 1; index < frames.size(); index++) {
                Keyframe next = frames.get(index);
                if (time <= next.time()) {
                    Keyframe previous = frames.get(index - 1);
                    float span = next.time() - previous.time();
                    float amount = span <= 0.0F ? 1.0F : (time - previous.time()) / span;
                    return lerp(previous.vector(), next.vector(), amount);
                }
            }
            return last.vector();
        }

        private static Vector lerp(Vector first, Vector second, float amount) {
            return new Vector(
                    first.x() + (second.x() - first.x()) * amount,
                    first.y() + (second.y() - first.y()) * amount,
                    first.z() + (second.z() - first.z()) * amount);
        }
    }
}
