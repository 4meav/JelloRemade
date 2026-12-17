<#
.SYNOPSIS
  Packages a Jello release into launcher/dist/v<version>/: the launcher exe, the client jar, the bundled mods,
  their licences, jello-release.json and the release notes. Nothing is uploaded.

.EXAMPLE
  pwsh launcher/release/make-release.ps1 -Version 6.0.0-beta.1 -ClientJar build/libs/sigma-6.0.0.jar -ModsDir build/libs/mods

.NOTES
  - The launcher is built with JELLO_VERSION=<version> in its own target folder (target/dist), with every local
    path remapped (--remap-path-prefix) so no folder of the build machine ends up in the exe.
  - Before it finishes, every file in the release (and every file inside every jar, nested jars too) is searched
    for the user profile folder, the user name and the folder the checkouts live in, as text and as UTF-16.
    Those values are read from the environment when the script runs; the script fails if any is found.
  - Asset names are GitHub-safe ([A-Za-z0-9._-]); a mod file name with '+' keeps it as its install name (Jello's
    own list of bundled mods knows the jars by that name) and gets '-' in its asset name.
  - Install names: jello.jar for the client (the name the launcher has always used) and the bundled mods' own file
    names. The launcher records what it put in place and takes away a name the next release no longer has.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string] $Version,
    [Parameter(Mandatory)] [string] $ClientJar,
    [Parameter(Mandatory)] [string] $ModsDir,
    [string] $Minecraft = '26.3',
    # launcher/dist by default
    [string] $OutRoot,
    # Skip the cargo build and use this exe (for testing the packaging only).
    [string] $LauncherExe
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$launcherDir = Split-Path -Parent $PSScriptRoot           # launcher/
$repoRoot = Split-Path -Parent $launcherDir                # the checkout
if (-not $OutRoot) { $OutRoot = Join-Path $launcherDir 'dist' }

function Fail([string] $msg) { Write-Host "make-release: $msg" -ForegroundColor Red; exit 1 }
function Sha256([string] $path) { (Get-FileHash -Algorithm SHA256 -LiteralPath $path).Hash.ToLowerInvariant() }
function AssetName([string] $name) { $name -replace '[^A-Za-z0-9._-]', '-' }

if ($Version -notmatch '^\d+\.\d+\.\d+(-[0-9A-Za-z.]+)?$') { Fail "version '$Version' is not like 6.0.0 or 6.0.0-beta.1" }
$ClientJar = (Resolve-Path -LiteralPath $ClientJar).Path
$ModsDir = (Resolve-Path -LiteralPath $ModsDir).Path
$notesSrc = Join-Path $PSScriptRoot "notes/$Version.md"
if (-not (Test-Path -LiteralPath $notesSrc)) { Fail "no release notes at release/notes/$Version.md" }

# ---- what must never be in a release: read from this machine, now ------------------------------------------------
$profileDir = [Environment]::GetFolderPath('UserProfile')
$userName = [Environment]::UserName
$commonGit = (git -C $repoRoot rev-parse --path-format=absolute --git-common-dir).Trim()
$mainCheckout = Split-Path -Parent $commonGit              # the main checkout (worktrees live inside it)
$projectsDir = Split-Path -Parent $mainCheckout            # the folder the checkouts live in
$secrets = [System.Collections.Generic.List[string]]::new()
foreach ($s in @($profileDir, $userName, $projectsDir, $mainCheckout, $repoRoot)) {
    if ($s -and $s.Length -ge 3) {
        $secrets.Add($s); $secrets.Add($s.Replace('\', '/')); $secrets.Add($s.Replace('\', '\\'))
    }
}
$secrets = @($secrets | Sort-Object -Unique)

$latin1 = [Text.Encoding]::GetEncoding(28591)
# needles as Latin-1 strings: the UTF-8 bytes and the UTF-16LE bytes of each value
$needles = foreach ($s in $secrets) {
    $latin1.GetString([Text.Encoding]::UTF8.GetBytes($s))
    $latin1.GetString([Text.Encoding]::Unicode.GetBytes($s))
}

function Find-Secrets([byte[]] $bytes, [string] $where, [System.Collections.Generic.List[string]] $hits) {
    $text = $latin1.GetString($bytes)
    foreach ($n in $needles) {
        $i = $text.IndexOf($n, [StringComparison]::OrdinalIgnoreCase)
        if ($i -ge 0) {
            $count = 0; while ($i -ge 0) { $count++; $i = $text.IndexOf($n, $i + 1, [StringComparison]::OrdinalIgnoreCase) }
            # say which kind of value matched, never the value
            $hits.Add("$where : a local path or the user name ($count times)")
            return
        }
    }
    if ($bytes.Length -ge 4 -and $bytes[0] -eq 0x50 -and $bytes[1] -eq 0x4B -and $bytes[2] -eq 3 -and $bytes[3] -eq 4) {
        $ms = [IO.MemoryStream]::new($bytes)
        try {
            $zip = [IO.Compression.ZipArchive]::new($ms, [IO.Compression.ZipArchiveMode]::Read)
            foreach ($e in $zip.Entries) {
                if ($e.Length -eq 0) { continue }
                $buf = [IO.MemoryStream]::new()
                $st = $e.Open(); $st.CopyTo($buf); $st.Dispose()
                Find-Secrets $buf.ToArray() "$where!$($e.FullName)" $hits
            }
            $zip.Dispose()
        } catch {
            $hits.Add("$where : a zip that could not be read, so it could not be checked ($($_.Exception.Message))")
        }
    }
}

# ---- bundled mods ------------------------------------------------------------------------------------------------
$bundledJson = Join-Path $ModsDir 'bundled-mods.json'
if (-not (Test-Path -LiteralPath $bundledJson)) { Fail "no bundled-mods.json in $ModsDir (run gradlew bundledMods)" }
$bundled = Get-Content -LiteralPath $bundledJson -Raw | ConvertFrom-Json
# the launcher's per-profile switches (jello-core BUILTIN_MODS); a mod without one follows what it requires,
# and one with neither is always put in place
$modsRs = Get-Content -LiteralPath (Join-Path $launcherDir 'crates/jello-core/src/mods.rs') -Raw
$switchBlock = [regex]::Match($modsRs, 'BUILTIN_MODS:[^=]*=\s*\[(?s)(.*?)\];').Groups[1].Value
$switches = @([regex]::Matches($switchBlock, 'key:\s*"([a-z0-9_]+)"') | ForEach-Object { $_.Groups[1].Value })
if ($switches.Count -eq 0) { Fail 'could not read BUILTIN_MODS from jello-core/src/mods.rs' }

# ---- the launcher --------------------------------------------------------------------------------------------------
$exeName = "jello-launcher-$Version-windows-x64.exe"
if (-not $LauncherExe) {
    $cargoHome = if ($env:CARGO_HOME) { $env:CARGO_HOME } else { Join-Path $profileDir '.cargo' }
    $rustupHome = if ($env:RUSTUP_HOME) { $env:RUSTUP_HOME } else { Join-Path $profileDir '.rustup' }
    $targetDir = Join-Path $launcherDir 'target/dist'
    # later mappings win, so the general ones go first
    $maps = @(
        @($profileDir, 'home'),
        @($projectsDir, 'src'),
        @($mainCheckout, 'jello'),
        @($repoRoot, 'jello'),
        @($rustupHome, 'rustup'),
        @($cargoHome, 'cargo')
    )
    $flags = foreach ($m in $maps) { "--remap-path-prefix=$($m[0])=$($m[1])" }
    # only the pdb's file name in the exe, not its folder
    $flags += '-Clink-arg=/PDBALTPATH:%_PDB%'
    $saved = @{ JELLO_VERSION = $env:JELLO_VERSION; CARGO_ENCODED_RUSTFLAGS = $env:CARGO_ENCODED_RUSTFLAGS; CARGO_TARGET_DIR = $env:CARGO_TARGET_DIR; RUSTFLAGS = $env:RUSTFLAGS }
    try {
        $env:JELLO_VERSION = $Version
        $env:RUSTFLAGS = $null
        $env:CARGO_ENCODED_RUSTFLAGS = $flags -join [char]0x1f
        $env:CARGO_TARGET_DIR = $targetDir
        Write-Host "make-release: building the launcher $Version"
        & cargo build --release --offline --locked -p jello-launcher --manifest-path (Join-Path $launcherDir 'Cargo.toml')
        if ($LASTEXITCODE -ne 0) { Fail 'cargo build failed' }
    } finally {
        foreach ($k in $saved.Keys) { Set-Item "env:$k" -Value $saved[$k] -ErrorAction SilentlyContinue; if ($null -eq $saved[$k]) { Remove-Item "env:$k" -ErrorAction SilentlyContinue } }
    }
    $LauncherExe = Join-Path $targetDir 'release/jello-launcher.exe'
}
if (-not (Test-Path -LiteralPath $LauncherExe)) { Fail "no launcher exe at $LauncherExe" }

# ---- assemble ------------------------------------------------------------------------------------------------------
$out = Join-Path $OutRoot "v$Version"
if (Test-Path -LiteralPath $out) { Remove-Item -LiteralPath $out -Recurse -Force }
New-Item -ItemType Directory -Path $out | Out-Null

Copy-Item -LiteralPath $LauncherExe -Destination (Join-Path $out $exeName)

$client = [System.Collections.Generic.List[object]]::new()
$jarAsset = "jello-$Version.jar"
Copy-Item -LiteralPath $ClientJar -Destination (Join-Path $out $jarAsset)
$client.Add([ordered]@{ asset = $jarAsset; install = 'jello.jar'; mod = $null; sha256 = (Sha256 (Join-Path $out $jarAsset)); size = (Get-Item (Join-Path $out $jarAsset)).Length })

$licenseDir = Join-Path $repoRoot 'libs/licenses'
$licenses = [System.Collections.Generic.HashSet[string]]::new()
foreach ($m in $bundled.mods) {
    $src = Join-Path $ModsDir $m.file
    if (-not (Test-Path -LiteralPath $src)) { Fail "bundled-mods.json lists $($m.file), which is not in $ModsDir" }
    $sha = Sha256 $src
    if ($sha -ne $m.sha256) { Fail "$($m.file) does not match the SHA-256 in bundled-mods.json" }
    $asset = AssetName $m.file
    Copy-Item -LiteralPath $src -Destination (Join-Path $out $asset)
    $key = if ($switches -contains $m.id) { $m.id } elseif ($m.requires -and @($m.requires).Count -gt 0 -and $switches -contains @($m.requires)[0]) { @($m.requires)[0] } else { $null }
    $client.Add([ordered]@{ asset = $asset; install = $m.file; mod = $key; sha256 = $sha; size = (Get-Item $src).Length })
    if ($m.licenseFile) { [void]$licenses.Add($m.licenseFile) }
    if ($m.license -match 'LGPL|GPL') { [void]$licenses.Add('GPL-3.0.txt') }
}
[void]$licenses.Add('BUNDLED-MODS.md')
foreach ($l in $licenses) {
    $src = Join-Path $licenseDir $l
    if (-not (Test-Path -LiteralPath $src)) { Fail "licence file $l is not in libs/licenses" }
    Copy-Item -LiteralPath $src -Destination (Join-Path $out (AssetName $l))
}

$manifest = [ordered]@{ schema = 'jello-release/1'; version = $Version; minecraft = $Minecraft; client = $client }
$manifestPath = Join-Path $out 'jello-release.json'
[IO.File]::WriteAllText($manifestPath, ($manifest | ConvertTo-Json -Depth 5) + "`n", [Text.UTF8Encoding]::new($false))

# GitHub publishes a digest for every asset; these two are also checked when it does not
foreach ($f in @($exeName, 'jello-release.json')) {
    $p = Join-Path $out $f
    [IO.File]::WriteAllText("$p.sha256", "$(Sha256 $p)  $f`n", [Text.UTF8Encoding]::new($false))
}
Copy-Item -LiteralPath $notesSrc -Destination (Join-Path $out 'release-notes.md')

# ---- checks --------------------------------------------------------------------------------------------------------
$files = Get-ChildItem -LiteralPath $out -File
foreach ($f in $files) {
    if ($f.Name -match 'sigma') { Fail "asset name $($f.Name) says sigma" }
    if ($f.Name -cnotmatch '^[A-Za-z0-9._-]+$') { Fail "asset name $($f.Name) has characters GitHub would change" }
}
$hits = [System.Collections.Generic.List[string]]::new()
foreach ($f in $files) {
    Write-Host "make-release: checking $($f.Name)"
    Find-Secrets ([IO.File]::ReadAllBytes($f.FullName)) $f.Name $hits
}
if ($hits.Count -gt 0) {
    $hits | ForEach-Object { Write-Host "  $_" -ForegroundColor Red }
    Remove-Item -LiteralPath $out -Recurse -Force
    Fail "$($hits.Count) file(s) contain a local path or the user name; the release folder was deleted"
}

Write-Host ''
Write-Host "make-release: v$Version is in $out" -ForegroundColor Green
$files | Sort-Object Name | ForEach-Object { '{0,-52} {1,12:N0}  {2}' -f $_.Name, $_.Length, (Sha256 $_.FullName) }
