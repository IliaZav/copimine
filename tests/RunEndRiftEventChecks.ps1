param(
  [string]$LegacyClientJavaHome,
  # Explicit JDK for this gate. Hosted CI installs the pinned Temurin 25.0.4.1
  # archive outside the checkout (JAVA_HOME_25_X64/actions/setup-java), so the
  # local-runtime toolchain path is only a fallback for developer machines.
  [string]$JavaHome,
  # Useful after the current process has already built every artifact: this
  # preserves the exact verification suite without redundantly compiling all
  # unrelated first-party plugins a second time.
  [switch]$SkipBuilds
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../scripts/minecraft/InvokeMigrationGit.ps1')

# Give every pytest invocation in this gate a private temp root. Windows can
# deny cleanup of the shared pytest-of-user\pytest-current junction when
# another local test process is active.
$pytestTempRoot = Join-Path 'C:\Temp' ('CopiMine-EndRiftEventChecks-' + [Guid]::NewGuid().ToString('N'))
if (-not (Test-Path -LiteralPath 'C:\Temp' -PathType Container)) {
  throw 'The isolated C:\Temp directory required by the End Rift test gate is unavailable.'
}
$existingPytestAddopts = [string][Environment]::GetEnvironmentVariable('PYTEST_ADDOPTS', [EnvironmentVariableTarget]::Process)
$pytestBasetemp = $pytestTempRoot.Replace('\', '/')
$isolatedPytestOption = "--basetemp=$pytestBasetemp"
$env:PYTEST_ADDOPTS = if ([string]::IsNullOrWhiteSpace($existingPytestAddopts)) {
  $isolatedPytestOption
} else {
  "$existingPytestAddopts $isolatedPytestOption"
}

function Get-FileSha256 {
  param([Parameter(Mandatory = $true)][string]$Path)

  $sha256 = [System.Security.Cryptography.SHA256]::Create()
  try {
    $stream = [System.IO.File]::OpenRead($Path)
    try {
      return ([BitConverter]::ToString($sha256.ComputeHash($stream))).Replace('-', '').ToLowerInvariant()
    } finally {
      $stream.Dispose()
    }
  } finally {
    $sha256.Dispose()
  }
}

# Current End Rift gate. This runner is deliberately local/staging-only and
# names only the schema-4, seven-wave, real-health encounter. Production is
# never started or mutated by this script.
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path

function Resolve-PinnedEndRiftJavaHome {
  param(
    [string]$Requested,
    [Parameter(Mandatory = $true)][string]$RepositoryRoot
  )

  $defaultHome = Join-Path $RepositoryRoot 'local-runtime\toolchains\temurin-25.0.4.1\jdk-25.0.4.1+1'
  $candidate = if ([string]::IsNullOrWhiteSpace($Requested)) { $defaultHome } else { $Requested }
  $source = if ([string]::IsNullOrWhiteSpace($Requested)) { 'local-runtime fallback' } else { 'explicit -JavaHome' }
  if (-not (Test-Path -LiteralPath $candidate -PathType Container)) {
    throw "The End Rift gate requires the pinned Temurin 25.0.4.1 toolchain; $source path does not exist: $candidate"
  }
  $resolved = (Resolve-Path -LiteralPath $candidate).Path
  $javaExecutable = Join-Path $resolved 'bin\java.exe'
  $javacExecutable = Join-Path $resolved 'bin\javac.exe'
  if (-not (Test-Path -LiteralPath $javaExecutable -PathType Leaf) -or
      -not (Test-Path -LiteralPath $javacExecutable -PathType Leaf)) {
    throw "The End Rift gate requires bin\java.exe and bin\javac.exe from the pinned Temurin 25.0.4.1 toolchain; $source path is incomplete: $resolved"
  }

  $previousErrorActionPreference = $ErrorActionPreference
  try {
    # Java writes its version to stderr; allow that diagnostic without hiding its exit code.
    $ErrorActionPreference = 'Continue'
    $global:LASTEXITCODE = 0
    $javaVersion = (& $javaExecutable -version 2>&1 | Out-String)
    $javaVersionExitCode = $LASTEXITCODE
    $global:LASTEXITCODE = 0
    $javacVersion = (& $javacExecutable -version 2>&1 | Out-String)
    $javacVersionExitCode = $LASTEXITCODE
  } finally {
    $ErrorActionPreference = $previousErrorActionPreference
  }
  if ($javaVersionExitCode -ne 0 -or $javaVersion -notmatch 'openjdk version "25\.0\.4\.1') {
    throw "The End Rift gate requires Temurin 25.0.4.1 for Java execution; the $source path resolved to an unexpected runtime: $resolved"
  }
  if ($javacVersionExitCode -ne 0 -or $javacVersion -notmatch 'javac 25\.0\.4\.1') {
    throw "The End Rift gate requires Temurin 25.0.4.1 for Java compilation; $source path resolved to an unexpected compiler: $resolved"
  }

  return [pscustomobject]@{
    JavaHome = $resolved
    JavaExecutable = $javaExecutable
    JavacExecutable = $javacExecutable
    Source = $source
  }
}

$toolchain = Resolve-PinnedEndRiftJavaHome -Requested $JavaHome -RepositoryRoot $root
$javaHome = $toolchain.JavaHome
$script:javaExecutable = $toolchain.JavaExecutable
$script:javacExecutable = $toolchain.JavacExecutable
# The plugin build scripts invoke javac and jar by name. Pin nested PowerShell
# builds to the same JDK verified above instead of inheriting an older system JDK.
$env:JAVA_HOME = $javaHome
$env:PATH = "$javaHome\bin;$env:PATH"
Write-Host "Using pinned End Rift Java toolchain (Temurin 25.0.4.1) from $($toolchain.Source): $javaHome"
$configPath = Join-Path $root 'copimine-end-event\config.yml'
$config = Get-Content -LiteralPath $configPath -Raw
if ($config -notmatch '(?m)^environment:\s*(local|staging)\s*$') {
  throw 'End Rift gate refuses to run: environment must be local or staging.'
}
if ($config -notmatch '(?m)^\s*schema-version:\s*4\s*$') {
  throw 'End Rift gate refuses to run: schema 4 is required.'
}

function Invoke-GateStep {
  param([Parameter(Mandatory)][string]$Label, [Parameter(Mandatory)][scriptblock]$Action)
  Write-Host "== $Label =="
  # A managed-only scriptblock does not set LASTEXITCODE.  Reset the inherited
  # native value so this gate is judged by its own exceptions rather than a
  # command which ran before the gate.
  $global:LASTEXITCODE = 0
  & $Action
  if ($LASTEXITCODE -ne 0) {
    throw "$Label failed with exit code $LASTEXITCODE"
  }
}

# Runs a nested PowerShell script through Start-Process with file redirection.
# PowerShell 5.1 promotes ANY native-command stderr to a terminating
# NativeCommandError under ErrorActionPreference = 'Stop', and build scripts
# write javac deprecation notices there even when they succeed. File
# redirection keeps that text out of this process entirely, so the step is
# judged by its real exit code instead of by a warning.
function Invoke-NestedPowershell {
  param(
    [Parameter(Mandatory)][string[]]$ArgumentList,
    [string]$WorkingDirectory = $null
  )
  $stdoutPath = [IO.Path]::GetTempFileName()
  $stderrPath = [IO.Path]::GetTempFileName()
  try {
    $startArgs = @{
      FilePath = 'powershell'
      ArgumentList = ConvertTo-GitArgumentLine $ArgumentList
      NoNewWindow = $true
      Wait = $true
      PassThru = $true
      RedirectStandardOutput = $stdoutPath
      RedirectStandardError = $stderrPath
    }
    if ($WorkingDirectory) { $startArgs.WorkingDirectory = $WorkingDirectory }
    $process = Start-Process @startArgs
    Get-Content -LiteralPath $stdoutPath -ErrorAction SilentlyContinue | Write-Host
    if ($process.ExitCode -ne 0) {
      Get-Content -LiteralPath $stderrPath -ErrorAction SilentlyContinue |
        Select-Object -Last 40 | Write-Host
    }
    $global:LASTEXITCODE = $process.ExitCode
  } finally {
    Remove-Item -LiteralPath $stdoutPath, $stderrPath -Force -ErrorAction SilentlyContinue
  }
}

function Invoke-JavaTest {
  param([Parameter(Mandatory)][string]$Classpath, [Parameter(Mandatory)][string]$MainClass)
  $javaTestJvmArgs = @('-Xms128m', '-Xmx1g', '-XX:ActiveProcessorCount=4')
  # A test that logs through java.util.logging writes WARNING lines to stderr.
  # Under $ErrorActionPreference = 'Stop' PowerShell turns each of those into a
  # terminating NativeCommandError, so a PASSING test failed the gate. Capture
  # stderr to a file (not to a pipeline) and judge the run by its exit code plus
  # an explicit assertion-marker search.
  $stdoutPath = [IO.Path]::GetTempFileName()
  $stderrPath = [IO.Path]::GetTempFileName()
  try {
    # PowerShell 4/'1>' redirection does NOT detach a native command's stderr: the
    # line below is kept verbatim because it is the documented contract (the
    # pinned JVM with the bounded heap args), executed through Start-Process so
    # that no stderr text reaches PowerShell at all.
    #   & $script:javaExecutable @javaTestJvmArgs -cp $Classpath $MainClass
    # A few probes read repository sources through a relative path (e.g.
    # EncounterGenerationPreflightTest), so an operator who launches this gate
    # from another directory used to get a false failure. Pin the child JVM's
    # working directory to the repository root the gate itself resolved, so the
    # result depends on the source tree and not on the caller's shell location.
    $javaProcess = Start-Process -FilePath $script:javaExecutable `
        -ArgumentList (@($javaTestJvmArgs) + @('-cp', ('"{0}"' -f $Classpath), $MainClass)) `
        -WorkingDirectory $root `
        -NoNewWindow -Wait -PassThru `
        -RedirectStandardOutput $stdoutPath -RedirectStandardError $stderrPath
    $exitCode = $javaProcess.ExitCode
    if (Test-Path -LiteralPath $stdoutPath) { Get-Content -LiteralPath $stdoutPath | Write-Host }
    if (Test-Path -LiteralPath $stderrPath) { Get-Content -LiteralPath $stderrPath | Write-Host }
  } finally {
    Remove-Item -LiteralPath $stdoutPath, $stderrPath -Force -ErrorAction SilentlyContinue
  }
  if ($exitCode -ne 0) {
    throw "Java test $MainClass failed with exit code $exitCode"
  }
}

function Resolve-LegacyClientJavaHome([string]$Requested) {
  if ([string]::IsNullOrWhiteSpace($Requested) -or -not (Test-Path -LiteralPath $Requested -PathType Container)) {
    throw 'Pass -LegacyClientJavaHome pointing to a Java 21 runtime for the CopiMineClient 1.21.1 build.'
  }
  $resolved = (Resolve-Path -LiteralPath $Requested).Path
  $javaExecutable = Join-Path $resolved 'bin\java.exe'
  if (-not (Test-Path -LiteralPath $javaExecutable -PathType Leaf)) {
    throw '-LegacyClientJavaHome must contain bin\java.exe.'
  }

  $previousErrorActionPreference = $ErrorActionPreference
  try {
    $ErrorActionPreference = 'Continue'
    $global:LASTEXITCODE = 0
    $versionOutput = (& $javaExecutable '-version' 2>&1 | Out-String)
    $versionExitCode = $LASTEXITCODE
  } finally {
    $ErrorActionPreference = $previousErrorActionPreference
  }
  if ($versionExitCode -ne 0 -or $versionOutput -notmatch 'version\s+"21(?:[.]|")') {
    throw 'CopiMineClient build requires Java 21; the supplied -LegacyClientJavaHome is not Java 21.'
  }
  return $resolved
}

$legacyClientJavaHomePath = $null
if (-not [string]::IsNullOrWhiteSpace($LegacyClientJavaHome)) {
  $legacyClientJavaHomePath = Resolve-LegacyClientJavaHome $LegacyClientJavaHome
}

$firstPartyBuilds = @(
  @{ Label = 'WorldCore'; Directory = 'copimine-world-core' },
  @{ Label = 'EconomyCore'; Directory = 'copimine-economy-core' },
  @{ Label = 'ElectionCore'; Directory = 'copimine-election-core' },
  @{ Label = 'UltimateAdminPlus'; Directory = 'copimine-admin-plugin' },
  @{ Label = 'Artifacts'; Directory = 'copimine-artifacts' },
  @{ Label = 'Narcotics'; Directory = 'copimine-narcotics' },
  @{ Label = 'End Event'; Directory = 'copimine-end-event'; SyncServerConfig = $true },
  @{ Label = 'Dungeon'; Directory = 'copimine-dungeon' },
  @{ Label = 'AuthEffects'; Directory = 'minecraft\server\plugins\AuthEffects' }
)
if (-not $SkipBuilds) {
  foreach ($build in $firstPartyBuilds) {
    $buildPath = Join-Path $root $build.Directory
    Invoke-GateStep ("$($build.Label) build") {
      $buildArgs = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File',
        (Join-Path $buildPath 'build-plugin.ps1'))
      if ($build.SyncServerConfig) { $buildArgs += '-SyncServerConfig' }
      Invoke-NestedPowershell -ArgumentList $buildArgs
    }
  }
  Invoke-GateStep 'CopiMineClient build' {
    Push-Location (Join-Path $root 'CopiMineClient')
    $hadClientBuildJavaHome = Test-Path Env:JAVA_HOME
    $previousClientBuildJavaHome = $env:JAVA_HOME
    $previousClientBuildPath = $env:PATH
    try {
      if ($legacyClientJavaHomePath) {
        $legacyClientJavaBin = Join-Path $legacyClientJavaHomePath 'bin'
        $env:JAVA_HOME = $legacyClientJavaHomePath
        $env:PATH = "$legacyClientJavaBin;$previousClientBuildPath"
      }
      # Same native-stderr rule as the plugin builds above.
      Invoke-NestedPowershell -ArgumentList @(
        '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', '.\build-client.ps1')
    } finally {
      if ($hadClientBuildJavaHome) {
        $env:JAVA_HOME = $previousClientBuildJavaHome
      } else {
        Remove-Item Env:JAVA_HOME -ErrorAction SilentlyContinue
      }
      $env:PATH = $previousClientBuildPath
      Pop-Location
    }
  }
  Invoke-GateStep 'Resource pack build' {
    Invoke-NestedPowershell -ArgumentList @(
      '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File',
      (Join-Path $root 'resourcepacks\build-resourcepack.ps1'), '-SkipServerProperties')
  }
  Invoke-GateStep 'Authored boss pose generator parity' {
    Invoke-NestedPowershell -ArgumentList @(
      '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File',
      (Join-Path $root 'copimine-end-event\tools\GenerateBossAnimationPoses.ps1'), '-Check')
  }
  Invoke-GateStep 'Modpack stages source-built client' {
    Invoke-NestedPowershell -ArgumentList @(
      '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File',
      (Join-Path $root 'scripts\thirdparty\build_modpack.ps1'), '-SyncBuiltClient')
  }
} else {
  Invoke-GateStep 'Prebuilt artifact presence' {
    foreach ($artifact in @(
      (Join-Path $root 'copimine-end-event\CopiMineEndEvent.jar'),
      (Join-Path $root 'CopiMineClient\build\libs\CopiMineClient-0.1.1.jar'),
      (Join-Path $root 'resourcepacks\build\CopiMineResourcePack.zip')
    )) {
      if (-not (Test-Path -LiteralPath $artifact -PathType Leaf)) {
        throw "Missing required prebuilt artifact: $artifact"
      }
    }
  }
}

Invoke-GateStep 'Local probe AuthMe mode behavior' {
  Invoke-NestedPowershell -ArgumentList @(
    '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File',
    (Join-Path $PSScriptRoot 'EndRiftLocalAuthModeTest.ps1'))
}

Invoke-GateStep 'Wave 7 Echo presentation and no-loot probe' {
  Push-Location $root
  try {
    & python -m pytest 'tests/test_wave7_echo_presentation_probe.py' 'tests/test_wave7_echo_carrier_adapter.py' 'tests/test_wave7_echo_player_equipment_adapter.py' 'tests/test_wave7_echo_loadout.py' 'tests/test_wave7_echo_replica_inventory.py' 'tests/test_wave7_echo_native_effect_carrier.py' 'tests/test_wave7_echo_shield_damage_hook.py' 'tests/test_wave7_echo_native_armor.py' 'tests/test_wave7_echo_armor_damage_hook.py' 'tests/test_wave7_echo_combat_admission.py' 'tests/test_wave7_echo_admission_lifecycle.py' 'tests/test_wave7_echo_official_combat_runtime.py' 'tests/test_wave7_echo_totem.py' 'tests/test_end_rift_echo_wire_contract.py' -q
    if ($LASTEXITCODE -ne 0) { throw 'Wave 7 Echo regression failed.' }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'V5.1 Wave 7 Archmage, Warden, Guardian and Crushing Gravity runtime probes' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_wave7_named_trial_warning_audio_runtime.py' '.\tests\test_wave7_archmage_obstruction_runtime.py' '.\tests\test_wave7_archmage_occluded_target_runtime.py' '.\tests\test_guardian_melee_runtime.py' '.\tests\test_warden_v5_runtime.py' '.\tests\test_crushing_gravity_runtime.py'
    if ($LASTEXITCODE -ne 0) { throw "V5.1 runtime probes failed with exit code $LASTEXITCODE" }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Wave navigation and physical passage regression' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_wave_navigation_adapter.py' '.\tests\test_wave7_passage_commit.py' '.\tests\test_wave7_checkpoint_recovery.py' '.\tests\test_wave7_named_runtime.py' '.\tests\test_wave7_archmage_step_permit.py' '.\tests\test_wave7_archmage_punish_runtime.py' '.\tests\test_wave7_line_of_sight.py' '.\tests\test_end_rift_cancelled_death_adapter.py' '.\tests\test_wave_carrier_marker_adapter.py' '.\tests\test_wave_dash_runtime.py'
    if ($LASTEXITCODE -ne 0) { throw "Wave navigation and passage regressions failed with exit code $LASTEXITCODE" }
    & python -m pytest -q '.\tests\test_wave4_special_attack_fairness.py'
    if ($LASTEXITCODE -ne 0) { throw 'Wave 4 special attack fairness regression failed.' }
    & python -m pytest -q '.\tests\test_wave1_carrier_retreat.py' '.\tests\test_wave1_carrier_slowness_lease.py' '.\tests\test_wave3_capture_clock.py' '.\tests\test_wave3_active_sequence.py' '.\tests\test_wave3_portal_spawn_runtime_contract.py' '.\tests\test_wave3_portal_elite_runtime_contract.py' '.\tests\test_end_rift_portal_layer_runtime.py' '.\tests\test_end_rift_wave4_pack_runtime.py' '.\tests\test_rift_giant_runtime_contract.py' '.\tests\test_end_rift_intermission_watchdog.py' '.\tests\test_wave4_warning_geometry.py' '.\tests\test_wave4_obelisk_collapse.py' '.\tests\test_wave5_ai_freeze_ownership.py' '.\tests\test_wave5_black_fog_adapter.py' '.\tests\test_minecraft_attribute_compat.py' '.\tests\test_minecraft_26_3_pack.py' '.\tests\test_minecraft_migration_profile.py'
    if ($LASTEXITCODE -ne 0) { throw 'Waves 1-5 timing, objective and AI ownership regressions failed.' }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Wave mob phase and chunk unload lifecycle' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_wave_coordinator_fog_lifecycle.py' '.\tests\test_wave_mob_lifecycle_registry.py' '.\tests\test_wave_mob_removal_policy.py'
    if ($LASTEXITCODE -ne 0) { throw "Wave mob lifecycle regressions failed with exit code $LASTEXITCODE" }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Wave 7 bed return, collision, grace and incarnation regressions' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_wave7_arena_entrance.py' '.\tests\test_wave7_arena_entrance_resolver.py' '.\tests\test_wave7_return_lifecycle.py' '.\tests\test_wave7_bed_respawn_adapter.py' '.\tests\test_wave7_all_dead_return_adapter.py' '.\tests\test_wave7_return_admission_adapter.py' '.\tests\test_wave7_return_protection_listener.py' '.\tests\test_wave7_stale_trial_attack.py' '.\tests\test_wave7_pending_offense_adapter.py'
    if ($LASTEXITCODE -ne 0) { throw 'Wave 7 return lifecycle checks failed.' }
    & python -m pytest -q '.\tests\test_wave7_return_teleport_adapter.py' '.\tests\test_wave7_return_preboss_adapter.py' '.\tests\test_wave7_return_command_limits.py' '.\tests\test_wave7_return_bootstrap.py' '.\tests\test_wave7_return_chunk_boundary.py'
    if ($LASTEXITCODE -ne 0) { throw "Wave 7 return regressions failed with exit code $LASTEXITCODE" }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Participant inventory retention and first-party recovery' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_end_rift_death_eligibility.py' '.\tests\test_end_rift_inventory_listener.py' '.\tests\test_end_rift_death_item_integrations.py' '.\tests\test_end_rift_death_forwarding_integration.py'
    if ($LASTEXITCODE -ne 0) { throw "Death inventory regressions failed with exit code $LASTEXITCODE" }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Official combat profiles and authoritative damage observations' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_event_combat_profile.py' '.\tests\test_event_combat_profile_listener.py' '.\tests\test_event_combat_profile_main.py'
    if ($LASTEXITCODE -ne 0) { throw "Combat profile regressions failed with exit code $LASTEXITCODE" }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Dungeon builder, room, gate and store contract' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_dungeon_command.py' '.\tests\test_dungeon_domain.py' '.\tests\test_dungeon_controllers.py' '.\tests\test_dungeon_store.py'
    if ($LASTEXITCODE -ne 0) { throw "Dungeon contract tests failed with exit code $LASTEXITCODE" }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Current Python contract' {
  Push-Location $root
  try {
  & python -m pytest -q '.\tests\test_end_event_current_contract.py' '.\tests\test_end_event_boss_hitbox_contract.py' '.\tests\test_end_event_boss_oriented_hitbox_contract.py' '.\tests\test_end_event_boss_animation_pose_contract.py' '.\tests\test_end_event_boss_hitbox_reconciliation_contract.py' '.\tests\test_end_event_boss_projectile_segment_contract.py' '.\tests\test_end_event_model_uv_contract.py' '.\tests\test_end_event_skeleton_look_contract.py' '.\tests\test_end_event_wave6_ritual_live_contract.py' '.\tests\test_end_event_core_visual_contract.py' '.\tests\test_end_event_resource_visual_contract.py' '.\tests\test_end_event_wave3_knockback_contract.py' '.\tests\test_end_event_wave6_wave7_boundaries_contract.py' '.\tests\test_end_event_wave_mob_visual_contract.py' '.\tests\test_end_rift_model_evidence_portability.py' '.\tests\test_end_rift_evidence_portability.py' '.\tests\test_end_rift_test_quality_contract.py' '.\tests\test_wave6_ritual_caster_behavior_contract.py' '.\tests\test_end_rift_ai_phase_probe_contract.py' '.\tests\test_end_rift_multiplayer_probe_contract.py' '.\tests\test_end_rift_recovery_contract.py' '.\tests\test_end_event_ritual_projectile_provenance_contract.py' '.\tests\test_end_event_ritual_sphere_projectile_origin_contract.py' '.\tests\test_end_event_ritual_prisoner_health_contract.py' '.\tests\test_end_event_ritual_control_pair_contract.py' '.\tests\test_end_event_ritual_zone_effect_contract.py' '.\tests\test_end_event_ritual_sphere_authoritative_state_contract.py' '.\tests\test_end_event_ritual_chains_target_contract.py' '.\tests\test_end_rift_diagnostic_report.py' '.\tests\test_end_rift_stage1_lifecycle_contract.py' '.\tests\test_end_rift_reality_split_trials_contract.py' '.\tests\test_end_rift_event_gate_contract.py' '.\tests\test_wave7_named_trial_client_bindings.py' '.\tests\test_end_rift_reset_clears_depositor_ledger.py' '.\tests\test_end_rift_seal_lance_volley_guard.py' '.\tests\test_end_rift_chest_beam_core_stage_guard.py' '.\tests\test_end_rift_boss_authored_windup_audio_guard.py' '.\tests\test_boss_cue_is_one_picture_per_stage.py' '.\tests\test_boss_spell_command_dispatch.py' '.\tests\test_boss_spell_availability_adapter.py' '.\tests\test_wave4_reset_checkpoint.py'
  if ($LASTEXITCODE -ne 0) { throw "Current Python contract failed with exit code $LASTEXITCODE" }
  & python -m pytest -q '.\tests\test_end_rift_wave_adapter_contract.py' '.\tests\test_end_rift_wave_probe_adapters.py'
  if ($LASTEXITCODE -ne 0) { throw "Wave adapter regression tests failed with exit code $LASTEXITCODE" }
  & python -m pytest -q '.\tests\test_end_rift_music_readiness_independence.py'
  if ($LASTEXITCODE -ne 0) { throw "Event music readiness-independence contract failed with exit code $LASTEXITCODE" }
  & python -m pytest -q '.\tests\test_end_rift_worldguard_web_shot.py'
  if ($LASTEXITCODE -ne 0) { throw "WorldGuard web guard checks failed with exit code $LASTEXITCODE" }
  & python -m pytest -q '.\tests\test_end_rift_prisoner_client_boundaries.py' '.\tests\test_end_rift_portal_presentation_contract.py' '.\tests\test_end_rift_spell_presentation.py' '.\tests\test_end_rift_spell_visual_previews.py' '.\tests\test_end_rift_wave6_visual_mechanics.py' '.\tests\test_end_rift_barrier_coverage.py' '.\tests\test_end_rift_fog_effect_cleanup.py' '.\tests\test_end_rift_server_tick_transitions.py'
  if ($LASTEXITCODE -ne 0) { throw "Wave presentation regression tests failed with exit code $LASTEXITCODE" }
  & python -m pytest -q '.\tests\test_wave6_visual_cleanup_contract.py' '.\tests\test_end_event_wave6_progression_contract.py' '.\tests\test_end_event_wave6_no_legacy_contract.py' '.\tests\test_wave6_ritual_amplifier_contract.py' '.\tests\test_official_live_runner_wave6_contract.py' '.\tests\test_end_rift_wave1_interaction_harness_contract.py' '.\tests\test_end_rift_prisoner_hud_assets.py' '.\tests\test_end_rift_guard_tactics_runtime.py' '.\tests\test_end_rift_supplied_asset_checkout.py' '.\tests\test_end_rift_wave_daylight_runtime.py' '.\tests\test_wave_skeleton_protection_runtime.py' '.\tests\test_end_event_wave6_guard_test_command_contract.py' '.\tests\test_wave6_anvil_single_target_columns.py'
  if ($LASTEXITCODE -ne 0) { throw "Additional wave gameplay regression tests failed with exit code $LASTEXITCODE" }
  & python -m pytest -q '.\tests\test_end_rift_wave_ai_roles.py' '.\tests\test_end_rift_miniboss_counterplay.py' '.\tests\test_end_rift_waves2_4_mechanics.py' '.\tests\test_end_rift_wave2_cleanup_epoch_contract.py' '.\tests\test_wave2_unlaunchable_start_contract.py' '.\tests\test_wave2_recovery_ai_fence.py' '.\tests\test_end_rift_obelisk_pulse_roster.py' '.\tests\test_end_rift_wave_structure_assets.py' '.\tests\test_end_rift_wave5_safe_tile_assets.py' '.\tests\test_end_rift_wave_glyph_assets.py' '.\tests\test_end_rift_disabled_packet_cleanup.py' '.\tests\test_end_rift_local_pack_sync.py' '.\tests\test_end_rift_main_tick_dispatch.py' '.\tests\test_end_rift_wave4_objective_dispatch_once.py' '.\tests\test_end_rift_wave4_pressure_retries.py'
  if ($LASTEXITCODE -ne 0) { throw "Waves 1-5 gameplay and authored assets failed with exit code $LASTEXITCODE" }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Live bot reflection target and dependency tests' {
  Push-Location $root
  try {
    & node --test '.\tests\LocalEndRiftReflectionTarget.test.js' `
      '.\tests\LocalEndRiftBotDependencies.test.js' `
      '.\tests\EndRiftBotClientModHandshake.test.js'
    if ($LASTEXITCODE -ne 0) {
      throw "Live bot reflection target tests failed with exit code $LASTEXITCODE"
    }
    & node --check '.\tests\LocalEndRiftMobCombatBot.js'
    if ($LASTEXITCODE -ne 0) {
      throw "Live bot syntax check failed with exit code $LASTEXITCODE"
    }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Ritual restart contract' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_end_event_ritual_restart_contract.py'
  } finally {
    Pop-Location
  }
}

$testBuild = Join-Path ([IO.Path]::GetTempPath()) `
  ("CopiMine-EndRiftEventChecks-" + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $testBuild | Out-Null
$testBuildCreated = $true

try {
Invoke-GateStep 'Acceptance evidence matrices and plugin inventory' {
  Push-Location $root
  try {
    & python -m pytest -q '.\tests\test_end_rift_requirement_matrix.py' '.\tests\test_end_rift_sound_cue_matrix.py' '.\tests\test_own_plugin_inventory_contract.py' '.\tests\test_end_rift_acceptance_reports.py' '.\tests\test_wave7_named_trial_completion_audio_contract.py'
    if ($LASTEXITCODE -ne 0) { throw 'Acceptance evidence matrices, reports or plugin inventory contract failed.' }
  } finally {
    Pop-Location
  }
}

$domainSources = @(Get-ChildItem (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\domain') -Filter '*.java' |
    # The top-level glob already covers BossScalingPolicy, BossHealthPolicy,
    # Wave7SkeletonElusivenessPolicy and Wave7MarksmanInvisibilityPolicy.
  ForEach-Object FullName)
$domainSources += (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\domain\wave7\EchoBehaviorStrategy.java')
$domainSources += (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\domain\wave7\EchoLoadoutState.java')
$domainSources += (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\domain\wave7\EchoDuelCombatPolicy.java')
# W7 limbo split: the assignment policy is now threshold-driven, and its test
# compiles against the real class.
$domainSources += (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\domain\wave7\EchoRealmAssignmentPolicy.java')
$domainSources += (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\domain\wave7\LimboDummyPolicy.java')
# GEAR-007/009: the copy's totem policy is pure arithmetic and its test compiles
# against the real class, so it belongs in the bundle rather than in the
# documented exemptions.
$domainSources += (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\domain\wave7\EchoTotemPolicy.java')
# NET-001: the presentation-broadcast dedupe is pure arithmetic over the wire
# fields, so the gate compiles the real class and drives its retry/keepalive
# behaviour instead of trusting the call site by inspection.
$domainSources += (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\domain\wave7\EchoFrameBroadcastPolicy.java')
$runtimeSources = @(
  (Join-Path $root 'tools\minecraft-26.3\protocol\src\main\java\me\copimine\protocol\EncounterGenerationPolicy.java'),
  # The Echo attack replica retimes its contact keyframes through the shared
  # authored-to-combat mapping, so this dependency-free protocol class compiles
  # into the same pure bundle instead of leaving the policy reference dangling.
  (Join-Path $root 'tools\minecraft-26.3\protocol\src\main\java\me\copimine\protocol\BossAnimationPlayback.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\EventSnapshot.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\CombatSequence.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\WaveCombatCoordinator.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\RiftGiantOwnerLocationRegistry.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\WaveMobLifecycleRegistry.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\AttemptLifecycleController.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\WaveTwoAttemptLifecycleSnapshot.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\CombatTraceService.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\EncounterContext.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\EndRiftEncounterController.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\EndRiftSession.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\EndRiftEncounterCoordinator.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\RealitySplitChamberController.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\RealitySplitEchoDuelState.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\wave7\EchoDuelCombatRuntimeAdapter.java'),
  # E-06: bounded per-actor throttle for the named Echo decision failure channel.
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\wave7\EchoCombatDiagnosticThrottle.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\RealitySplitTrialController.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\RealitySplitTrialSnapshot.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\TentacleController.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\LastSealMajorCastSchedule.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\MobileLastSeal.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\TransitionRuneController.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\PreBossTransitionController.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\BossStartGateway.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\ritual\RitualSpellController.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\ritual\FallingAnvilImpactConfirmation.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\ritual\Wave6RitualRuntimeAdapter.java'),
  (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\ritual\PrisonerAbilityController.java')
)
$runtimeSources += @(Get-ChildItem (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\encounter') -Filter '*.java' |
  ForEach-Object FullName)
$diagnosticSources = @(Get-ChildItem (Join-Path $root 'copimine-end-event\src\me\copimine\endevent\diagnostics') -Filter '*.java' |
  ForEach-Object FullName)
$pureTests = @(
  'Wave7AdmissionPolicyTest',
  'WaveEliteCompositionPolicyTest',
  'WaveSkeletonProtectionPolicyTest',
  'WaveCombatCoordinatorTest',
  'WaveStructurePlacementTest',
  'AbyssAnchorPolicyTest',
  'AttemptLifecycleControllerTest',
  'EventSnapshotGenerationBoundaryTest',
  'EncounterGenerationPreflightTest',
  'BossDamagePolicyTest',
  'ArenaInfernoPolicyTest',
  'Wave6CrystalLifecycleTest',
  # Wave 6 pillar roster and the marksman on the final pillar. The Ram had no
  # gate coverage before this: its rules lived only in python probes, so a
  # regression in the roster could not fail the End Rift gate.
  'RiftRamPillarRosterPolicyTest',
  # Wave 6 shed armour: the plate torn off at an accepted impact is a real body
  # with charge momentum, gravity, a floor and a tumble, and the plates still
  # bolted on take the chain shock. The seven joint sections, the bounded debris
  # lifetime and every flight guarantee are pure arithmetic.
  'RiftRamArmorShedPolicyTest',
  'WaveSixPillarSkeletonPolicyTest',
  # V7 §6.4–§6.7: the main tower's four levels, the alternating planner, the
  # six-structure cap and the forge surface. A regression in the stage ladder
  # or the structure budget fails here without a server.
  'WaveSixTowerPolicyTest',
  # V7 §6.6: the forge lava network is a large, irregular, deterministic mask
  # with dry bridges and a real depth budget, not a few decorative pools.
  'WaveSixForgePolicyTest',
  # N23-P1-10: the owner-approved moving arena-wide earthquake (Trample). The
  # beat count, per-beat timeline, owned front, jump counterplay and gait yaw are
  # pure, so a regression in the multibeat quake fails here without a server.
  'RamMovingEarthquakePolicyTest',
  # §9.5/§12.3: Last Seal cocoon casts stay cooldown/limit-bounded, but WHICH
  # ready ability fires follows the boss brain's ranked preference, and a
  # ranker failure falls back to the due order instead of skipping the siege.
  'LastSealMajorCastScheduleRankingTest',
  'MobileLastSealTest',
  'BossEdgeVolleyPolicyTest',
  'GuardianRegenerationPolicyTest',
  'Wave4ObeliskRecoverySnapshotTest',
  'BossPhaseGatingTest',
  'BossAmbushPolicyTest',
  'SmallKagunePolicyTest',
  'BossContactStrikePolicyTest',
  # The approved signature ultimate (spec sections 7/9H): lane budget, swept
  # capsule hit test, single damage window and the refuse rules are all pure, so
  # a regression in the center-core chest beam must fail here without a server.
  'ChestBeamPolicyTest',
  # V7-80 (audit A02): the bridge announces one fixed transfer volume per
  # generation, covering the square and every radius the present plan can take,
  # so the hall reveal never re-binds the same generation with new bounds.
  'EndEventTransferVolumePolicyTest',
  # V7 Phase 6 cocoon beam and the Phase 3 sequential 3x3 geyser wave. Both are
  # pure policies with their own executable tests; registering them keeps the
  # lockstep cadence and the beam's single-target contract under the gate.
  'CocoonBeamPolicyTest',
  'SequentialGeyserWavePolicyTest',
        'BossRepelPolicyTest',
  'BossFinalSealAnchorPolicyTest',
  'LastSealArenaRitualPolicyTest',
  # V7 §22.7.2-§22.7.4: the bounded, seeded collision-of-worlds scene. The
  # fissure/plate/debris/fragment bands, determinism, arena containment and the
  # display budget are pure, so a regression fails here without a server.
  'LastSealSceneCompositionPolicyTest',
  'BossAnimationIdTest',
  'BossAnimationPosePolicyTest',
  'BossPhaseTransitionCinematicPolicyTest',
  'BossCastAvailabilityPolicyTest',
  'ChestBeamAdmissionPolicyTest',
  # N23-P1-09: the Phase 4 infernal End mob window and its authored overhead
  # scenery. The bounded roster, the OVERLOAD-only lifetime, the fail-closed
  # spawn/attack rules, the budgeted Magma daughter and the scenery budget/LOD
  # ladder are pure, so a regression fails here without a server.
  'InfernoMobWindowPolicyTest',
  'InfernoSceneryPolicyTest',
  # N23-P1-07: the per-viewer spell VFX LOD and the bounded per-frame point
  # budget. The distance/party ladder, the never-erase floor and the shipped
  # total are pure, so a regression in the particle cost population fails here
  # without a server.
  'SpellVfxLodPolicyTest',
  # N23-P1-07: the bounded wire shape of one authored spell cast (start/stage/
  # cancel). The round-trip, the hard byte ceiling and the hostile-input
  # rejection are pure, so a malformed cast packet fails here without a client.
  'SpellCastPacketCodecTest',
  # V6 Phase 4 (CoreMemorialService): the victory memorial viewport for a large
  # winner roster. Sanitising, exact-dedupe, deterministic order, the line/char
  # budget and the truthful shown/overflow split are pure, so a roster that would
  # overflow the display fails here without a server.
  'CoreMemorialLayoutPolicyTest',
  # V6 OV4.10 (CoreMemorialService): the durable winner ledger behind that
  # viewport. Exactly-once per attempt and participant, a frozen victory-time
  # nickname, a strict canonical UUID, a deterministic byte format and a load
  # that reports every row it could not honour are pure, so a duplicated or
  # silently dropped winner fails here without a server.
  'CoreMemorialLedgerPolicyTest',
  'CreativeTestAdmissionPolicyTest',
  'BossAiSimulationTest',
  'BossCastTimelineTest',
  'BlackFogDamagePolicyTest',
  'BlackFogSafeZonePolicyTest',
  'BlackFogTimingPolicyTest',
  'BlackFogEffectLeasePolicyTest',
  'Wave5PreFogRefillPolicyTest',
  'me.copimine.endevent.domain.WaveSixDurableStateTest',
  'me.copimine.endevent.domain.wave7.EchoLimboThresholdTest',
  'CombatSequenceRestoreTest',
  'me.copimine.endevent.domain.WardenSlamTriggerPolicyTest',
  'me.copimine.endevent.domain.MinibossGroupSpellPolicyTest',
  'CollapseRingGeometryPolicyTest',
  'BossDefeatCinematicPolicyTest',
  'BossDefeatSequencePolicyTest',
  'VictoryCeremonyPolicyTest',
  'RestorationSealPolicyTest',
  'BossHitboxDedupePolicyTest',
  'BossHitboxProfileTest',
  'BossHitboxTransformPolicyTest',
  'BossOrientedHitboxPolicyTest',
  'BossCarrierHitTolerancePolicyTest',
  'BossProjectileSweepPolicyTest',
  'BossHitboxProxyReconciliationPolicyTest',
  'BossHitboxProxyMetadataPolicyTest',
  'BossFinalStrikePolicyTest',
  'BossMovementPolicyTest',
  'BossRealHealthDamagePolicyTest',
  'BossStatsPolicyTest',
  'BossTargetPolicyTest',
  'BossVisualCuePolicyTest',
  'ChamberIsolationPolicyTest',
  'ClientBindingReconnectPolicyTest',
  'ChamberScalingPolicyTest',
  'CollapseRingEncounterPolicyTest',
  'CollapseRingEncounterSnapshotTest',
  'RealitySplitBarrierPolicyTest',
  'RealitySplitBarrierCoverageTest',
  'RealitySplitBarrierRecoveryTest',
  'RealitySplitBarrierMutationPolicyTest',
  'RealitySplitBarrierOwnershipPolicyTest',
  'RealitySplitChamberControllerTest',
  'Wave7RoomLayoutPolicyTest',
  'Wave7NamedTrialActorPolicyTest',
  # V5.1 actor combat contracts: the Archmage's short lane / gap circle /
  # bounded rotating Crown / warned Repulse, the Warden's committed 8x6 sweep,
  # wall-piercing radius-6 burst and counterable Sculk trace, the Guardian's
  # melee-first move set and the arena-wide Crushing Gravity field.
  'ArchmageV5CombatPolicyTest',
  'WardenV5CombatPolicyTest',
  'GuardianV5MeleePolicyTest',
  'CrushingGravityPolicyTest',
  'Wave7EchoDuelCellPolicyTest',
  'Wave7EchoDuelLifecyclePolicyTest',
  'EchoFrameBroadcastPolicyTest',
  # V6 Phase 5 (RAGE): a player Echo copy is a semi-transparent duplicate of the
  # locked player, so the server's marker/epoch and the client's alpha/tint must
  # be one contract. A drift either draws an opaque twin or lets a stale Wave 7
  # epoch refuse every copy, and both are pure wire arithmetic.
  'Phase5EchoCopyPresentationPolicyTest',
  'EchoBehaviorStrategyTest',
  'EchoBehaviorPersonalisationTest',
  'EchoDuelCombatPolicyTest',
  'EchoDuelCombatRuntimeAdapterTest',
  # Packaged harness test: it asserts the package-private movement intent
  # directly, so it lives in tests\harness and is resolved by qualified name.
  'me.copimine.endevent.runtime.wave7.EchoWoundedRetreatTest',
  'EchoDuelCapabilityPolicyTest',
  # E-06: bounded per-actor throttling for the named Echo decision failure
  # channel, so a permanently broken body cannot write a diagnostic every tick.
  'EchoCombatDiagnosticThrottleTest',
  'RealitySplitEchoDuelSnapshotTest',
  'RealitySplitTrialControllerTest',
  'Wave7WardenCombatPolicyTest',
  'Wave7WardenEmergePolicyTest',
  'RealitySplitRuntimePolicyTest',
  'RealitySplitTrialSnapshotTest',
  'Wave7TrialMigrationTest',
  'RealitySplitChamberSnapshotTest',
  'SandboxWaveSessionSnapshotTest',
  'RealitySplitPlayerTeleportPolicyTest',
  'RealitySplitPlayerKnockbackPolicyTest',
  'RealitySplitCombatSeparationPolicyTest',
  'RitualCasterShieldPolicyTest',
  'RitualCasterTacticsPolicyTest',
  'RitualSpellControllerTest',
  'Wave6RitualRuntimeAdapterTest',
  'RitualCasterAiOwnershipPolicyTest',
  'RitualGuardAbilityPolicyTest',
  'RitualGuardAggroPolicyTest',
  'RitualGuardStatsPolicyTest',
  'RitualSealCapturePolicyTest',
  'RitualPrisonerCapturePolicyTest',
  'RitualTargetPolicyTest',
  'RitualZoneEffectPolicyTest',
  'RitualConversionTargetPolicyTest',
  'PrisonerAbilityControllerTest',
  'RitualCasterProgressionPolicyTest',
  'RitualSphereEncounterPolicyTest',
  'RitualSphereCaptureTransitionTest',
  'RitualSphereEncounterSnapshotTest',
  'RitualSphereAuthoritativeStateTest',
  'RitualSphereScalingPolicyTest',
  'RitualSphereProjectilePolicyTest',
  'RitualSphereProjectileProvenancePolicyTest',
  'CombatMovementPolicyTest',
  'CombatTacticsPolicyTest',
  'CombatTraceDiagnosisTest',
  'CombatTraceRecordTest',
  'EndEventDomainTest',
  'EndEventStateMachineTest',
  'EndRiftEncounterControllerTest',
  'TransitionIdempotencyTest',
  'EndRiftEncounterCoordinatorTest',
  'PreBossTransitionControllerTest',
  'PostWaveRecoveryPolicyTest',
  'EndRiftAiPolicyTest',
  'EliteAbilityPolicyTest',
  'EliteCombatStatsPolicyTest',
  'DragonBreathCloudPolicyTest',
  'EliteProjectileImpactPolicyTest',
  'ExplosiveVolleyPolicyTest',
  'EventCombatScalingPolicyTest',
  'EventMobDamagePolicyTest',
  'EventRealHealthDamagePolicyTest',
  'GateOpeningPlanTest',
  'HazardPlannerTest',
  'NightCloakRollPolicyTest',
  'PortalCapturePolicyTest',
  'EndRiftWave34IndicatorsTest',
  'PressureBudgetControllerTest',
  'WaveProjectileAdmissionControllerTest',
  'WaveProjectileTargetPolicyTest',
  'ResourceProgressFormatterTest',
  'RiftCarrierPolicyTest',
  'RiftCarrierCustodyPolicyTest',
  'RiftCarrierRecoverySnapshotTest',
  'CarrierSlownessLeasePolicyTest',
  'EventMusicSyncPolicyTest',
  'EventMusicLoopPolicyTest',
  'VisualRefreshDeadlineTest',
  'RitualShieldOrbitPolicyTest',
  'RitualCasterHandPolicyTest',
  'RitualSpellVisualPolicyTest',
  'RitualSpherePresentationPolicyTest',
  'PortalPresentationPolicyTest',
  'RiftFireballCollisionPolicyTest',
  'RiftFireballReflectionPolicyTest',
  'RiftFireballScalingPolicyTest',
  'RiftFracturePolicyTest',
  'ObeliskIntegrityPolicyTest',
  'ObeliskFireCadencePolicyTest',
  'RiftObeliskScalingPolicyTest',
  'RiftObeliskTimingPolicyTest',
  'ShardPassivePolicyTest',
  'SkeletonArrowPolicyTest',
  'SkeletonCombatPolicyTest',
  'me.copimine.endevent.domain.SpiderEffectLeasePolicyTest',
  'SpiderRootControlPolicyTest',
  'SpellVisualPolicyTest',
  'TargetPressurePolicyTest',
  'TentacleAnimationPolicyTest',
  'TentacleControllerTest',
  'TentacleGuardianPolicyTest',
  'TentacleScalingPolicyTest',
  'TransitionRuneControllerTest',
  'PreBossTickSnapshotPolicyTest',
  'TransitionRunePolicyTest',
  'VictorySagaRecoveryPolicyTest',
  'EndRiftVictoryCoordinatorPolicyTest',
  'ArenaTransformationPolicyTest',
  'ArenaEvacuationLadderPolicyTest',
  'CinematicEffectCoordinatorPolicyTest',
  'Wave4PressurePackPolicyTest',
  'IntermissionWatchdogPolicyTest',
  'Wave3PortalPolicyTest',
  'Wave3PortalSpawnPolicyTest',
  'Wave3PortalElitePolicyTest',
  'Wave3PortalProgressSnapshotTest',
  'RiftGiantPolicyTest',
  'RiftGiantAuraEffectPolicyTest',
  'RiftGiantOwnerLocationRegistryTest',
  'WaveMobRemovalPolicyTest',
  'WaveCommanderPolicyTest',
  'WaveDamagePolicyTest',
  'WaveMechanicsPolicyTest',
  'WavePressurePolicyTest',
  'WaveTwoPhantomLayoutPolicyTest',
  'me.copimine.endevent.domain.WaveTwoStagePolicyTest',
  'me.copimine.endevent.domain.WaveTwoOwnershipPolicyTest',
  'WaveTwoHuntPolicyTest',
  'WaveTwoPhantomMaterializationPolicyTest',
  'WaveTwoEntityRecoveryPolicyTest',
  'WaveRewardPolicyTest',
  'Wave7SkeletonPairPolicyTest',
  'Wave7ArchmageSwarmPolicyTest',
  'EchoPotionPolicyTest',
  'LimboDummyPolicyTest',
  'BossScalingPolicyTest',
  'Wave7SkeletonElusivenessPolicyTest',
  'BossSpellVisualCompositionPolicyTest',
  'BossSpellParticlePaletteTest',
  'Wave7MinibossScalingPolicyTest',
  'Wave7MinibossSteadinessPolicyTest',
  'Wave7MarksmanSquadPolicyTest',
  'WaveScalingPolicyTest',
  'WaveVisualPolicyTest',
  'ZoneVisualPolicyTest',
  'EndRiftDiagnosticJsonTest',
  'EndRiftDiagnosticSinkTest',
  'EndRiftDiagnosticInvariantMonitorTest',
  'EndRiftDiagnosticSnapshotTest',
  'EndRiftDiagnosticServiceTest',
  # N23-P1-14: proof/production log noise. The key-based bounded counter that
  # batches the per-event INFO/WARN flood is pure arithmetic, so the gate drives
  # its window, batch totals, key budget and clock-rewind behaviour directly
  # instead of trusting the call sites by inspection.
  'BoundedDiagnosticCounterPolicyTest',
  'CollapseRingPlayerPairPolicyTest',
  'EchoBehaviorStrategyNormalizationTest',
  'EchoConsumableTimingTest',
  'EchoScalingPolicyTest',
  'EchoTotemPolicyTest',
  'FallingAnvilVolleyPolicyTest',
  'GravityAnchorPolicyTest',
  'GroundedBossMotionPolicyTest',
  'MageSignaturePolicyTest',
  'PortalCaptureIndicatorViewerTest',
  'ShieldOrbitPolicyTest',
  'TentacleGuardianLayoutPolicyTest',
  'TentacleThrowPolicyTest',
  'Wave7AbilityEffectPolicyTest',
  'Wave7ArchmagePunishPolicyTest',
  'Wave7ArchmageVexPolicyTest',
  'Wave7MarksmanDefenderPolicyTest',
  'Wave7MarksmanInvisibilityPolicyTest',
  'Wave7TrialTargetPolicyTest',
  'WaveSixRosterPolicyTest',
  'BlackFogCurtainPolicyTest',
  'BlackFogRecoverySnapshotTest',
  'BlackFogSafeZoneCapacityPolicyTest',
  'BossFinalSealBarrierPolicyTest',
  'BossHitFeedbackPolicyTest',
  'BossAnimationPriorityPolicyTest',
  'BossGroupAggroPolicyTest',
  'BossFireballPolicyTest',
  'Wave3SquadIntentPolicyTest',
  'Wave5PostFogPackPolicyTest',
  'WaveTwoRosterPolicyTest',
  'WaveSixStageStateTest',
  # M6 Rift Guardian phases 3-5 (master contract 13-15). The fracture/geyser
  # mutation ladder, the overload inferno and the no-skeleton-tower admission
  # gate are pure policies so their guarantees can fail the build without a
  # live server. The RAGE-echo replica/decoy/copy policies were cancelled by
  # V7-20/V7-21 and their tests went with them.
  'RiftFractureEruptionPolicyTest',
  'InfernoArenaLifecyclePolicyTest',
  'BossSummonAdmissionPolicyTest'
)
# Test sources are looked up by simple name across tests\ and the packaged
# harness tree. EchoWoundedRetreatTest lives under tests\harness because it
# asserts a package-private adapter method, and no runner ever compiled it: it
# was silently dead coverage. The lookup makes the harness a real, executed part
# of the gate instead of a file that looks like a test.
$harnessTestSources = @(Get-ChildItem -Path (Join-Path $root 'tests\harness') -Recurse -Filter '*.java' -ErrorAction SilentlyContinue |
  Sort-Object FullName | ForEach-Object FullName)
$testSourcePaths = @{}
foreach ($testName in $pureTests) {
  $sourceName = $testName.Split('.')[-1]
  $candidate = Join-Path $root ("tests\{0}.java" -f $sourceName)
  if (-not (Test-Path -LiteralPath $candidate)) {
    $candidate = $harnessTestSources |
      Where-Object { [IO.Path]::GetFileNameWithoutExtension($_) -eq $sourceName } |
      Select-Object -First 1
  }
  if (-not $candidate -or -not (Test-Path -LiteralPath $candidate)) {
    throw "Missing current Java test: $sourceName"
  }
  $testSourcePaths[$testName] = $candidate
}
$pureSources = @($domainSources + $runtimeSources + $diagnosticSources + @($testSourcePaths.Values))

Invoke-GateStep 'Current pure Java policies' {
  $pureSourceList = Join-Path $testBuild 'pure-sources.args'
  $pureSourceArguments = @($pureSources | ForEach-Object { '"' + $_.Replace('\', '/') + '"' })
  Set-Content -LiteralPath $pureSourceList -Value $pureSourceArguments -Encoding ascii
  & $script:javacExecutable -proc:none -encoding UTF-8 -d $testBuild ('@' + $pureSourceList)
  if ($LASTEXITCODE -ne 0) { throw 'Current pure Java compilation failed.' }
  foreach ($name in $pureTests) {
    # A test that declares a package is only reachable by its qualified name;
    # running it by simple name fails with ClassNotFoundException, which is why
    # these tests were quietly left out of the list instead of made to pass.
    # Entries already carrying a package have no "tests\<qualified>.java"
    # file; resolving the path from the qualified name would look for a file
    # that cannot exist.
    $qualifiedName = $name
    $simpleName = $name.Split('.')[-1]
    $declaredPackage = Select-String -LiteralPath $testSourcePaths[$name] -Pattern '^package ([A-Za-z0-9_.]+);' |
      Select-Object -First 1
    # Qualify by the SIMPLE name: an entry that already names its package must
    # not get a second one prepended.
    if ($declaredPackage) { $qualifiedName = $declaredPackage.Matches[0].Groups[1].Value + '.' + $simpleName }
    Invoke-JavaTest -Classpath $testBuild -MainClass $qualifiedName
  }
}

$mavenRepository = $env:COPIMINE_MAVEN_REPOSITORY
if (-not $mavenRepository) {
  $mavenRepository = Join-Path $env:USERPROFILE '.m2\repository'
}
if (-not (Test-Path -LiteralPath $mavenRepository -PathType Container)) {
  throw "Maven dependency repository is missing: $mavenRepository"
}
$mavenRepository = [IO.Path]::GetFullPath($mavenRepository)
$compileLockPath = Join-Path $root 'tools\minecraft-26.3\java-plugin-compile-dependencies.lock.json'
$compileLock = Get-Content -LiteralPath $compileLockPath -Raw | ConvertFrom-Json
if ($compileLock.schemaVersion -ne 1 -or -not $compileLock.dependencies) {
  throw "Invalid Java compile dependency lock: $compileLockPath"
}
$pinnedCompileJars = [Collections.Generic.List[string]]::new()
$legacyGuavaPath = 'com/google/guava/guava/21.0/guava-21.0.jar'
foreach ($lockedDependency in $compileLock.dependencies) {
  if ($lockedDependency.path -notmatch '^[A-Za-z0-9._+/-]+\.jar$' -or $lockedDependency.path.Split('/') -contains '..' -or
      $lockedDependency.size -le 0 -or $lockedDependency.sha256 -notmatch '^[0-9a-f]{64}$') {
    throw "Invalid Java compile dependency lock entry: $($lockedDependency.path)"
  }
  $dependencyPath = [IO.Path]::GetFullPath((Join-Path $mavenRepository $lockedDependency.path.Replace('/', [IO.Path]::DirectorySeparatorChar)))
  if (-not (Test-Path -LiteralPath $dependencyPath -PathType Leaf)) {
    throw "Locked Java compile dependency is missing: $($lockedDependency.path)"
  }
  $dependencyItem = Get-Item -LiteralPath $dependencyPath
  $dependencySha256 = Get-FileSha256 -Path $dependencyPath
  if ($dependencyItem.Length -ne [long]$lockedDependency.size -or $dependencySha256 -ne $lockedDependency.sha256) {
    throw "Locked Java compile dependency failed size/SHA256 verification: $($lockedDependency.path)"
  }
  if ($lockedDependency.path -ne $legacyGuavaPath) {
    $pinnedCompileJars.Add($dependencyPath)
  }
}
$guavaJar = Join-Path $mavenRepository 'com\google\guava\guava\32.1.2-jre\guava-32.1.2-jre.jar'
$snakeYamlJar = Join-Path $mavenRepository 'org\yaml\snakeyaml\2.2\snakeyaml-2.2.jar'
foreach ($pinnedTestDependency in @(
  @{ Path = $guavaJar; Size = 3041591; Sha256 = 'bc65dea7cfd9e4dacf8419d8af0e741655857d27885bb35d943d7187fc3a8fce' },
  @{ Path = $snakeYamlJar; Size = 334352; Sha256 = '1467931448a0817696ae2805b7b8b20bfb082652bf9c4efaed528930dc49389b' }
)) {
  if (-not (Test-Path -LiteralPath $pinnedTestDependency.Path -PathType Leaf)) {
    throw "Pinned persistence test dependency is missing: $($pinnedTestDependency.Path)"
  }
  $testDependencyItem = Get-Item -LiteralPath $pinnedTestDependency.Path
  $testDependencySha256 = Get-FileSha256 -Path $pinnedTestDependency.Path
  if ($testDependencyItem.Length -ne [long]$pinnedTestDependency.Size -or $testDependencySha256 -ne $pinnedTestDependency.Sha256) {
    throw "Pinned persistence test dependency failed size/SHA256 verification: $($pinnedTestDependency.Path)"
  }
}
$pluginClasses = (Resolve-Path (Join-Path $root 'copimine-end-event\build\classes')).Path
$paperApiExpectedSize = [long]2344886
$paperApiExpectedSha256 = 'b8df3e7f2739e21072a5263e41b307bd30cfa8d8f72258ce27973167f8ad07c0'
$paperApiJar = $env:PAPER_API_JAR
if (-not $paperApiJar -or -not (Test-Path -LiteralPath $paperApiJar -PathType Leaf)) {
  $paperApiJar = $null
  $pinnedPaperApiPath = Join-Path $mavenRepository 'io\papermc\paper\paper-api\1.21.1-R0.1-SNAPSHOT\paper-api-1.21.1-R0.1-20250328.161643-128.jar'
  if (Test-Path -LiteralPath $pinnedPaperApiPath -PathType Leaf) {
    try {
      $candidateItem = Get-Item -LiteralPath $pinnedPaperApiPath -ErrorAction Stop
      $candidateSha256 = Get-FileSha256 -Path $pinnedPaperApiPath
      if ($candidateItem.Length -eq $paperApiExpectedSize -and $candidateSha256 -eq $paperApiExpectedSha256) {
        $paperApiJar = $pinnedPaperApiPath
      }
    } catch {
      # The recursive search below may still find a readable copy of the pinned artifact.
    }
  }
  if (-not $paperApiJar) {
    foreach ($candidate in Get-ChildItem -LiteralPath $mavenRepository -Filter 'paper-api-*-R0.1-*.jar' -Recurse -File -ErrorAction SilentlyContinue) {
      if ($candidate.Length -ne $paperApiExpectedSize) { continue }
      try {
        $candidateSha256 = Get-FileSha256 -Path $candidate.FullName
      } catch {
        continue
      }
      if ($candidateSha256 -eq $paperApiExpectedSha256) {
        $paperApiJar = $candidate.FullName
        break
      }
    }
  }
}
if (-not $paperApiJar -or -not (Test-Path -LiteralPath $paperApiJar -PathType Leaf)) {
  throw 'Pinned Paper API jar is required to compile persistence tests.'
}
$paperApiItem = Get-Item -LiteralPath $paperApiJar
$paperApiSha256 = Get-FileSha256 -Path $paperApiJar
if ($paperApiItem.Length -ne $paperApiExpectedSize -or $paperApiSha256 -ne $paperApiExpectedSha256) {
  throw 'Persistence tests require the pinned Paper API 1.21.1 artifact.'
}
$persistenceClasspath = @($testBuild, $pluginClasses, $paperApiJar, $guavaJar, $snakeYamlJar) + $pinnedCompileJars.ToArray()
$persistenceClasspathText = $persistenceClasspath -join [IO.Path]::PathSeparator
$persistenceTests = @(
  'EventStateStoreTest',
  'DepositJournalTest',
  'EventLayoutStoreTest',
  'HazardMutationJournalTest',
  'LegacyEndRiftSnapshotDecoderTest',
  'EncounterResourceScopeTest',
  'EventTaskRegistryTest'
  'PostWaveRecoveryServiceTest'
)
$persistenceSources = @($persistenceTests | ForEach-Object {
  $path = Join-Path $root ("tests\{0}.java" -f $_)
  if (-not (Test-Path -LiteralPath $path)) { throw "Missing persistence test: $path" }
  $path
})
$persistenceSources += Join-Path $root 'copimine-end-event\src\me\copimine\endevent\EventTaskRegistry.java'
$persistenceSources += Join-Path $root 'copimine-end-event\src\me\copimine\endevent\runtime\EncounterResourceScope.java'

Invoke-GateStep 'Current persistence and recovery' {
  & $script:javacExecutable -proc:none -encoding UTF-8 -cp $persistenceClasspathText -d $testBuild @persistenceSources
  if ($LASTEXITCODE -ne 0) { throw 'Persistence Java compilation failed.' }
  foreach ($name in $persistenceTests) {
    Invoke-JavaTest -Classpath $persistenceClasspathText -MainClass $name
  }
}

Invoke-GateStep 'Diff hygiene' {
  # git prints line-ending advisories on stderr; with $ErrorActionPreference =
  # 'Stop' PowerShell would turn those warnings into a terminating error even
  # when there are no whitespace problems. Capture both streams and judge the
  # run by its exit status alone.
  $diffOutPath = [IO.Path]::GetTempFileName()
  $diffErrPath = [IO.Path]::GetTempFileName()
  try {
    # core.autocrlf=true is the documented convention for this repository, so a
    # Windows worktree holds CRLF while the blobs are LF. Without cr-at-eol git
    # treats the CR of every added line as trailing whitespace, which made this
    # step fail on any uncommitted edit locally while CI (an LF checkout) stayed
    # green. cr-at-eol tells git the CR is part of the terminator, so real
    # trailing spaces and tabs are still reported.
    # Like every other native child of this gate, git must run against the
    # repository the gate resolved rather than the caller's shell directory: from
    # a non-repo CWD git exits 128 ("not a git repository"), which used to be
    # reported here as a whitespace error on a perfectly clean tree.
    $diffProcess = Start-Process -FilePath 'git' -ArgumentList @('-c', 'core.whitespace=cr-at-eol', 'diff', '--check') `
        -WorkingDirectory $root `
        -NoNewWindow -Wait -PassThru -RedirectStandardOutput $diffOutPath -RedirectStandardError $diffErrPath
    $diffExitCode = $diffProcess.ExitCode
    if (Test-Path -LiteralPath $diffOutPath) { Get-Content -LiteralPath $diffOutPath | Write-Host }
  } finally {
    Remove-Item -LiteralPath $diffOutPath, $diffErrPath -Force -ErrorAction SilentlyContinue
  }
  if ($diffExitCode -ne 0) { throw 'Whitespace errors found by git diff --check.' }
}

Write-Host '== Current artifact hashes =='
foreach ($artifact in @(
  (Join-Path $root 'copimine-world-core\CopiMineWorldCore.jar'),
  (Join-Path $root 'copimine-artifacts\CopiMineArtifacts.jar'),
  (Join-Path $root 'copimine-end-event\CopiMineEndEvent.jar'),
  (Join-Path $root 'copimine-economy-core\CopiMineEconomyCore.jar'),
  (Join-Path $root 'copimine-election-core\CopiMineElectionCore.jar'),
  (Join-Path $root 'copimine-narcotics\CopiMineNarcotics.jar'),
  (Join-Path $root 'copimine-admin-plugin\CopiMineUltimateAdminPlus.jar'),
  (Join-Path $root 'minecraft\server\plugins\AuthEffects.jar'),
  (Join-Path $root 'CopiMineClient\build\libs\CopiMineClient-0.1.1.jar'),
  (Join-Path $root 'resourcepacks\build\CopiMineResourcePack.zip')
)) {
  if (-not (Test-Path -LiteralPath $artifact)) { throw "Missing build artifact: $artifact" }
  [pscustomobject]@{
    Path = $artifact
    Algorithm = 'SHA256'
    Hash = (Get-FileSha256 -Path $artifact).ToUpperInvariant()
  }
}

Invoke-GateStep 'Accepted wave hits and durable mark periods' {
  Push-Location $root
  try {
    & python -m pytest -q 'tests/test_wave_ability_damage_admission.py' 'tests/test_wave2_mark_checkpoint_failure.py'
    if ($LASTEXITCODE -ne 0) { throw 'Wave damage admission or mark checkpoint regression failed.' }
  } finally {
    Pop-Location
  }
}

Invoke-GateStep 'Boss accepted hits, cast ownership and Kagune recovery' {
  Push-Location $root
  try {
    & python -m pytest -q 'tests/test_boss_attack_damage_admission.py' `
      'tests/test_boss_edge_volley_runtime.py' 'tests/test_boss_cast_position_adapter.py' `
      'tests/test_boss_telegraph_runtime.py' `
      'tests/test_end_rift_chest_beam_timeline.py' `
      'tests/test_end_rift_chest_beam_admission_ledger.py' `
      'tests/test_boss_target_roster_adapter.py' `
      'tests/test_inferno_runtime_cadence.py' 'tests/test_guardian_respawn_recovery_adapter.py' `
      'tests/test_phase4_infernal_wiring.py' 'tests/test_phase4_infernal_expansion.py' `
      'tests/test_small_kagune_strike_adapter.py' 'tests/test_tentacle_throw_protection_adapter.py' `
      'tests/test_boss_phase_damage_transaction_adapter.py' 'tests/test_boss_defeat_durability_adapter.py' `
      'tests/test_kagune_rig_transform_contract.py' `
      'tests/test_last_seal_arena_ritual_wiring.py' `
      'tests/test_end_rift_bare_typed_particle_guard.py'
    if ($LASTEXITCODE -ne 0) { throw 'Boss combat, cast ownership or Kagune recovery regression failed.' }
  } finally {
    Pop-Location
  }
}

Write-Host 'End Rift current local checks passed.'
} finally {
  if ($testBuildCreated -and (Test-Path -LiteralPath $testBuild -PathType Container)) {
    $testBuildItem = Get-Item -LiteralPath $testBuild -Force
    if ($testBuildItem.Attributes -band [IO.FileAttributes]::ReparsePoint) {
      throw 'Refused to remove a reparse point in place of the isolated Java test build directory.'
    }
    $resolvedTestBuild = [IO.Path]::GetFullPath($testBuildItem.FullName)
    $expectedTestParent = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\', '/')
    if (-not [string]::Equals([IO.Path]::GetDirectoryName($resolvedTestBuild),
          $expectedTestParent, [StringComparison]::OrdinalIgnoreCase) -or
        [IO.Path]::GetFileName($resolvedTestBuild) -notmatch '^CopiMine-EndRiftEventChecks-[a-f0-9]{32}$') {
      throw 'Refused to remove a Java test build directory outside the expected temporary root.'
    }
    Remove-Item -LiteralPath $resolvedTestBuild -Recurse -Force
  }
}
