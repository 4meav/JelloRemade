<#
.SYNOPSIS
  Packages one Jello version as two GitHub releases, into launcher/dist/:
  - launcher-v<version>/: the launcher exe (its only asset) and release-notes.md;
  - client-v<version>/: the client jar, jello-release.json, compatible-mods.json and release-notes.md.
  Nothing is uploaded, and no file by other authors is in either folder.

.EXAMPLE
  pwsh launcher/release/make-release.ps1 -Version 6.0.0-beta.1 -ClientJar build/libs/sigma-6.0.0.jar -ModsDir build/libs/mods

.EXAMPLE
  pwsh launcher/release/make-release.ps1 -Version 6.0.0-beta.5 -ClientJar build/libs/sigma-6.0.0.jar -ModsDir build/libs/mods -WithCi
  Also the Mac and Linux launchers (dmg, zip, AppImage, tar.gz) from the CI run of this commit that was started by
  hand with this version: gh workflow run launcher.yml --ref <branch> -f version=6.0.0-beta.5

.EXAMPLE
  pwsh launcher/release/make-release.ps1 -Data -Version 6.0.0-beta.6 -Revision 4 -Previous jello-data.json
  A revision of the Jello data (the release tagged "data"), into launcher/dist/data-r<revision>/: jello-data.json and
  its part files, from release/data/ and both apps' language files. -Version is the oldest launcher and client the
  language packs are for. -Previous is the live index (gh release download data -p jello-data.json), so a part that
  did not change keeps its date. Nothing is uploaded: the gh commands are printed.

.EXAMPLE
  pwsh launcher/release/make-release.ps1 -Version 6.0.0-beta.2.1 -LauncherOnly
  A launcher update on its own: only launcher-v<version>/ (and only notes/launcher-<version>.md is needed). The
  client stays at its last release.

.NOTES
  - The launcher is built with JELLO_VERSION=<version> in its own target folder (target/dist), with every local
    path remapped (--remap-path-prefix) so no folder of the build machine ends up in the exe.
  - launcher-v<version>/ also gets jello-launcher.json (schema jello-launcher/1): which file is for which system,
    chip and kind of install. With -WithCi the Mac and Linux files are downloaded with the GitHub CLI from the
    newest successful hand-started run of .github/workflows/launcher.yml for this commit (or -CiRun), and each must
    match the SHA-256 the run wrote and be built as this version.
  - jello-release.json (schema jello-release/2) names the jar (installed as jello.jar), the Minecraft version
    (-Minecraft, 26.4.1 by default), the oldest launcher that can install this client (-LauncherMin, by default this
    version) and compatible-mods.json with its SHA-256. One client release is for one Minecraft version: launchers
    from 6.0.0-beta.5 pick the newest release for each profile's version, so a 26.3 fix can still ship after a 26.4.1
    release (-Minecraft 26.3). Older launchers don't look at the version, so a client for any Minecraft but 26.3
    needs -LauncherMin 6.0.0-beta.5 or newer; the script fails otherwise.
  - compatible-mods.json (schema jello-addons/1) lists the add-ons in -ModsDir's bundled-mods.json, each with its
    authors' own download address (release/addon-sources-<minecraft>.json, else release/addon-sources.json; a list
    that names its "minecraft" must name -Minecraft), size and SHA-256. Every address is downloaded once
    and must give exactly the bytes whose SHA-256 is in bundled-mods.json and libs/<file>.sha256; the script fails
    otherwise. -SkipAddonCheck skips the downloads (offline packaging tests only) and says so.
  - compatible-mods.json also lists, under "libraries", the Java libraries the client needs on the game's classpath
    (release/library-sources.json: MinecraftAuth and the lenni0451 libraries, which the Jello jar no longer nests).
    Each address is Maven Central's for its Maven name and must give exactly the size in the source list and the
    SHA-256 in libs/<artifact>-<version>.jar.sha256, checked like the add-ons (and skipped with them).
  - The client jar must have been built as -Version (gradlew build -PjelloRelease=<version>): its
    META-INF/jello/release.txt must say -Version, since the client reads its own version there for the Jello data.
  - -Data (schema jello-data/1, PLAN of the online data): one part per release/data/addons/<minecraft>.json (the
    compatible-mods.json of that Minecraft version, its client_min in release/data/data.json), plugins.json (the
    client's plugin store, schema jello-plugins/1), news.json, notices.json, the client's assets/sigma/jello/server-rules.json and every language but English of the launcher
    (crates/jello-launcher/locales) and the client (src/main/resources/assets/sigma/i18n), each with its done and
    reviewed percentages counted as the apps count them. Part files are named with the revision (news.r4.json) and
    copied byte for byte.
  - Before it finishes, every file (and every file inside every jar, nested jars too) is searched for the user
    profile folder, the user name and the folder the checkouts live in, as text and as UTF-16. Those values are
    read from the environment when the script runs; the script fails if any is found.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string] $Version,
    # needed unless -LauncherOnly
    [string] $ClientJar,
    # build/libs/mods: only its bundled-mods.json is read (the add-ons' names, versions, hashes and licences)
    [string] $ModsDir,
    [string] $Minecraft = '26.4.1',
    # The oldest launcher that can install this client; this version by default.
    [string] $LauncherMin,
    # launcher/dist by default
    [string] $OutRoot,
    # Skip the cargo build and use this exe (for testing the packaging only).
    [string] $LauncherExe,
    [switch] $SkipAddonCheck,
    # package the launcher alone (no client release)
    [switch] $LauncherOnly,
    # add the Mac and Linux launchers from CI (needs gh, signed in)
    [switch] $WithCi,
    # the CI run to take them from (its number); by default the newest fitting one
    [string] $CiRun,
    # build a revision of the Jello data instead (release/data/), see the notes
    [switch] $Data,
    # -Data: the revision to build (the live one + 1)
    [int] $Revision,
    # -Data: the live jello-data.json, for the dates of parts that did not change
    [string] $Previous
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$launcherDir = Split-Path -Parent $PSScriptRoot           # launcher/
$repoRoot = Split-Path -Parent $launcherDir                # the checkout
if (-not $OutRoot) { $OutRoot = Join-Path $launcherDir 'dist' }
if (-not $LauncherMin) { $LauncherMin = $Version }

function Fail([string] $msg) { Write-Host "make-release: $msg" -ForegroundColor Red; exit 1 }
function Sha256([string] $path) { (Get-FileHash -Algorithm SHA256 -LiteralPath $path).Hash.ToLowerInvariant() }
function Write-Json([object] $value, [string] $path) { [IO.File]::WriteAllText($path, ($value | ConvertTo-Json -Depth 6) + "`n", [Text.UTF8Encoding]::new($false)) }

$semver = '^\d+\.\d+\.\d+(-[0-9A-Za-z.]+)?$'
if ($Version -notmatch $semver) { Fail "version '$Version' is not like 6.0.0 or 6.0.0-beta.1" }
if ($LauncherMin -notmatch $semver) { Fail "launcher version '$LauncherMin' is not like 6.0.0 or 6.0.0-beta.1" }
if ($Minecraft -notmatch '^\d+(\.\d+){1,2}$') { Fail "Minecraft version '$Minecraft' is not like 26.4.1" }

# -1, 0 or 1, like the launcher's version_cmp: numbers part by part, a pre-release below its release
function Compare-Version([string] $a, [string] $b) {
    $pa = $a.Split('+')[0].Split('-', 2); $pb = $b.Split('+')[0].Split('-', 2)
    $na = @($pa[0].Split('.') | ForEach-Object { [long]$_ }); $nb = @($pb[0].Split('.') | ForEach-Object { [long]$_ })
    for ($i = 0; $i -lt [Math]::Max($na.Count, $nb.Count); $i++) {
        $x = if ($i -lt $na.Count) { $na[$i] } else { 0 }; $y = if ($i -lt $nb.Count) { $nb[$i] } else { 0 }
        if ($x -ne $y) { return [Math]::Sign($x - $y) }
    }
    if ($pa.Count -eq 1 -and $pb.Count -eq 1) { return 0 }
    if ($pa.Count -eq 1) { return 1 }
    if ($pb.Count -eq 1) { return -1 }
    $sa = $pa[1].Split('.'); $sb = $pb[1].Split('.')
    for ($i = 0; $i -lt [Math]::Max($sa.Count, $sb.Count); $i++) {
        if ($i -ge $sa.Count) { return -1 }; if ($i -ge $sb.Count) { return 1 }
        $x = 0L; $y = 0L
        $c = if ([long]::TryParse($sa[$i], [ref]$x) -and [long]::TryParse($sb[$i], [ref]$y)) { [Math]::Sign($x - $y) } else { [Math]::Sign([string]::CompareOrdinal($sa[$i], $sb[$i])) }
        if ($c -ne 0) { return $c }
    }
    return 0
}
if (-not $LauncherOnly -and $Minecraft -ne '26.3' -and (Compare-Version $LauncherMin '6.0.0-beta.5') -lt 0) {
    Fail "a client for Minecraft $Minecraft needs -LauncherMin 6.0.0-beta.5 or newer: older launchers would install it into 26.3 profiles"
}
$kinds = if ($Data) { @() } elseif ($LauncherOnly) { @('launcher') } else { @('launcher', 'client') }
if (-not $LauncherOnly -and -not $Data) {
    if (-not $ClientJar -or -not $ModsDir) { Fail '-ClientJar and -ModsDir are needed (or -LauncherOnly)' }
    $ClientJar = (Resolve-Path -LiteralPath $ClientJar).Path
    $ModsDir = (Resolve-Path -LiteralPath $ModsDir).Path
}
$notes = @{}
foreach ($kind in $kinds) {
    $p = Join-Path $PSScriptRoot "notes/$kind-$Version.md"
    if (-not (Test-Path -LiteralPath $p)) { Fail "no release notes at release/notes/$kind-$Version.md" }
    $notes[$kind] = $p
}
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

if ($Data) {
    # ---- the Jello data: one revision, built here, never uploaded ---------------------------------------------------
    if ($Revision -lt 1) { Fail '-Data needs -Revision (the live revision + 1)' }
    $repo = '4meav/JelloRemade'
    $src = Join-Path $PSScriptRoot 'data'
    $today = [DateTime]::UtcNow.ToString('yyyy-MM-dd')
    $out = Join-Path $OutRoot "data-r$Revision"
    if (Test-Path -LiteralPath $out) { Remove-Item -LiteralPath $out -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $utf8 = [Text.UTF8Encoding]::new($false, $true)
    function Read-Json([string] $path) {
        try { $utf8.GetString([IO.File]::ReadAllBytes($path)) | ConvertFrom-Json -AsHashtable -DateKind String } catch { Fail "$path is not JSON in UTF-8 ($($_.Exception.Message))" }
    }
    # the live index: a part whose bytes are the same keeps the day it last changed
    $before = @{}
    if ($Previous) {
        $prev = Read-Json (Resolve-Path -LiteralPath $Previous).Path
        if ($prev.schema -ne 'jello-data/1') { Fail "$Previous is not a jello-data/1 index" }
        if ([int]$prev.revision -ge $Revision) { Fail "the live index is revision $($prev.revision): -Revision must be higher" }
        # index, not dot: a part has only its kind's fields, and strict mode refuses a missing one
        foreach ($q in $prev.parts) { $before["$($q['kind'])|$($q['minecraft'])|$($q['app'])|$($q['tag'])|$($q['sha256'])"] = [string]$q['changed'] }
    } else {
        Write-Host 'make-release: no -Previous index: every part is dated today' -ForegroundColor Yellow
    }
    $parts = [System.Collections.Generic.List[object]]::new()
    # copy a source file as a part named with the revision; extra: the part's own fields (kind first)
    function Add-Part([string] $from, [string] $file, [System.Collections.Specialized.OrderedDictionary] $extra) {
        if ($file -cnotmatch '^[A-Za-z0-9._-]+\.json$' -or $file -eq 'jello-data.json') { Fail "part name $file is not a plain file name" }
        $dest = Join-Path $out $file
        Copy-Item -LiteralPath $from -Destination $dest
        $sha = Sha256 $dest
        $size = (Get-Item -LiteralPath $dest).Length
        if ($size -gt 4MB) { Fail "$file is over 4 MB, which the apps refuse" }
        $key = "$($extra.kind)|$($extra['minecraft'])|$($extra['app'])|$($extra['tag'])|$sha"
        $extra.file = $file; $extra.sha256 = $sha; $extra.size = $size
        $extra.changed = if ($before.ContainsKey($key)) { $before[$key] } else { $today }
        $parts.Add($extra)
    }
    # a news or notice link goes to the project's own pages, or nowhere
    function Test-Link([string] $link, [string] $where) {
        if ($link -and -not $link.StartsWith("https://github.com/$repo/")) { Fail "$where : link $link is not a page of github.com/$repo" }
    }

    # add-on lists, one per Minecraft version
    $mins = (Read-Json (Join-Path $src 'data.json')).client_min
    foreach ($f in Get-ChildItem -LiteralPath (Join-Path $src 'addons') -Filter '*.json' | Sort-Object Name) {
        $mc = $f.BaseName
        if ($mc -notmatch '^\d+(\.\d+){1,2}$') { Fail "release/data/addons/$($f.Name): the name is not a Minecraft version" }
        $list = Read-Json $f.FullName
        if ($list.schema -ne 'jello-addons/1' -or $list.minecraft -ne $mc) { Fail "release/data/addons/$($f.Name) is not a jello-addons/1 list for Minecraft $mc" }
        foreach ($m in @($list.mods) + @($list['plugins'] | Where-Object { $_ })) {
            if ($m.sha256 -notmatch '^[0-9a-f]{64}$' -or [long]$m.size -le 0 -or -not ([string]$m.url).StartsWith('https://')) { Fail "release/data/addons/$($f.Name): $($m.id) has no https address, size or SHA-256" }
        }
        if (-not $mins -or -not $mins.ContainsKey($mc) -or $mins[$mc] -notmatch $semver) { Fail "release/data/data.json names no client_min for Minecraft $mc" }
        Add-Part $f.FullName "addons-$mc.r$Revision.json" ([ordered]@{ kind = 'addons'; minecraft = $mc; client_min = $mins[$mc] })
    }
    # the client's plugin store: the checks of its StoreListing, and a plugin the add-on list has too is the same file there
    $store = Read-Json (Join-Path $src 'plugins.json')
    if ($store.schema -ne 'jello-plugins/1') { Fail 'release/data/plugins.json is not jello-plugins/1' }
    foreach ($p in @($store.plugins)) {
        $where = "release/data/plugins.json: $($p['id']) $($p['version'])"
        foreach ($k in 'id', 'title', 'summary', 'author', 'version', 'minecraft', 'plugin_api', 'file', 'url', 'sha256', 'size', 'license', 'page') {
            if (-not $p[$k]) { Fail "$where has no $k" }
        }
        if ($p.sha256 -cnotmatch '^[0-9a-f]{64}$' -or [long]$p.size -le 0 -or [long]$p.size -gt 32MB) { Fail "$where has no SHA-256, or a size the client refuses" }
        if ($p.file -cnotmatch '^[A-Za-z0-9][A-Za-z0-9._+()-]*\.jar$') { Fail "$where : file name $($p.file) is not a plain jar name" }
        if ($p.url -cnotmatch '^https://(cdn\.modrinth\.com/data/|github\.com/[^/]+/[^/]+/releases/download/)[^?#@\\ ]+$') { Fail "$where : $($p.url) is not an address the client downloads from" }
        $listFile = Join-Path $src "addons/$($p.minecraft).json"
        if (-not (Test-Path -LiteralPath $listFile)) { Fail "$where is for Minecraft $($p.minecraft), which has no add-on list" }
        foreach ($m in @((Read-Json $listFile)['plugins'] | Where-Object { $_ -and $_.id -eq $p.id -and $_.version -eq $p.version })) {
            if ($m.file -ne $p.file -or $m.url -ne $p.url -or $m.sha256 -ne $p.sha256 -or [long]$m.size -ne [long]$p.size) { Fail "$where is another file in $(Split-Path -Leaf $listFile)" }
        }
    }
    Add-Part (Join-Path $src 'plugins.json') "plugins.r$Revision.json" ([ordered]@{ kind = 'plugins' })
    # What's new
    $news = Read-Json (Join-Path $src 'news.json')
    if ($news.schema -ne 'jello-news/1' -or -not $news.id -or -not $news.headline.en -or -not $news.text.en) { Fail 'release/data/news.json is not jello-news/1 with an id and English headline and text' }
    Test-Link $news.link 'news.json'
    Add-Part (Join-Path $src 'news.json') "news.r$Revision.json" ([ordered]@{ kind = 'news' })
    # notices and pulled versions
    $notices = Read-Json (Join-Path $src 'notices.json')
    if ($notices.schema -ne 'jello-notices/1') { Fail 'release/data/notices.json is not jello-notices/1' }
    foreach ($n in @($notices.notices)) {
        if (-not $n.id -or $n.level -notin 'info', 'warning' -or -not $n.title.en) { Fail "notices.json: notice '$($n.id)' needs an id, level info or warning, and an English title" }
        Test-Link $n.link "notices.json $($n.id)"
    }
    foreach ($q in @($notices.pulled)) {
        if ($q.app -notin 'client', 'launcher' -or $q.version -notmatch $semver) { Fail "notices.json: pulled '$($q.app) $($q.version)' is not a client or launcher version" }
    }
    Add-Part (Join-Path $src 'notices.json') "notices.r$Revision.json" ([ordered]@{ kind = 'notices' })
    # the client's server rules
    $rulesFile = Join-Path $repoRoot 'src/main/resources/assets/sigma/jello/server-rules.json'
    $rules = Read-Json $rulesFile
    if ([int]$rules.revision -lt 1) { Fail 'server-rules.json has no revision' }
    Add-Part $rulesFile "server-rules.r$Revision.json" ([ordered]@{ kind = 'server_rules'; revision = [int]$rules.revision })
    # language packs: what each app shows as done (keys English has) and reviewed (still matching the English reviewed)
    function Get-EnglishHash([string] $text) {
        [uint64] $h = 0x811c9dc5
        foreach ($b in [Text.Encoding]::UTF8.GetBytes($text)) { $h = (($h -bxor $b) * 0x01000193) -band 0xffffffff }
        '{0:x8}' -f $h
    }
    foreach ($app in @(@('launcher', (Join-Path $launcherDir 'crates/jello-launcher/locales')), @('client', (Join-Path $repoRoot 'src/main/resources/assets/sigma/i18n')))) {
        $name, $dir = $app
        $en = Read-Json (Join-Path $dir 'en.json')
        $total = [Math]::Max($en.Count, 1)
        foreach ($f in Get-ChildItem -LiteralPath $dir -Filter '*.json' | Where-Object { $_.Name -ne 'en.json' } | Sort-Object Name) {
            $tag = $f.BaseName
            $words = Read-Json $f.FullName
            foreach ($k in $words.Keys) { if ($words[$k] -isnot [string]) { Fail "$name $($f.Name): $k is not text" } }
            $statusFile = Join-Path $dir "status/$tag.json"
            $reviewed = if (Test-Path -LiteralPath $statusFile) { (Read-Json $statusFile).reviewed } else { $null }
            $present = @($en.Keys | Where-Object { $words.ContainsKey($_) }).Count
            $checked = if ($reviewed) { @($reviewed.Keys | Where-Object { $words.ContainsKey($_) -and $en.ContainsKey($_) -and (Get-EnglishHash $en[$_]) -eq $reviewed[$_] }).Count } else { 0 }
            Add-Part $f.FullName "lang-$name-$tag.r$Revision.json" ([ordered]@{
                kind = 'lang'; app = $name; tag = $tag; app_min = $Version
                done = [int][Math]::Min(100, [Math]::Floor($present * 100 / $total)); reviewed = [int][Math]::Min(100, [Math]::Floor($checked * 100 / $total))
            })
        }
    }
    $index = [ordered]@{ schema = 'jello-data/1'; revision = $Revision; published = $today; parts = $parts }
    Write-Json $index (Join-Path $out 'jello-data.json')
    if ((Get-Item -LiteralPath (Join-Path $out 'jello-data.json')).Length -gt 256KB) { Fail 'jello-data.json is over 256 KB, which the apps refuse' }

    # the same checks as a release: plain names, no local path or user name in any file
    $hits = [System.Collections.Generic.List[string]]::new()
    foreach ($f in Get-ChildItem -LiteralPath $out -File) {
        if ($f.Name -cnotmatch '^[A-Za-z0-9._-]+$') { Fail "file name $($f.Name) has characters GitHub would change" }
        Find-Secrets ([IO.File]::ReadAllBytes($f.FullName)) "data-r$Revision/$($f.Name)" $hits
    }
    if ($hits.Count -gt 0) {
        $hits | ForEach-Object { Write-Host "  $_" -ForegroundColor Red }
        Remove-Item -LiteralPath $out -Recurse -Force
        Fail "$($hits.Count) file(s) contain a local path or the user name; the data folder was deleted"
    }
    Write-Host ''
    Write-Host "make-release: Jello data revision $Revision is in $out ($($parts.Count) parts)" -ForegroundColor Green
    Get-ChildItem -LiteralPath $out -File | Sort-Object Name | ForEach-Object { '  {0,-40} {1,10:N0}  {2}' -f $_.Name, $_.Length, (Sha256 $_.FullName) }
    Write-Host ''
    Write-Host 'To publish it (only with the OK for this revision): the parts first, the index last.'
    Write-Host "  gh release view data --repo $repo *> `$null; if (`$LASTEXITCODE -ne 0) { gh release create data --repo $repo --title 'Jello data' --notes 'Add-on lists, the plugin store, news, notices, server rules and language packs for the Jello launcher and client.' --latest=false }"
    Write-Host "  gh release upload data --repo $repo $((($parts | ForEach-Object { '"' + (Join-Path $out $_.file) + '"' }) -join ' '))"
    Write-Host "  gh release upload data --repo $repo `"$(Join-Path $out 'jello-data.json')`" --clobber"
    Write-Host 'Then the parts of the revisions before the previous one (the previous stays until the next):'
    Write-Host "  gh release view data --repo $repo --json assets --jq '.assets[].name' | Where-Object { `$_ -match '\.r(\d+)\.json`$' -and [int]`$Matches[1] -lt $($Revision - 1) } | ForEach-Object { gh release delete-asset data `$_ --repo $repo --yes }"
    exit 0
}

if (-not $LauncherOnly) {
    # ---- the client jar: built as this version ---------------------------------------------------------------------
    $jarZip = [IO.Compression.ZipFile]::OpenRead($ClientJar)
    try {
        $entry = $jarZip.GetEntry('META-INF/jello/release.txt')
        $built = if ($entry) { $r = [IO.StreamReader]::new($entry.Open()); try { $r.ReadToEnd().Trim() } finally { $r.Dispose() } } else { $null }
    } finally { $jarZip.Dispose() }
    if (-not $built) { Fail "$(Split-Path -Leaf $ClientJar) has no META-INF/jello/release.txt: build it with gradlew build -PjelloRelease=$Version" }
    if ($built -ne $Version) { Fail "$(Split-Path -Leaf $ClientJar) was built as $built, not ${Version}: build it with gradlew build -PjelloRelease=$Version" }

    # ---- add-ons -------------------------------------------------------------------------------------------------------
    $bundledJson = Join-Path $ModsDir 'bundled-mods.json'
    if (-not (Test-Path -LiteralPath $bundledJson)) { Fail "no bundled-mods.json in $ModsDir (run gradlew bundledMods)" }
    $bundled = Get-Content -LiteralPath $bundledJson -Raw | ConvertFrom-Json
    # each Minecraft version has its own add-on list: addon-sources-<minecraft>.json, else addon-sources.json
    $sourcesFile = Join-Path $PSScriptRoot "addon-sources-$Minecraft.json"
    if (-not (Test-Path -LiteralPath $sourcesFile)) { $sourcesFile = Join-Path $PSScriptRoot 'addon-sources.json' }
    $sourcesJson = Get-Content -LiteralPath $sourcesFile -Raw | ConvertFrom-Json
    if ($sourcesJson.PSObject.Properties['minecraft'] -and $sourcesJson.minecraft -ne $Minecraft) {
        Fail "$(Split-Path -Leaf $sourcesFile) is for Minecraft $($sourcesJson.minecraft), not $Minecraft"
    }
    $sources = $sourcesJson.mods
    # the launcher's per-profile switches (jello-core BUILTIN_MODS); a mod without one follows what it requires,
    # and one with neither is always put in place
    $modsRs = Get-Content -LiteralPath (Join-Path $launcherDir 'crates/jello-core/src/mods.rs') -Raw
    $switchBlock = [regex]::Match($modsRs, 'BUILTIN_MODS:[^=]*=\s*\[(?s)(.*?)\];').Groups[1].Value
    $switches = @([regex]::Matches($switchBlock, 'key:\s*"([a-z0-9_]+)"') | ForEach-Object { $_.Groups[1].Value })
    if ($switches.Count -eq 0) { Fail 'could not read BUILTIN_MODS from jello-core/src/mods.rs' }

    $addons = [System.Collections.Generic.List[object]]::new()
    foreach ($m in $bundled.mods) {
        $src = $sources.PSObject.Properties[$m.id]
        if (-not $src) { Fail "release/$(Split-Path -Leaf $sourcesFile) has no download for $($m.id)" }
        $src = $src.Value
        $url = if ($src.PSObject.Properties['url']) { $src.url } else { "https://cdn.modrinth.com/data/$($src.modrinth[0])/versions/$($src.modrinth[1])/$([uri]::EscapeDataString($m.file))" }
        $pinned = Join-Path $repoRoot "libs/$($m.file).sha256"
        if (-not (Test-Path -LiteralPath $pinned)) { Fail "no libs/$($m.file).sha256 to check $($m.id) against" }
        $pinnedSha = ((Get-Content -LiteralPath $pinned -Raw).Trim() -split '\s+')[0].ToLowerInvariant()
        if ($pinnedSha -ne $m.sha256) { Fail "$($m.file): bundled-mods.json and libs/$($m.file).sha256 disagree" }
        $key = if ($switches -contains $m.id) { $m.id } elseif ($m.requires -and @($m.requires).Count -gt 0 -and $switches -contains @($m.requires)[0]) { @($m.requires)[0] } else { $null }
        $addons.Add([ordered]@{ id = $m.id; title = $m.title; version = $m.version; file = $m.file; url = $url; sha256 = $m.sha256; size = [long]$m.size; license = $m.license; page = $m.homepage; switch = $key })
    }

    # ---- libraries: Maven Central, at the path of each Maven name (the launcher accepts no other address) ------------
    # a part is letters, digits, '.', '_' and '-', never starting or ending with '.' nor holding '..' (as the launcher checks)
    $plainPart = '^(?!.*\.\.)[A-Za-z0-9_-]([A-Za-z0-9._-]*[A-Za-z0-9_-])?$'
    $libraries = [System.Collections.Generic.List[object]]::new()
    foreach ($l in (Get-Content -LiteralPath (Join-Path $PSScriptRoot 'library-sources.json') -Raw | ConvertFrom-Json).libraries) {
        $parts = @($l.name -split ':')
        if ($parts.Count -ne 3 -or @($parts | Where-Object { $_ -cnotmatch $plainPart }).Count -gt 0) { Fail "release/library-sources.json: '$($l.name)' is not a plain group:artifact:version" }
        $file = "$($parts[1])-$($parts[2]).jar"
        $pinned = Join-Path $repoRoot "libs/$file.sha256"
        if (-not (Test-Path -LiteralPath $pinned)) { Fail "no libs/$file.sha256 to check $($l.name) against" }
        $pinnedSha = ((Get-Content -LiteralPath $pinned -Raw).Trim() -split '\s+')[0].ToLowerInvariant()
        if ($pinnedSha -notmatch '^[0-9a-f]{64}$') { Fail "libs/$file.sha256 does not hold a SHA-256" }
        if ([long]$l.size -le 0) { Fail "release/library-sources.json: $($l.name) has no size" }
        $url = "https://repo1.maven.org/maven2/$($parts[0].Replace('.', '/'))/$($parts[1])/$($parts[2])/$file"
        $libraries.Add([ordered]@{ name = $l.name; url = $url; sha256 = $pinnedSha; size = [long]$l.size; license = $l.license; page = $l.page })
    }

    # each address once: exactly the pinned bytes, or no release
    if ($SkipAddonCheck) {
        Write-Host 'make-release: -SkipAddonCheck: the add-on and library addresses were NOT checked; do not upload this release' -ForegroundColor Yellow
    } else {
        $check = Join-Path ([IO.Path]::GetTempPath()) "jello-addon-check-$PID"
        New-Item -ItemType Directory -Force -Path $check | Out-Null
        try {
            foreach ($a in $addons) {
                $dest = Join-Path $check 'addon.jar'
                Write-Host "make-release: checking $($a.title) at $($a.url)"
                try {
                    Invoke-WebRequest -Uri $a.url -OutFile $dest -UserAgent 'jello-release-check' -MaximumRedirection 5 -TimeoutSec 120
                } catch {
                    Fail "$($a.title): $($a.url) could not be downloaded ($($_.Exception.Message))"
                }
                $got = Sha256 $dest
                $len = (Get-Item -LiteralPath $dest).Length
                if ($got -ne $a.sha256 -or $len -ne $a.size) { Fail "$($a.title): $($a.url) gave different bytes ($len bytes, SHA-256 $got) from the pinned $($a.file)" }
                Remove-Item -LiteralPath $dest
            }
            foreach ($l in $libraries) {
                $dest = Join-Path $check 'library.jar'
                $file = Split-Path -Leaf $l.url
                Write-Host "make-release: checking $($l.name) at $($l.url)"
                try {
                    Invoke-WebRequest -Uri $l.url -OutFile $dest -UserAgent 'jello-release-check' -MaximumRedirection 0 -TimeoutSec 120
                } catch {
                    Fail "$($l.name): $($l.url) could not be downloaded ($($_.Exception.Message))"
                }
                $got = Sha256 $dest
                $len = (Get-Item -LiteralPath $dest).Length
                if ($got -ne $l.sha256 -or $len -ne $l.size) { Fail "$($l.name): $($l.url) gave different bytes ($len bytes, SHA-256 $got) from libs/$file.sha256 and its size in release/library-sources.json" }
                Remove-Item -LiteralPath $dest
            }
        } finally {
            Remove-Item -LiteralPath $check -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
}
# ---- the launcher --------------------------------------------------------------------------------------------------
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

# ---- the Mac and Linux launchers from CI ----------------------------------------------------------------------------
$ciFiles = @{}
if ($WithCi) {
    if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { Fail '-WithCi needs the GitHub CLI (gh)' }
    $commit = (git -C $repoRoot rev-parse HEAD).Trim()
    if (-not $CiRun) {
        $runs = @(gh run list --workflow launcher.yml --commit $commit --status success --event workflow_dispatch --json databaseId --limit 10 | ConvertFrom-Json)
        if ($LASTEXITCODE -ne 0) { Fail 'gh could not list the CI runs' }
        if ($runs.Count -eq 0) { Fail "no successful hand-started launcher.yml run of $commit. Push it, then: gh workflow run launcher.yml --ref <branch> -f version=$Version" }
        $CiRun = [string]$runs[0].databaseId
    }
    $ciDir = Join-Path ([IO.Path]::GetTempPath()) "jello-ci-$PID"
    if (Test-Path -LiteralPath $ciDir) { Remove-Item -LiteralPath $ciDir -Recurse -Force }
    Write-Host "make-release: downloading the Mac and Linux launchers of CI run $CiRun"
    & gh run download $CiRun --dir $ciDir --name jello-launcher-macos --name jello-launcher-linux
    if ($LASTEXITCODE -ne 0) { Fail "could not download the files of CI run $CiRun" }
    foreach ($os in 'macos', 'linux') {
        $d = Join-Path $ciDir "jello-launcher-$os"
        $built = (Get-Content -LiteralPath (Join-Path $d 'VERSION') -Raw).Trim()
        if ($built -ne $Version) { Fail "CI run $CiRun built the $os launcher as $built, not $Version" }
        foreach ($line in Get-Content -LiteralPath (Join-Path $d 'SHA256SUMS')) {
            if (-not $line.Trim()) { continue }
            $hash, $name = $line.Trim() -split '\s+', 2
            $name = $name.TrimStart('*')
            $p = Join-Path $d $name
            if (-not (Test-Path -LiteralPath $p) -or (Sha256 $p) -ne $hash.ToLowerInvariant()) { Fail "$name from CI run $CiRun does not match its SHA-256" }
            $ciFiles[$name] = $p
        }
    }
    foreach ($want in "macos-universal.dmg", "macos-universal.zip", "linux-x86_64.AppImage", "linux-x86_64.tar.gz") {
        if (-not $ciFiles.ContainsKey("jello-launcher-$Version-$want")) { Fail "CI run $CiRun has no jello-launcher-$Version-$want" }
    }
}

# ---- assemble ------------------------------------------------------------------------------------------------------
$exeName = "jello-launcher-$Version-windows-x64.exe"
$launcherOut = Join-Path $OutRoot "launcher-v$Version"
$clientOut = Join-Path $OutRoot "client-v$Version"
$outDirs = if ($LauncherOnly) { @($launcherOut) } else { @($launcherOut, $clientOut) }
foreach ($d in $outDirs) {
    if (Test-Path -LiteralPath $d) { Remove-Item -LiteralPath $d -Recurse -Force }
    New-Item -ItemType Directory -Path $d | Out-Null
}
# an older single-release folder of this version would only confuse
$old = Join-Path $OutRoot "v$Version"
if (Test-Path -LiteralPath $old) { Remove-Item -LiteralPath $old -Recurse -Force }

Copy-Item -LiteralPath $LauncherExe -Destination (Join-Path $launcherOut $exeName)
Copy-Item -LiteralPath $notes.launcher -Destination (Join-Path $launcherOut 'release-notes.md')
foreach ($name in $ciFiles.Keys) { Copy-Item -LiteralPath $ciFiles[$name] -Destination (Join-Path $launcherOut $name) }
# which file updates which build (the launcher's selfbuild.rs reads it; the .dmg is for people, not the updater)
$builds = [System.Collections.Generic.List[object]]::new()
$builds.Add([ordered]@{ os = 'windows'; arch = 'x86_64'; kind = 'exe'; asset = $exeName; min = $null })
if ($WithCi) {
    $builds.Add([ordered]@{ os = 'macos'; arch = 'universal'; kind = 'app-zip'; asset = "jello-launcher-$Version-macos-universal.zip"; min = '11.0' })
    $builds.Add([ordered]@{ os = 'linux'; arch = 'x86_64'; kind = 'appimage'; asset = "jello-launcher-$Version-linux-x86_64.AppImage"; min = 'glibc 2.31' })
    $builds.Add([ordered]@{ os = 'linux'; arch = 'x86_64'; kind = 'tar'; asset = "jello-launcher-$Version-linux-x86_64.tar.gz"; min = 'glibc 2.31' })
}
Write-Json ([ordered]@{ schema = 'jello-launcher/1'; version = $Version; builds = $builds }) (Join-Path $launcherOut 'jello-launcher.json')

if (-not $LauncherOnly) {
    $jarAsset = "jello-$Version.jar"
    $jarPath = Join-Path $clientOut $jarAsset
    Copy-Item -LiteralPath $ClientJar -Destination $jarPath
    $addonsPath = Join-Path $clientOut 'compatible-mods.json'
    Write-Json ([ordered]@{ schema = 'jello-addons/1'; minecraft = $Minecraft; mods = $addons; libraries = $libraries }) $addonsPath
    $manifest = [ordered]@{
        schema = 'jello-release/2'
        version = $Version
        minecraft = $Minecraft
        launcher_min = $LauncherMin
        client = @([ordered]@{ asset = $jarAsset; install = 'jello.jar'; sha256 = (Sha256 $jarPath); size = (Get-Item -LiteralPath $jarPath).Length })
        addons = [ordered]@{ asset = 'compatible-mods.json'; sha256 = (Sha256 $addonsPath); size = (Get-Item -LiteralPath $addonsPath).Length }
    }
    Write-Json $manifest (Join-Path $clientOut 'jello-release.json')
    Copy-Item -LiteralPath $notes.client -Destination (Join-Path $clientOut 'release-notes.md')

}

# ---- checks --------------------------------------------------------------------------------------------------------
$hits = [System.Collections.Generic.List[string]]::new()
foreach ($d in $outDirs) {
    foreach ($f in Get-ChildItem -LiteralPath $d -File) {
        if ($f.Name -match 'sigma') { Fail "file name $($f.Name) says sigma" }
        if ($f.Name -cnotmatch '^[A-Za-z0-9._-]+$') { Fail "file name $($f.Name) has characters GitHub would change" }
        if ($f.Extension -eq '.md' -and (Get-Content -LiteralPath $f.FullName -Raw) -match 'sigma') { Fail "$($f.Name) says sigma" }
        Write-Host "make-release: checking $(Split-Path -Leaf $d)/$($f.Name)"
        Find-Secrets ([IO.File]::ReadAllBytes($f.FullName)) "$(Split-Path -Leaf $d)/$($f.Name)" $hits
    }
}
if ($hits.Count -gt 0) {
    $hits | ForEach-Object { Write-Host "  $_" -ForegroundColor Red }
    Remove-Item -LiteralPath $outDirs -Recurse -Force
    Fail "$($hits.Count) file(s) contain a local path or the user name; the release folders were deleted"
}

Write-Host ''
Write-Host "make-release: $Version is in $OutRoot ($(($outDirs | ForEach-Object { Split-Path -Leaf $_ }) -join ', '))" -ForegroundColor Green
foreach ($d in $outDirs) {
    Write-Host (Split-Path -Leaf $d)
    Get-ChildItem -LiteralPath $d -File | Sort-Object Name | ForEach-Object { '  {0,-46} {1,12:N0}  {2}' -f $_.Name, $_.Length, (Sha256 $_.FullName) }
}
if ($WithCi) { Remove-Item -LiteralPath $ciDir -Recurse -Force -ErrorAction SilentlyContinue }