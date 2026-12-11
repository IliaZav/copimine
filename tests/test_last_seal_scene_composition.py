"""Master V7 §13.1: the Last Seal collision-of-worlds scene.

The final phase must read as a physically broken seal and two colliding
dimensions - not a portal room and not five particle clusters. §13.1 now grants
one explicit exception to the old portal ban: the genuine vanilla End-portal
*visual material* (star depth) is allowed on the bottom of large fissures, as
rendering material only. Functional portal blocks, frames, gateways and
teleports stay forbidden.

This probe covers what a pure test cannot see: the scene must not place a
functional portal block or teleport, the visual star-depth surface must be the
vanilla render type used by the client cavity floor, the server fallback must be
a bounded BlockDisplay scene with no damage/teleport/collision, and every cancel
path must call the composer's cleanup.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent"
MONOLITH = SRC / "CopiMineEndEvent.java"
REVEAL = SRC / "LastSealArenaReveal.java"
COMPOSER = SRC / "LastSealSceneComposer.java"
POLICY = SRC / "domain" / "LastSealSceneCompositionPolicy.java"
CLIENT = ROOT / "tools" / "minecraft-26.3" / "client" / "src" / "main" / "java" / "me" / "copimine" / "client"

# Functional portal constructs: a block, a frame, a gateway or a teleport.
# §13.1 allows only the vanilla star-depth *render type* on a fissure floor.
FORBIDDEN_FUNCTIONAL_PORTAL_TOKENS = (
    "REVERSE_PORTAL",
    "NETHER_PORTAL",
    "END_GATEWAY",
    "PORTAL_FRAME",
    "TELEPORT",
    "Material.END_PORTAL",
)


def test_the_last_seal_sources_place_no_functional_portal():
    for path in (REVEAL, COMPOSER, POLICY):
        source = path.read_text("utf-8")
        for token in FORBIDDEN_FUNCTIONAL_PORTAL_TOKENS:
            assert token not in source, (
                f"{path.name} must not contain functional portal construct {token}"
            )
    monolith = MONOLITH.read_text("utf-8")
    visuals = _method(monolith, "private void startCurrentLastSealVisuals(")
    ribbons = _method(monolith, "private void publishLastSealEnvironment(")
    for token in FORBIDDEN_FUNCTIONAL_PORTAL_TOKENS:
        assert token not in visuals, f"Last Seal visuals must not use {token}"
        assert token not in ribbons, f"Last Seal fissures must not use {token}"


def test_the_fissure_depth_uses_only_the_vanilla_visual_material():
    """"§13.1 exception: the star-depth surface is a render type, never a block."""
    visuals = (CLIENT / "SignedSpellVisuals.java").read_text("utf-8")
    mesh = (CLIENT / "LastSealWorldMesh.java").read_text("utf-8")
    floor = _method(visuals, "void render(LevelRenderContext")
    assert '"seal_fissure_cavity"' in floor
    assert "RenderTypes.endPortal()" in floor, (
        "the cavity floor must use the vanilla End-portal star-depth render type"
    )
    assert "drawCavityFloor(" in floor
    # Presentation only: the cavity floor writes vertices, never blocks or effects.
    cavity = _method(mesh, "static int drawCavityFloor(")
    for forbidden in ("setBlock", "setType", "damage(", "teleport(", "createExplosion",
                      "addPotionEffect", "setCollidable"):
        assert forbidden not in cavity, f"the cavity floor must not call {forbidden}"
    # No functional portal block anywhere in the client scene mesh either.
    for token in ("Material.END_PORTAL", "END_GATEWAY", "REVERSE_PORTAL"):
        assert token not in mesh, f"the client scene must not place {token}"


def test_the_scene_is_a_bounded_display_fallback():
    source = COMPOSER.read_text("utf-8")
    assert "BlockDisplay" in source, "the scene needs real 3D masses"
    assert "setPersistent(false)" in source, (
        "a scene display must never survive a restart as an orphan"
    )
    assert "nextFallbackTick = now + 40" in source
    assert "if (entry.getValue() != null && entry.getValue().isValid()) continue;" in source
    assert "index += 3" in _method(source, "private void addBatches(")
    # Presentation only: no damage, collision, teleport or status.
    for forbidden in ("damage(", "setHealth", "createExplosion", "teleport(",
                      "addPotionEffect", "setCollidable", "setInvulnerable"):
        assert forbidden not in source, f"the composer must not call {forbidden}"
    assert "LastSealSceneCompositionPolicy.Scene scene" in source
    assert "LastSealSceneCompositionPolicy.compose(" in REVEAL.read_text("utf-8")
    assert "public static final int MAX_DISPLAYS" in POLICY.read_text("utf-8")


def test_every_exit_path_cleans_the_scene_up():
    monolith = MONOLITH.read_text("utf-8")
    reveal = REVEAL.read_text("utf-8")
    teardown = _method(monolith, "private void retireLastSealEnvironment(")
    assert "spellCasts.cancel(" in teardown and "lastSealArena.stopEnvironment();" in teardown
    assert "environment.stop();" in _method(reveal, "public void stopEnvironment(")
    restoration = _method(monolith, "private boolean restoreLastSealArena(")
    assert restoration.index("retireLastSealEnvironment();") < restoration.index("lastSealArena.restore();")
    assert "restoreLastSealArena();" in _method(monolith, "public void onDisable(")
    assert "restoreLastSealArena();" in _method(monolith, "private boolean tickLastSealArenaReveal(")


def test_the_reveal_draws_branching_fissures_from_the_policy():
    reveal = REVEAL.read_text("utf-8")
    method = _method(reveal, "private void renderOpenFissures(")
    assert "LastSealSceneCompositionPolicy" in reveal, (
        "the reveal must reuse the authored fissure composition"
    )
    assert "environment.start(floor, fissureScene()," in reveal
    composer = COMPOSER.read_text("utf-8")
    assert "scene.fissures()" in composer and "seal_fracture_" in composer
    assert "fractures >= 3" in composer
    assert "!environmentStarted" in _method(reveal, "boolean takeAscension(")
    assert "ELECTRIC_SPARK" in method and "DUST" in method, (
        "fissures must read as broken glowing openings"
    )
    for forbidden in ("damage(", "teleport(", "createExplosion"):
        assert forbidden not in method, f"the reveal fissures must not call {forbidden}"


def test_the_policy_stays_a_bounded_pure_domain_class():
    policy = POLICY.read_text("utf-8")
    for forbidden in ("org.bukkit", "import org.", "Bukkit.", "Particle."):
        assert forbidden not in policy, f"the policy must stay Bukkit-free: {forbidden}"
    assert "MIN_FISSURES = 5" in policy and "MAX_FISSURES = 7" in policy
    assert "MIN_PLATES = 4" in policy and "MAX_PLATES = 6" in policy
    assert "MIN_DEBRIS = 20" in policy and "MAX_DEBRIS = 35" in policy
    assert "MAX_DISPLAYS" in policy


def test_the_authored_masses_read_at_arena_scale():
    """2026-12-05: the scene must fill the 69-block arena, not hug the Core.

    The authored counts stay inside their V7 bands; only the scale, the lift
    and the outward distribution are pinned, so the staging can be tuned
    without silently collapsing back into a small central cluster.
    """
    composer = COMPOSER.read_text("utf-8")
    policy = POLICY.read_text("utf-8")
    assert "Math.clamp(9D + plate.width() * 2.05D, 13D, 22D)" in composer
    assert "Math.clamp(10D + fragment.scale() * 2.45D, 13D, 19D)" in composer
    assert "18.5D + plate.height()" in composer
    assert "18D + fragment.height()" in composer
    assert "fragment.distance()" in composer, (
        "the broken seal ring must follow the authored outward distance"
    )
    assert "0.050D + random.nextDouble() * 0.050D" in policy
    assert "0.45D + random.nextDouble() * 0.90D" in policy
    assert "1.0D + random.nextDouble() * 2.4D" in policy


def _method(source: str, signature: str) -> str:
    start = source.index(signature)
    depth = 0
    for index in range(start, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return source[start : index + 1]
    raise AssertionError(f"unterminated method: {signature}")
