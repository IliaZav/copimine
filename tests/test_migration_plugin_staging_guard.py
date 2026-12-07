"""V7-86 / audit A10: an empty jar tree must not satisfy the pinned digest.

``BuildMigrationPlugins.ps1`` deleted ``build/minecraft-26.3/plugins`` on every
run. When that Gradle build was skipped or failed quietly, the empty output
directory still held a valid-looking path with no jars in it and the later
digest check either crashed with a missing-file error or, worse, was skipped.
The upstream failure of CI run 47702363059 showed what that costs: the End
Event candidate was reported missing from the pinned staging step after a build
step that never produced any jar at all.

These probes pin the guard: every pinned first-party candidate must exist as a
regular, non-empty file before its digest is compared, and the End Event gate
must run after that check.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / 'scripts/minecraft/BuildMigrationPlugins.ps1'
PREPARE = ROOT / 'scripts/minecraft/PrepareMigrationCandidates.ps1'


def test_the_plugin_build_verifies_every_pinned_jar_after_gradle():
    text = BUILD.read_text(encoding='utf-8')
    gradle_at = text.index('org.gradle.launcher.GradleMain')
    assert 'throw' in text[gradle_at:gradle_at + 2000], 'a failed Gradle build must stop the staging'
    # The verification must count real files against the lock, not trust the
    # directory that was recreated for Gradle. Gradle's own build directory is
    # resolved from a parent, so a fresh or re-linked child directory cannot
    # make a fully built tree look empty.
    tail = text[gradle_at:]
    assert '$requiredCandidates' in tail, 'the expected jar count must come from the lock'
    assert '-Recurse -Filter' in tail, 'every candidate jar must be found as a file'
    assert '-lt $requiredCandidates' in tail, 'a short staging tree must be an error'
    assert '.Length -le 0' in tail, 'an empty jar must be rejected before its digest is trusted'
    assert '-Filter \'*-26.3.jar\' -File)\n' not in tail, (
        'the stale single-directory listing is the read that returned nothing')


def test_the_end_event_candidate_is_reproduced_before_it_is_hashed():
    text = PREPARE.read_text(encoding='utf-8')
    build_at = text.index("'BuildMigrationPlugins.ps1'")
    candidate_at = text.index('$endEventCandidate')
    assert build_at < candidate_at, 'the End Event jar must be built before it is hashed'
    guard = text[candidate_at:candidate_at + 800]
    assert 'Test-Path -LiteralPath $endEventCandidate' in guard
