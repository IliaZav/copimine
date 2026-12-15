"""The body drain is unconditional; only the eyes wait for the glow ramp.

``EchoEyePassPlan`` is the small policy ``EchoEyesFeature`` consults. It imports
no Minecraft types, so this module compiles the real class and drives it across
the whole glow range.

Two guarantees are pinned, and they belong to different owners:

* the eye islands appear only after the glow ramps (this policy);
* the drain exists on every frame, including a fresh copy with dark eyes, and is
  applied by the base player pass (``EchoVanillaRenderer.ECHO_BODY_TINT`` in
  ``LivingEntityRendererMixin.getModelTint``), never by this layer.
"""

from pathlib import Path
import re
import subprocess

import pytest


ROOT = Path(__file__).resolve().parents[1]
CLIENT = ROOT / "tools/minecraft-26.3/client/src/main/java/me/copimine/client"
PLAN = CLIENT / "EchoEyePassPlan.java"
FEATURE = CLIENT / "EchoEyesFeature.java"
RENDERER = CLIENT / "EchoVanillaRenderer.java"
MIXIN = CLIENT / "mixin/LivingEntityRendererMixin.java"

HARNESS = """
import me.copimine.client.EchoEyePassPlan;

public class EchoEyePassPlanChecks {
    static void require(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
    public static void main(String[] args) {
        // A fresh copy: the eyes are still dark.
        require(!EchoEyePassPlan.eyesVisible(0.0F),
                "the eyes must stay dark at glow zero");
        require(!EchoEyePassPlan.eyesVisible(0.01F),
                "the eye pass must wait for the threshold");
        require(!EchoEyePassPlan.eyesVisible(EchoEyePassPlan.GLOW_THRESHOLD),
                "the threshold itself is still dark");
        require(EchoEyePassPlan.eyesVisible(0.03F),
                "the eyes light up above the threshold");
        require(EchoEyePassPlan.eyesVisible(1.0F),
                "a fully charged glow must show the eyes");

        // The ramp is monotonic: a lit copy never goes dark again.
        boolean lit = false;
        for (int step = 0; step <= 100; step++) {
            boolean now = EchoEyePassPlan.eyesVisible(step / 100.0F);
            require(!lit || now, "the eye ramp lost its light at step " + step);
            lit = lit || now;
        }

        System.out.println("EchoEyePassPlan OK");
    }
}
"""


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    directory = tmp_path_factory.mktemp("echo-eye-pass-plan")
    source = directory / "EchoEyePassPlanChecks.java"
    source.write_text(HARNESS, encoding="utf-8")
    build = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(directory),
         str(PLAN), str(source)],
        capture_output=True, text=True,
    )
    assert build.returncode == 0, build.stdout + build.stderr
    return directory


def test_the_eye_glow_ramp_decides_only_the_eye_islands(compiled: Path):
    run = subprocess.run(["java", "-cp", str(compiled), "EchoEyePassPlanChecks"],
                         capture_output=True, text=True)
    assert run.returncode == 0, run.stdout + run.stderr
    assert "EchoEyePassPlan OK" in run.stdout


def test_the_drain_is_not_tied_to_the_eye_ramp():
    """A copy is drained from its first frame, while its eyes are still dark.

    The old renderer returned early before the body pass, so a fresh copy showed
    the owner's skin at full brightness for a moment. The drain therefore lives
    in the base model tint, which cannot be skipped by a glow condition, and the
    eye layer no longer submits a body at all.
    """
    mixin = MIXIN.read_text(encoding="utf-8")
    tint = re.search(r"int tint = me\.copimine\.client\.EchoVanillaRenderer\.ECHO_BODY_TINT;",
                     mixin)
    assert tint, "the base pass must apply the drained body tint"
    window = mixin[mixin.index("method = \"getModelTint\""):
                   mixin.index("cir.setReturnValue(tint);")]
    assert "copimine$echoEyeGlow" not in window, (
        "the drain must never depend on the eye glow ramp"
    )
    assert window.index("bound.copimine$isEcho()") < window.index(
        "EchoVanillaRenderer.ECHO_BODY_TINT"), (
        "every echo receives the drain before any alpha handling"
    )

    feature = FEATURE.read_text(encoding="utf-8")
    submissions = re.findall(r"collector\.submitModel\(", feature)
    assert len(submissions) == 1, (
        "the eye layer must submit one model (the eyes); a second body draw "
        "doubles the skin submission and hides the copy's equipment"
    )
    assert "RenderTypes.eyes(EYES)" in feature
    assert "RenderTypes.entityTranslucent(state.skin.body().texturePath())" not in feature, (
        "the removed overlay pass must not come back"
    )
    renderer = RENDERER.read_text(encoding="utf-8")
    assert "public static final int ECHO_BODY_TINT" in renderer, (
        "the drain constant must be shared, not duplicated as a literal"
    )
