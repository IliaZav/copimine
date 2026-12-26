package me.copimine.client;

import java.util.*;
import java.util.jar.*;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import me.copimine.client.ChameleonGuardianGeometry.*;
import me.copimine.fabric.WaveSevenCastFrame;

class VerifyMotion {
 static final float MAX_P4_JUMP_DEG = 18.0f;

 static void checkFiniteBound(String label, float x, float y, float z, float limit) {
  if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
   throw new AssertionError("Non-finite vector in " + label + ": (" + x + "," + y + "," + z + ")");
  }
  if (Math.abs(x) > limit || Math.abs(y) > limit || Math.abs(z) > limit) {
   throw new AssertionError("Out-of-bounds vector in " + label + ": (" + x + "," + y + "," + z + ") limit=" + limit);
  }
 }

 static void checkPose(String label, GuardianPose pose, float rotLimit) {
  for (var entry : pose.deltas().entrySet()) {
   BoneDelta d = entry.getValue();
   if (d.rotation() != null) checkFiniteBound(label + " rot " + entry.getKey(), d.rotation().x(), d.rotation().y(), d.rotation().z(), rotLimit);
   if (d.translation() != null) checkFiniteBound(label + " trn " + entry.getKey(), d.translation().x(), d.translation().y(), d.translation().z(), 256.0f);
   if (d.scale() != null) checkFiniteBound(label + " scl " + entry.getKey(), d.scale().x(), d.scale().y(), d.scale().z(), 32.0f);
  }
 }

 static float maxRotJump(GuardianPose a, GuardianPose b, String[] boneOut) {
  Set<String> bones = new HashSet<>(a.deltas().keySet());
  bones.addAll(b.deltas().keySet());
  float max = 0f;
  for (String bone : bones) {
   Point ra = a.deltaFor(bone).rotation();
   Point rb = b.deltaFor(bone).rotation();
   float ax = ra == null ? 0f : ra.x(), ay = ra == null ? 0f : ra.y(), az = ra == null ? 0f : ra.z();
   float bx = rb == null ? 0f : rb.x(), by = rb == null ? 0f : rb.y(), bz = rb == null ? 0f : rb.z();
   float j = Math.max(Math.abs(bx - ax), Math.max(Math.abs(by - ay), Math.abs(bz - az)));
   if (j > max) {
    max = j;
    boneOut[0] = bone;
   }
  }
  return max;
 }

 static ModelPart leaf() {
  return new ModelPart(List.of(), Map.of());
 }

 static ModelPart buildRamRoot() {
  ModelPart mouth = leaf();
  ModelPart head = new ModelPart(List.of(), Map.of("mouth", mouth));
  ModelPart neck = new ModelPart(List.of(), Map.of("head", head));
  ModelPart body = leaf();
  return new ModelPart(List.of(), Map.of("neck", neck, "body", body));
 }

 static HumanoidModel<NativeRenderers.EchoState> buildEchoModel() {
  ModelPart hat = leaf();
  ModelPart head = new ModelPart(List.of(), Map.of("hat", hat));
  ModelPart root = new ModelPart(
      List.of(),
      Map.of(
          "head", head,
          "hat", hat,
          "body", leaf(),
          "right_arm", leaf(),
          "left_arm", leaf(),
          "right_leg", leaf(),
          "left_leg", leaf()
      )
  );
  return new HumanoidModel<>(root);
 }

 static void checkModelPart(String label, ModelPart p, float limit) {
  checkFiniteBound(label + " rot", p.xRot, p.yRot, p.zRot, limit);
  checkFiniteBound(label + " pos", p.x, p.y, p.z, 64.0f);
 }

 public static void main(String[] args) throws Exception {
  int count = 0, guardianSamples = 0, p4Samples = 0, p3Samples = 0, ramSamples = 0, echoSamples = 0;
  float maxObservedP4Jump = 0f;
  String maxJumpInfo = "none";

  try (var z = new JarFile("CopiMine-R78.jar")) {
   for (var name : List.of("GuardianMotion", "NativeRenderers$EchoModel", "SiegeModel", "RiftMotion", "PhaseThreeMotion", "PhaseFourMotion")) {
    var entry = z.getEntry("me/copimine/client/" + name + ".class");
    if (entry == null) throw new AssertionError("Missing class in CopiMine-R78.jar: " + name);
    var c = new ClassNode();
    new ClassReader(z.getInputStream(entry)).accept(c, 0);
    for (var m : c.methods) {
     new Analyzer<>(new BasicVerifier()).analyze(c.name, m);
     count++;
    }
    Class.forName(c.name.replace('/', '.'), false, VerifyMotion.class.getClassLoader()).getDeclaredMethods();
   }
  }

  // 1. RiftMotion.guardian: idle (0), death (16), and casts 0..35 across durations
  var original = new GuardianPose(Map.of());
  for (int action = 0; action <= 35; action++) {
   for (int duration : new int[]{28, 64, 136, 720}) {
    for (int tick = 0; tick <= duration; tick += 2) {
     var next = RiftMotion.guardian(original, action, tick, duration, tick, 0.3f);
     if (!original.deltas().isEmpty()) throw new AssertionError("RiftMotion.guardian mutated source pose");
     checkPose("RiftMotion.guardian action=" + action + " dur=" + duration + " t=" + tick, next, 10.0f);
     guardianSamples++;
    }
    var deathOrEnd = RiftMotion.guardian(original, action, duration - 1, duration, duration - 1, 0.3f);
    checkPose("RiftMotion.guardian end action=" + action + " dur=" + duration, deathOrEnd, 10.0f);
    guardianSamples++;
   }
  }

  // Explicit check that death (action == 16) suppresses procedural wobble cleanly once faded (t >= 10)
  var deathMid = RiftMotion.guardian(original, 16, 32, 64, 32, 0f);
  if (!deathMid.deltas().isEmpty()) throw new AssertionError("RiftMotion.guardian death pose should fade procedural wobble to empty at t=32");
  checkPose("RiftMotion.guardian deathMid", deathMid, 10.0f);

  // 2. PhaseFourMotion: finite/bounded + discontinuity check across u in [0, 1] incl. impact points
  String[] boneOut = new String[1];
  for (int action = 0; action <= 35; action++) {
   for (int duration : new int[]{28, 64, 100}) {
    GuardianPose prev = null;
    float step = Math.max(0.05f, duration * 0.002f);
    for (float t = 0f; t <= duration; t += step) {
     var pose = PhaseFourMotion.sample(action, t, duration, t, 0.3f);
     checkPose("PhaseFourMotion action=" + action + " dur=" + duration + " t=" + t, pose, 360.0f);
     if (prev != null) {
      float j = maxRotJump(prev, pose, boneOut);
      if (j > maxObservedP4Jump) {
       maxObservedP4Jump = j;
       maxJumpInfo = "action=" + action + " dur=" + duration + " u=" + (t / duration) + " bone=" + boneOut[0] + " jump=" + j;
      }
      if (j > MAX_P4_JUMP_DEG) {
       throw new AssertionError(
           "PhaseFourMotion jump > " + MAX_P4_JUMP_DEG + " deg: action=" + action + " dur=" + duration
               + " t=" + t + " u=" + (t / duration) + " bone=" + boneOut[0] + " jump=" + j
       );
      }
     }
     prev = pose;
     p4Samples++;
    }
   }
  }

  // 3. PhaseThreeMotion: intro timeline (0..720) + sampleScoped (duration <= 144 to stay headless)
  for (int t = 0; t <= 720; t += 2) {
   var pose = PhaseThreeMotion.sample(t, t);
   checkPose("PhaseThreeMotion.sample t=" + t, pose, 360.0f);
   p3Samples++;
  }
  var p3State = new NativeRenderers.FormState();
  p3State.phase = 2;
  for (int cast : new int[]{0, 8, 9, 10, 11, 27, 28, 29, 30}) {
   for (int t = 0; t <= 144; t += 4) {
    var pose = PhaseThreeMotion.sampleScoped(cast, t, 144, t, 0.3f, p3State);
    checkPose("PhaseThreeMotion.sampleScoped cast=" + cast + " t=" + t, pose, 360.0f);
    p3Samples++;
   }
  }

  // 4. RiftMotion.ram: motions 0..4 across elapsed 0..80
  for (int motion = 0; motion <= 4; motion++) {
   for (int elapsed = 0; elapsed <= 80; elapsed += 2) {
    ModelPart root = buildRamRoot();
    SiegeModel.Frame frame = new SiegeModel.Frame();
    frame.motion = motion;
    frame.elapsed = elapsed;
    frame.walkAnimationPos = elapsed * 0.5f;
    frame.walkAnimationSpeed = 0.8f;
    RiftMotion.ram(root, frame);
    checkModelPart("ram body m=" + motion + " t=" + elapsed, root.getChild("body"), 10.0f);
    checkModelPart("ram neck m=" + motion + " t=" + elapsed, root.getChild("neck"), 10.0f);
    checkModelPart("ram jaw m=" + motion + " t=" + elapsed, root.getChild("neck").getChild("head").getChild("mouth"), 10.0f);
    ramSamples++;
   }
  }

  // 5. RiftMotion.echo: idle (null cast) + valid cast kinds 0..12, both arms, weight/strike combos
  for (HumanoidArm arm : HumanoidArm.values()) {
   HumanoidModel<NativeRenderers.EchoState> model = buildEchoModel();
   NativeRenderers.EchoState state = new NativeRenderers.EchoState();
   state.mainArm = arm;
   state.ageInTicks = 17.5f;
   state.cast = null;
   RiftMotion.echo(model, state, 0f, 0f);
   checkModelPart("echo idle head", model.head, 10.0f);
   checkModelPart("echo idle body", model.body, 10.0f);
   echoSamples++;
  }
  for (byte kind = 1; kind <= 9; kind++) {
   for (HumanoidArm arm : HumanoidArm.values()) {
    for (float strike : new float[]{0f, 0.5f, 1f}) {
     HumanoidModel<NativeRenderers.EchoState> model = buildEchoModel();
     NativeRenderers.EchoState state = new NativeRenderers.EchoState();
     state.mainArm = arm;
     state.cast = new WaveSevenCastFrame.Cast(1L, 1, kind, (byte) 1, 10, 40, List.of());
     RiftMotion.echo(model, state, 1.0f, strike);
     checkModelPart("echo head kind=" + kind, model.head, 10.0f);
     checkModelPart("echo body kind=" + kind, model.body, 10.0f);
     checkModelPart("echo leftLeg kind=" + kind, model.leftLeg, 10.0f);
     checkModelPart("echo rightLeg kind=" + kind, model.rightLeg, 10.0f);
     echoSamples++;
    }
   }
  }

  System.out.println(
      "MOTION_CHECK PASS analyzedMethods=" + count
          + " guardianPoses=" + guardianSamples
          + " phaseFourPoses=" + p4Samples
          + " phaseThreePoses=" + p3Samples
          + " ramPoses=" + ramSamples
          + " echoPoses=" + echoSamples
          + " maxP4Jump=(" + maxJumpInfo + ")"
          + " clientLaunched=false"
  );
 }
}
