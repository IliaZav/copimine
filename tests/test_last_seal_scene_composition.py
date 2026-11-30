"""Master V7 §22.7.2-§22.7.4: the Last Seal collision-of-worlds scene.

The final phase must read as a physically broken seal and two colliding
dimensions - not a portal room and not five particle clusters. The pure
composition is proven by `LastSealSceneCompositionPolicyTest`; this probe covers
what a pure test cannot see: the production sources must contain no portal
construction of any kind in the Last Seal scene, the server fallback must be a
bounded BlockDisplay scene with no damage/teleport/collision, and every cancel
path must call the composer's cleanup.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent"
MONOLITH = SRC / "CopiMineEndEvent.java"
REVEAL = SRC / "LastSealArenaReveal.java"
COMPOSER = SRC / "LastSealSceneComposer.java"
POLICY = SRC / "domain" / "LastSealSceneCompositionPolicy.java"

# Every token that would create, imitate or summon a portal. The owner decision
# is explicit: no portal of any kind, decorative ones included.
FORBIDDEN_PORTAL_TOKENS = (
    "REVERSE_PORTAL",
    "END_PORTAL",
    "NETHER_PORTAL",
    "END_GATEWAY",
    "PORTAL_FRAME",
    "TELEPORT",
)


def test_the_last_seal_sources_contain_no_portal_constructs():
    for path in (REVEAL, COMPOSER, POLICY):
        source = path.read_text("utf-8")
        for token in FORBIDDEN_PORTAL_TOKENS:
            assert token not in source, (
                f"{path.name} must not contain portal construct {token}"
            )
    monolith = MONOLITH.read_text("utf-8")
    visuals = _method(monolith, "private void startCurrentLastSealVisuals(")
    ribbons = _method(monolith, "private void publishLastSealEnvironment(")
    for token in FORBIDDEN_PORTAL_TOKENS:
        assert token not in visuals, f"Last Seal visuals must not use {token}"
        assert token not in ribbons, f"Last Seal fissures must not use {token}"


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
