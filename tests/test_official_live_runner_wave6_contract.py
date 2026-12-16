"""Regression contracts for the current V7 official multi-player live runner."""

from __future__ import annotations

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
RUNNER = ROOT / "tests" / "RunEndRiftOfficialTwoPlayerLive.ps1"
BOUNDARY_RUNNER = ROOT / "tests" / "RunEndRiftWave6Wave7BoundariesLive.ps1"


def test_official_runner_targets_current_branch_and_runtime() -> None:
    source = RUNNER.read_text(encoding="utf-8")

    assert "deepseek/end-rift-v7-full-rework" in source
    assert "end-rift-server-26.3" in source
    assert "Join-Path $runtimeRoot 'end-rift-server'" not in source
    assert "Assert-EndRiftLocalRuntimePath" in source
    assert "127.0.0.1" in source


def test_official_runner_drives_rift_ram_siege_instead_of_retired_ritual_sphere() -> None:
    source = RUNNER.read_text(encoding="utf-8")

    assert "RIFT_RAM_AWAKENING|END_RIFT_RAM_ARMOR[0-9]" in source
    assert "Wait-WaveComplete -Wave 6 -Core $core -Seconds 1800" in source
    assert "wave=6 objective=RIFT_RAM" in source
    assert "Wait-Log -AfterOffset $ritualOffset -Pattern 'WAVE6_RITUAL_SPHERE_READY" not in source
    assert "WAVE6_RITUAL_PRISONER_CAPTURED[^\\r\\n]*player=" not in source
    assert "Get-RitualScalingProfile" not in source


def test_official_runner_uses_named_wave7_route_and_four_guardian_phases() -> None:
    source = RUNNER.read_text(encoding="utf-8")

    assert "END_RIFT_NAMED_WAVE7_TRIALS_READY.*route=\\[WARDEN, PERSONAL_ECHO, MOBILE_MARKSMAN, RIFT_ARCHMAGE\\]" in source
    assert "END_RIFT_WAVE7_STAGE_ADVANCED" in source
    assert "objective=NAMED_SEQUENTIAL_TRIALS" in source
    assert "@('RIFT', 'OVERLOAD', 'LAST_SEAL')" in source
    assert "stages=AWAKENING,RIFT,OVERLOAD,LAST_SEAL" in source
    assert "'HUNT'" not in source
    assert "'RAGE'" not in source
    assert "END_RIFT_WAVE7_SEQUENTIAL = '1'" in source


def test_official_runner_keeps_probe_bots_online_through_late_wave_waits() -> None:
    source = RUNNER.read_text(encoding="utf-8")

    assert "[int]$BotDurationSeconds = 3600" in source
    assert "Wait-WaveComplete -Wave 6 -Core $core -Seconds 1800" in source
    assert "Wait-WaveComplete -Wave 7 -Core $core -Seconds 1800" in source


def test_four_player_wave6_wave7_boundary_runner_uses_current_runtime_guards() -> None:
    source = BOUNDARY_RUNNER.read_text(encoding="utf-8")

    assert "end-rift-server-26.3" in source
    assert "deepseek/end-rift-v7-full-rework" in source
    assert "Assert-EndRiftLocalServerBind" in source
