param([Parameter(Mandatory)][string]$JavaHome)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'DownloadPinnedArtifact.ps1')
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$profileDirectory = Join-Path $root 'tools/minecraft-26.3'
$profile = Get-Content -LiteralPath (Join-Path $profileDirectory 'profile.lock.json') -Raw | ConvertFrom-Json
$serverPluginLock = Get-Content -LiteralPath (Join-Path $profileDirectory 'server-plugins.lock.json') -Raw | ConvertFrom-Json
$pluginLockRows = @($serverPluginLock.modules) + @($serverPluginLock.unchangedBaseline)
$java = Join-Path $JavaHome 'bin/java.exe'
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) { throw 'JavaHome must contain bin/java.exe' }
$javaVersionOutputPath = [IO.Path]::Combine([IO.Path]::GetTempPath(), 'copimine-migration-build-java-version-' + [guid]::NewGuid().ToString('N') + '.stdout')
$javaVersionErrorPath = [IO.Path]::Combine([IO.Path]::GetTempPath(), 'copimine-migration-build-java-version-' + [guid]::NewGuid().ToString('N') + '.stderr')
try {
    $javaVersionProcess = Start-Process -FilePath $java -ArgumentList '--version' -NoNewWindow -Wait -PassThru -RedirectStandardOutput $javaVersionOutputPath -RedirectStandardError $javaVersionErrorPath
    $javaVersionExitCode = $javaVersionProcess.ExitCode
    $javaVersionText = [IO.File]::ReadAllText($javaVersionOutputPath) + [Environment]::NewLine +
        [IO.File]::ReadAllText($javaVersionErrorPath)
}
finally {
    if (Test-Path -LiteralPath $javaVersionOutputPath -PathType Leaf) { Remove-Item -LiteralPath $javaVersionOutputPath -Force }
    if (Test-Path -LiteralPath $javaVersionErrorPath -PathType Leaf) { Remove-Item -LiteralPath $javaVersionErrorPath -Force }
}
$javaVersion = ($javaVersionText -split '\r?\n' | Where-Object { -not [string]::IsNullOrWhiteSpace($_) } |
    Select-Object -First 1).Trim()
$javaMatch = [regex]::Match($javaVersion, '^(?:openjdk|java)(?: version)?\s+"?(?<version>\d+(?:\.\d+){1,3})')
if ($javaVersionExitCode -ne 0 -or -not $javaMatch.Success) { throw "Cannot read Java version: $javaVersion" }
$javaVersionValue = $javaMatch.Groups['version'].Value
$javaMajor = [int]($javaVersionValue.Split('.')[0])
if ($javaMajor -lt [int]$profile.minimumJava -or $javaMajor -ne [int]$profile.buildJavaMajor -or
    $javaVersionValue -cne [string]$profile.buildJavaVersion) {
    throw "Java $($profile.buildJavaVersion) is required for reproducible 26.3 plugin artifacts"
}

$toolchain = Join-Path $root 'build/minecraft-26.3/toolchain'
Assert-ProfileDirectoryDestination -Path $toolchain -Description 'migration build toolchain' -StopAt $root
New-Item -ItemType Directory -Path $toolchain -Force | Out-Null
Assert-ProfileDirectoryDestination -Path $toolchain -Description 'migration build toolchain' -StopAt $root
$archive = Join-Path $toolchain "gradle-$($profile.gradle.version)-bin.zip"
Assert-AtomicFileDestination -Path $archive -Description 'Gradle distribution archive' -StopAt $root
$gradleCacheValid = $false
if (Test-Path -LiteralPath $archive -PathType Leaf) {
    if ((Get-Item -LiteralPath $archive).Length -eq [long]$profile.gradle.size) {
        $gradleCacheValid = (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash.ToLowerInvariant() -eq $profile.gradle.sha256
    }
}
if (-not $gradleCacheValid) {
    Save-PinnedArtifact -Uri $profile.gradle.url -Destination $archive -Algorithm SHA256 `
        -ExpectedHash $profile.gradle.sha256 -ExpectedSize ([long]$profile.gradle.size) `
        -MaximumBytes ([long]$profile.gradle.size) -StopAt $root
}
$gradle = Join-Path $toolchain "gradle-$($profile.gradle.version)/bin/gradle.bat"
Install-PinnedToolArchive -Archive $archive -Algorithm SHA256 -ExpectedHash $profile.gradle.sha256 `
    -ExpectedSize ([long]$profile.gradle.size) -DestinationDirectory (Join-Path $toolchain "gradle-$($profile.gradle.version)") `
    -ExecutableRelativePath 'bin/gradle.bat' -StopAt $root
$voiceChatPlugin = @($serverPluginLock.modules | Where-Object { $_.pluginName -ceq 'voicechat' })
if ($voiceChatPlugin.Count -ne 1) { throw 'Exactly one pinned Paper Voice Chat plugin candidate is required for the admin API classpath' }
$voiceChatPlugin = $voiceChatPlugin[0]
if ($voiceChatPlugin.filename -cne 'voicechat-bukkit-2.6.27.jar' -or
    $voiceChatPlugin.sha512 -notmatch '^[0-9a-f]{128}$' -or
    [long]$voiceChatPlugin.size -le 0 -or
    $voiceChatPlugin.url -cnotmatch ('^https://cdn\.modrinth\.com/data/' + [regex]::Escape($voiceChatPlugin.projectId) + '/versions/' + [regex]::Escape($voiceChatPlugin.versionId) + '/')) {
    throw 'Pinned Paper Voice Chat API metadata is invalid'
}
$serverPluginCandidateDirectory = Join-Path $root 'build/minecraft-26.3/server-plugins'
Assert-ProfileDirectoryDestination -Path $serverPluginCandidateDirectory -Description 'server plugin candidate directory' -StopAt $root
New-Item -ItemType Directory -Path $serverPluginCandidateDirectory -Force | Out-Null
Assert-DirectoryTreeNoReparse -Path $serverPluginCandidateDirectory -Description 'server plugin candidate directory' -StopAt $root
$voiceChatApiCandidate = Join-Path $serverPluginCandidateDirectory $voiceChatPlugin.filename
Assert-AtomicFileDestination -Path $voiceChatApiCandidate -Description 'Paper Voice Chat API candidate' -StopAt $root
$voiceChatCandidateValid = $false
if (Test-Path -LiteralPath $voiceChatApiCandidate -PathType Leaf) {
    if ((Get-Item -LiteralPath $voiceChatApiCandidate).Length -eq [long]$voiceChatPlugin.size) {
        $voiceChatCandidateValid = (Get-FileHash -LiteralPath $voiceChatApiCandidate -Algorithm SHA512).Hash.ToLowerInvariant() -eq $voiceChatPlugin.sha512
    }
}
if (-not $voiceChatCandidateValid) {
    Save-PinnedArtifact -Uri $voiceChatPlugin.url -Destination $voiceChatApiCandidate -Algorithm SHA512 `
        -ExpectedHash $voiceChatPlugin.sha512 -ExpectedSize ([long]$voiceChatPlugin.size) `
        -MaximumBytes ([long]$voiceChatPlugin.size) -StopAt $root
}
$pluginOutputRoot = Join-Path $root 'build/minecraft-26.3/plugins'
Assert-DirectoryTreeNoReparse -Path $pluginOutputRoot -Description 'first-party plugin build output' -StopAt $root
$gradleProjectCache = Join-Path $root 'build/minecraft-26.3/gradle-project-cache/plugins'
$localProjectCache = Join-Path $profileDirectory '.gradle'
Reset-GeneratedDirectory -Path $pluginOutputRoot -Description 'first-party plugin build output' -StopAt $root
Reset-GeneratedDirectory -Path $gradleProjectCache -Description 'Gradle plugin project cache' -StopAt $root
Reset-GeneratedDirectory -Path $localProjectCache -Description 'Gradle plugin local cache' -StopAt $root
$previousJava = $env:JAVA_HOME
try {
    $env:JAVA_HOME = (Resolve-Path -LiteralPath $JavaHome).Path
    # Gradle is launched through the JDK's java.exe and the launcher JAR rather
    # than gradle.bat. javac writes ordinary notes/warnings ("uses or overrides
    # a deprecated API") to stderr; under $ErrorActionPreference = 'Stop' a
    # direct '&' invocation of the .bat shim turns the first of those into a
    # terminating NativeCommandError, so a successful build was reported as a
    # compile failure. Redirected streams keep that diagnostic text out of the
    # pipeline and the result is judged by the child's real exit code.
    $gradleOutputPath = [IO.Path]::Combine([IO.Path]::GetTempPath(), 'copimine-migration-build-' + [guid]::NewGuid().ToString('N') + '.stdout')
    $gradleErrorPath = [IO.Path]::Combine([IO.Path]::GetTempPath(), 'copimine-migration-build-' + [guid]::NewGuid().ToString('N') + '.stderr')
    $gradleLauncherJar = Join-Path $toolchain "gradle-$($profile.gradle.version)/lib/gradle-launcher-$($profile.gradle.version).jar"
    if (-not (Test-Path -LiteralPath $gradleLauncherJar -PathType Leaf)) { throw 'Pinned Gradle launcher JAR is missing from the migration toolchain' }
    $gradleExitCode = 1
    try {
        $gradleProcess = Start-Process -FilePath (Join-Path $env:JAVA_HOME 'bin/java.exe') `
            -ArgumentList @('-classpath', ('"' + $gradleLauncherJar + '"'), 'org.gradle.launcher.GradleMain',
                '--no-daemon', '--project-cache-dir', ('"' + $gradleProjectCache + '"'),
                '-p', ('"' + $profileDirectory + '"'), 'migrationPlugins', '--continue') `
            -NoNewWindow -Wait -PassThru -RedirectStandardOutput $gradleOutputPath -RedirectStandardError $gradleErrorPath
        $gradleExitCode = $gradleProcess.ExitCode
    } finally {
        foreach ($buildLogPath in @($gradleOutputPath, $gradleErrorPath)) {
            if (Test-Path -LiteralPath $buildLogPath -PathType Leaf) {
                Get-Content -LiteralPath $buildLogPath | ForEach-Object { Write-Host $_ }
                Remove-Item -LiteralPath $buildLogPath -Force -ErrorAction SilentlyContinue
            }
        }
    }
    if ($gradleExitCode -ne 0) { throw '26.3 plugin compilation failed; existing server plugins have not been replaced' }
    # Gradle can exit zero after --continue while a single module never wrote
    # its jar. The candidate directory was recreated empty above, therefore a
    # missing or zero-length candidate must fail here, where the reason is
    # obvious, instead of surfacing later as a digest mismatch for a file that
    # was never published. (Gradle's jar tasks close their output before the
    # child exits, so an immediate read is the honest one.)
    $requiredCandidates = @($pluginLockRows | Where-Object {
            $_.candidate -and $_.candidate.buildArtifact -like 'build/minecraft-26.3/plugins/jars/*' }).Count
    if ($requiredCandidates -le 0) {
        throw 'The server plugin lock pins no first-party 26.3 candidate, so the staging guard cannot be applied'
    }
    $pluginBuildDirectory = Split-Path -Parent $pluginOutputRoot
    $pluginCandidateJars = @(Get-ChildItem -Path $pluginBuildDirectory -Recurse -Filter '*-26.3.jar' -File |
        Where-Object { $_.DirectoryName -eq (Join-Path $pluginBuildDirectory 'plugins/jars') })
    if ($pluginCandidateJars.Count -lt $requiredCandidates) {
        throw ("26.3 plugin compilation produced " + $pluginCandidateJars.Count + " of " + $requiredCandidates +
            " pinned candidate jars in the staging directory")
    }
    foreach ($pluginCandidateJar in $pluginCandidateJars) {
        if ($pluginCandidateJar.Length -le 0) {
            throw ("26.3 plugin compilation produced an empty candidate: " + $pluginCandidateJar.FullName)
        }
    }
    Assert-DirectoryTreeNoReparse -Path $pluginOutputRoot -Description 'first-party plugin build output' -StopAt $root
    Assert-DirectoryTreeNoReparse -Path $gradleProjectCache -Description 'Gradle plugin project cache' -StopAt $root
    Assert-DirectoryTreeNoReparse -Path $localProjectCache -Description 'Gradle plugin local cache' -StopAt $root
} finally {
    $env:JAVA_HOME = $previousJava
}
