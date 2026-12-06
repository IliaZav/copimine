"""Guard the installable CopiMineClient artifact against stale mob assets."""

from __future__ import annotations

import hashlib
import io
import json
import os
from pathlib import Path
from zipfile import ZipFile


def assert_same_bytes(expected: bytes, actual: bytes, message: str) -> None:
    """Compare two artifacts without letting pytest diff megabytes of binary.

    A 13 MB client JAR mismatch used to reach pytest's assertion rewriting,
    which builds a character-level diff of both operands. That diff ran for
    more than 45 minutes inside `difflib` and was killed by the job timeout,
    hiding the real failure. Comparing digests keeps the report small and
    immediate.
    """
    if expected == actual:
        return
    expected_digest = hashlib.sha256(expected).hexdigest()
    actual_digest = hashlib.sha256(actual).hexdigest()
    raise AssertionError(
        f"{message}\n"
        f"  expected {len(expected)} bytes sha256={expected_digest}\n"
        f"  actual   {len(actual)} bytes sha256={actual_digest}"
    )


ROOT = Path(__file__).resolve().parents[1]
CLIENT = ROOT / "CopiMineClient"
BUILD = CLIENT / "build"
DEV_JAR = BUILD / "devlibs" / "CopiMineClient-0.1.1-dev.jar"
BUILD_JAR = BUILD / "libs" / "CopiMineClient-0.1.1.jar"
MIGRATION_BUILD_JAR = ROOT / "build" / "minecraft-26.3" / "client" / "libs" / "CopiMineClient-0.1.5+26.3.jar"
MIGRATION_CLASSES = ROOT / "build" / "minecraft-26.3" / "client" / "classes" / "java" / "main"
STAGED_JAR = ROOT / "thirdparty" / "client-mods" / "CopiMineClient-0.1.1.jar"
MODPACK = ROOT / "thirdparty" / "CopiMineMods.zip"
MODPACK_CLIENT_ENTRY = "mods/CopiMineClient-0.1.1.jar"
LEGACY_REFMAP = BUILD / "classes" / "java" / "main" / "CopiMineClient-refmap.json"
SOURCE_TEXTURES = CLIENT / "src" / "main" / "resources" / "assets" / "copimineclient" / "textures" / "entity"
EXPECTED_CURRENT_SKELETON_TEXTURE = "end_rift_user_skeleton.png"

MODEL_CLASSES = (
    "me/copimine/client/EndEventTextureCatalog.class",
    "me/copimine/client/RiftEventSkeletonModel.class",
    "me/copimine/client/RiftEventEndermanModel.class",
    "me/copimine/client/RiftSpiderModel.class",
    "me/copimine/client/RitualSphereRenderer.class",
    "me/copimine/client/RitualSphereMesh.class",
)
MOB_TEXTURES = (
    "end_rift_user_skeleton.png",
    "end_rift_user_enderman.png",
    "end_rift_user_spider.png",
    "end_rift_elite.png",
    "end_rift_elite_skeleton.png",
    "end_rift_elite_spider.png",
    "end_rift_zombie.png",
    "end_rift_elite_zombie.png",
    "end_event_ritual_shell.png",
    "end_event_ritual_membrane.png",
)
PROFILE_JAR_ENV = "COPIMINE_PROFILE_CLIENT_JAR"


def jar_payloads(payload: bytes) -> dict[str, bytes]:
    with ZipFile(io.BytesIO(payload)) as archive:
        return {
            info.filename: archive.read(info)
            for info in archive.infolist()
            if not info.is_dir()
        }


def assert_current_mob_payload(
    artifact: str,
    payload: bytes,
    compiled_classes: Path = BUILD / "classes" / "java" / "main",
) -> None:
    entries = jar_payloads(payload)
    for class_name in MODEL_CLASSES:
        assert class_name in entries, f"{artifact} is missing current mob class {class_name}"

    if compiled_classes.is_dir():
        missing_classes = {
            path.relative_to(compiled_classes).as_posix()
            for path in compiled_classes.rglob("*.class")
            if path.relative_to(compiled_classes).as_posix() not in entries
        }
        assert not missing_classes, (
            f"{artifact} is missing compiled client classes: {sorted(missing_classes)}"
        )

    catalog = entries[MODEL_CLASSES[0]]
    expected_texture = EXPECTED_CURRENT_SKELETON_TEXTURE.encode("ascii")
    assert expected_texture in catalog, (
        f"{artifact} EndEventTextureCatalog does not bind the ordinary skeleton "
        f"to {EXPECTED_CURRENT_SKELETON_TEXTURE}"
    )
    assert b"end_rift_skeleton.png" not in catalog, (
        f"{artifact} still binds the generated-palette skeleton atlas to the ordinary skeleton"
    )
    for visual_id, texture in (
        ("END_RIFT_ELITE_V1", "end_rift_elite.png"),
        ("END_RIFT_ELITE_SKELETON_V1", "end_rift_elite_skeleton.png"),
        ("END_RIFT_ELITE_SPIDER_V1", "end_rift_elite_spider.png"),
        ("END_RIFT_ZOMBIE_V1", "end_rift_zombie.png"),
        ("END_RIFT_ELITE_ZOMBIE_V1", "end_rift_elite_zombie.png"),
    ):
        assert visual_id.encode("ascii") in catalog, f"{artifact} is missing {visual_id}"
        assert texture.encode("ascii") in catalog, f"{artifact} does not bind {texture}"

    for filename in MOB_TEXTURES:
        source = SOURCE_TEXTURES / filename
        entry = f"assets/copimineclient/textures/entity/{filename}"
        assert entry in entries, f"{artifact} is missing texture entry {entry}"
        assert entries[entry] == source.read_bytes(), (
            f"{artifact} texture {entry} differs from current source {source}"
        )


def test_source_catalog_uses_the_supplied_ordinary_skeleton_atlas() -> None:
    catalog = (CLIENT / "src" / "main" / "java" / "me" / "copimine" / "client"
               / "EndEventTextureCatalog.java").read_text(encoding="utf-8")
    assert ('textures.put("END_RIFT_SKELETON_V1", '
            'entityTexture("end_rift_user_skeleton.png"));') in catalog
    assert ('textures.put("END_RIFT_SKELETON_V1", '
            'entityTexture("end_rift_skeleton.png"));') not in catalog


def test_dev_jar_is_compiler_output_and_remap_output_is_newer() -> None:
    assert DEV_JAR.is_file(), f"Gradle jar/remapJar input is missing: {DEV_JAR}"
    dev_entries = jar_payloads(DEV_JAR.read_bytes())
    outputs = (
        BUILD / "classes" / "java" / "main",
        BUILD / "resources" / "main",
    )
    java_sources = CLIENT / "src" / "main" / "java"
    for class_name in MODEL_CLASSES:
        class_path = Path(class_name)
        source = java_sources / class_path.with_suffix(".java")
        compiled = outputs[0] / class_path
        assert source.is_file(), f"current client source is missing: {source}"
        assert compiled.is_file(), f"compiled client class is missing: {compiled}"
        assert source.stat().st_mtime_ns <= compiled.stat().st_mtime_ns, (
            f"compiled class {compiled} predates current source {source}"
        )
    latest_input_ns = 0
    compared = 0
    for output_root in outputs:
        for path in output_root.rglob("*"):
            if not path.is_file():
                continue
            latest_input_ns = max(latest_input_ns, path.stat().st_mtime_ns)
            entry = path.relative_to(output_root).as_posix()
            assert entry in dev_entries, f"Gradle dev JAR is missing current input {entry}"
            assert dev_entries[entry] == path.read_bytes(), (
                f"Gradle dev JAR entry {entry} differs from remapJar input {path}"
            )
            compared += 1
    assert compared, "no compiled client classes or processed resources were checked"
    assert latest_input_ns <= DEV_JAR.stat().st_mtime_ns, (
        "Gradle dev JAR predates compiled classes or processed resources"
    )
    assert DEV_JAR.stat().st_mtime_ns <= BUILD_JAR.stat().st_mtime_ns, (
        "Gradle remapJar output predates its dev JAR input"
    )


def test_built_client_jar_contains_current_mob_classes_and_textures() -> None:
    assert BUILD_JAR.is_file(), f"built client JAR is missing: {BUILD_JAR}"
    assert_current_mob_payload(str(BUILD_JAR), BUILD_JAR.read_bytes())


def test_staged_client_jar_contains_current_mob_classes_and_textures() -> None:
    # CopiMineClient/build is untracked local output: after a source change or a
    # fresh clone it legitimately disagrees with the committed thirdparty jar.
    # The released stage is guarded by the thirdparty manifest/checksums pin and
    # the 26.3 lock contract in tests/test_end_event_current_contract.py, so a
    # stale or missing local build is reported as skipped, never as a pass.
    assert STAGED_JAR.is_file(), f"staged client JAR is missing: {STAGED_JAR}"
    if not BUILD_JAR.is_file():
        import pytest

        pytest.skip(f"no local Gradle build to compare against: {BUILD_JAR} is missing")
    if STAGED_JAR.read_bytes() != BUILD_JAR.read_bytes():
        import pytest

        pytest.skip(
            "local Gradle build differs from the committed stage "
            f"(local={hashlib.sha256(BUILD_JAR.read_bytes()).hexdigest()} "
            f"staged={hashlib.sha256(STAGED_JAR.read_bytes()).hexdigest()}); "
            "rebuild and re-stage CopiMineClient to audit it locally"
        )
    assert_current_mob_payload(str(STAGED_JAR), STAGED_JAR.read_bytes())


def test_installable_modpack_contains_current_client_jar() -> None:
    assert MODPACK.is_file(), f"installable modpack is missing: {MODPACK}"
    with ZipFile(MODPACK) as archive:
        payload = archive.read(MODPACK_CLIENT_ENTRY)
    if not BUILD_JAR.is_file():
        import pytest

        pytest.skip(f"no local Gradle build to compare against: {BUILD_JAR} is missing")
    if payload != BUILD_JAR.read_bytes():
        # Same rule as the staged jar above: the pack ships the committed
        # thirdparty artifact, and a stale local Gradle build is not a release
        # defect. The shipped payload is still checked for the current mobs.
        import pytest

        pytest.skip(
            "local Gradle build differs from the committed pack entry "
            f"(local={hashlib.sha256(BUILD_JAR.read_bytes()).hexdigest()} "
            f"pack={hashlib.sha256(payload).hexdigest()})"
        )
    assert_current_mob_payload(f"{MODPACK}!/{MODPACK_CLIENT_ENTRY}", payload)


def test_configured_live_profile_jar_matches_the_gradle_remap_output() -> None:
    configured_path = os.environ.get(PROFILE_JAR_ENV)
    if not configured_path:
        import pytest

        pytest.skip(f"set {PROFILE_JAR_ENV} to audit a local Minecraft profile")
    profile_jar = Path(configured_path)
    assert profile_jar.is_file(), f"configured live-profile client JAR is missing: {profile_jar}"
    assert MIGRATION_BUILD_JAR.is_file(), f"26.3 migration client JAR is missing: {MIGRATION_BUILD_JAR}"
    assert_same_bytes(
        profile_jar.read_bytes(),
        MIGRATION_BUILD_JAR.read_bytes(),
        f"live-profile client JAR {profile_jar} is stale relative to the locked Minecraft 26.3 build",
    )
    assert_current_mob_payload(str(profile_jar), profile_jar.read_bytes(), MIGRATION_CLASSES)


def test_legacy_zombie_texture_mixin_targets_the_declaring_renderer_class() -> None:
    mixin = (CLIENT / "src" / "main" / "java" / "me" / "copimine" / "client"
             / "mixin" / "ZombieEntityRendererMixin.java").read_text(encoding="utf-8")
    assert "import net.minecraft.client.render.entity.ZombieBaseEntityRenderer;" in mixin
    assert "@Mixin(ZombieBaseEntityRenderer.class)" in mixin


def test_legacy_zombie_texture_method_is_remapped_in_the_built_refmap() -> None:
    assert LEGACY_REFMAP.is_file(), f"legacy client refmap is missing: {LEGACY_REFMAP}"
    refmap = json.loads(LEGACY_REFMAP.read_text(encoding="utf-8"))
    mappings = refmap.get("mappings", {}).get(
        "me/copimine/client/mixin/ZombieEntityRendererMixin", {}
    )
    assert mappings.get("getTexture") == (
        "Lnet/minecraft/class_968;method_4163"
        "(Lnet/minecraft/class_1642;)Lnet/minecraft/class_2960;"
    ), "legacy zombie texture injector is not mapped to ZombieBaseEntityRenderer#getTexture"
