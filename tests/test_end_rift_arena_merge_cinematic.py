"""Validate the authored geometry and the mobile finale's physical reveal ownership."""
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"
SRC = ROOT / "copimine-end-event/src/me/copimine/endevent"
POLICY = DOMAIN / "ArenaMergeCinematicPolicy.java"
GEOMETRY = DOMAIN / "BossImpactGeometryPolicy.java"
RUNTIME = SRC / "CopiMineEndEvent.java"

PURE_SOURCES = [
    DOMAIN / "BossAnimationId.java",
    DOMAIN / "BossVisualCuePolicy.java",
    POLICY,
    GEOMETRY,
]


def _constant(source: str, name: str) -> int:
    match = re.search(rf"static final long {name} = ([0-9_]+)L;", source)
    assert match, f"missing production constant {name}"
    return int(match.group(1).replace("_", ""))


def _run_probe(tmp_path):
    for source in PURE_SOURCES:
        assert source.is_file(), f"missing production source {source}"
    probe = tmp_path / "ArenaMergeProbe.java"
    probe.write_text(
        "import java.util.*;\n"
        "import me.copimine.endevent.domain.*;\n"
        "public class ArenaMergeProbe {\n"
        "  static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }\n"
        "  public static void main(String[] args) {\n"
        "    var beats = ArenaMergeCinematicPolicy.beats();\n"
        "    require(beats.size() == 5, \"the merge scene must stage exactly five shots\");\n"
        "    long cursor = 0L;\n"
        "    Set<String> signatures = new HashSet<>();\n"
        "    Set<String> sounds = new HashSet<>();\n"
        "    Set<Integer> colours = new HashSet<>();\n"
        "    for (int i = 0; i < beats.size(); i++) {\n"
        "      var beat = beats.get(i);\n"
        "      require(beat.shot() == ArenaMergeCinematicPolicy.Shot.values()[i], \"shot order drift\");\n"
        "      require(beat.startMillis() == cursor, \"shots must be contiguous\");\n"
        "      cursor = beat.endMillis();\n"
        "      require(signatures.add(beat.signature()), \"duplicate merge signature\");\n"
        "      require(sounds.add(beat.soundKey()), \"duplicate merge sound\");\n"
        "      require(colours.add(beat.rgb()), \"duplicate merge colour\");\n"
        "      require(!beat.title().isBlank() && !beat.subtitle().isBlank(), \"banner text missing\");\n"
        "      require(beat.progress(beat.startMillis()) == 0.0D, \"shot progress must start at 0\");\n"
        "      require(beat.progress(beat.endMillis()) == 1.0D, \"shot progress must clamp at 1\");\n"
        "    }\n"
        "    require(cursor == ArenaMergeCinematicPolicy.totalMillis(), \"scene must close on its own timeline\");\n"
        "    require(ArenaMergeCinematicPolicy.totalMillis() >= 12_000L\n"
        "        && ArenaMergeCinematicPolicy.totalMillis() <= 16_000L, \"scene must stay in the 12-16 s window\");\n"
        "    require(ArenaMergeCinematicPolicy.revealCommitMillis() == 2_000L, \"reveal commits at wall collapse\");\n"
        "    require(ArenaMergeCinematicPolicy.ascensionMillis() == 8_000L, \"ascension starts at shot 4\");\n"
        "    require(ArenaMergeCinematicPolicy.sealIgniteMillis() == 12_000L, \"seal ignites at shot 5\");\n"
        "    require(!ArenaMergeCinematicPolicy.mayCommitReveal(1_999L), \"reveal too early\");\n"
        "    require(ArenaMergeCinematicPolicy.mayCommitReveal(2_000L), \"reveal must commit at the boundary\");\n"
        "    require(!ArenaMergeCinematicPolicy.mayCommitReveal(16_000L), \"reveal after the scene is over\");\n"
        "    require(ArenaMergeCinematicPolicy.beatAt(0L).shot() == ArenaMergeCinematicPolicy.Shot.BOSS_FRACTURE, \"beat 0\");\n"
        "    require(ArenaMergeCinematicPolicy.beatAt(1_999L).shot() == ArenaMergeCinematicPolicy.Shot.BOSS_FRACTURE, \"beat 0 end\");\n"
        "    require(ArenaMergeCinematicPolicy.beatAt(2_000L).shot() == ArenaMergeCinematicPolicy.Shot.WALL_COLLAPSE, \"beat 1\");\n"
        "    require(ArenaMergeCinematicPolicy.beatAt(15_999L).shot() == ArenaMergeCinematicPolicy.Shot.LAST_SEAL_IGNITES, \"beat 4\");\n"
        "    require(ArenaMergeCinematicPolicy.completed(16_000L), \"scene must report completion\");\n"
        "    require(!ArenaMergeCinematicPolicy.grantsInvulnerability(), \"the scene must never shield the boss\");\n"
        "    for (var beat : beats) {\n"
        "      var points = BossImpactGeometryPolicy.arenaMerge(beat.signature(), 12.0D, 0.5D);\n"
        "      require(!points.isEmpty(), \"shot draws no geometry: \" + beat.signature());\n"
        "      for (var point : points) {\n"
        "        require(Double.isFinite(point.x()) && Double.isFinite(point.y()) && Double.isFinite(point.z()),\n"
        "            \"non-finite point in \" + beat.signature());\n"
        "      }\n"
        "    }\n"
        "    require(BossImpactGeometryPolicy.arenaMerge(\"merge-unknown\", 12.0D, 0.5D).isEmpty(),\n"
        "        \"an unknown merge signature must draw nothing, not a generic ring\");\n"
        "    System.out.println(\"PASS arena merge scene is a directed 12-16 s five-shot rig\");\n"
        "  }\n"
        "}\n",
        encoding="utf-8",
    )
    compiled = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(tmp_path), *[str(s) for s in PURE_SOURCES], str(probe)],
        capture_output=True, text=True)
    assert compiled.returncode == 0, compiled.stdout + compiled.stderr
    run = subprocess.run(
        ["java", "-cp", str(tmp_path), "ArenaMergeProbe"],
        capture_output=True, text=True)
    assert run.returncode == 0, run.stdout + run.stderr
    return run.stdout


def test_legacy_merge_effects_keep_distinct_bounded_geometry(tmp_path):
    output = _run_probe(tmp_path)
    assert "PASS" in output


def test_runtime_owns_one_physical_reveal_bound_to_the_approved_site():
    runtime = RUNTIME.read_text(encoding="utf-8")
    begin = runtime.index("private void startArenaMergeScene(")
    entry = runtime[begin:runtime.index("private void blockOfficialLastSeal(", begin)]
    assert "mobileLastSeal.owns(generation, boss.getUniqueId())" in entry
    assert "startLastSealArenaReveal(boss, allowsDisposableLastSealReveal(boss))" in entry
    assert "isOfficialBoss(boss) && !saveStateSync()" in entry
    assert entry.index("restoreLastSealArena()") < entry.index('"reveal-checkpoint-failed"')

    begin = runtime.index("private boolean startLastSealArenaReveal(")
    reveal = runtime[begin:runtime.index("private long lastSealScenePublishTick", begin)]
    assert reveal.index("lastSealArena.previewBound(") < reveal.index("lastSealArena.begin(")
    assert reveal.index("envelope.planDigest().equals(site.digest())") < reveal.index("lastSealArena.begin(")
    assert "new MobileLastSeal(generation, boss.getUniqueId(), eventTickCounter)" in reveal
    assert "pendingMobileLastSealResume.owns(generation, boss.getUniqueId())" in reveal
