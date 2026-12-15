param(
    [string] $Ndk,
    [string] $Dependencies = (Join-Path $PSScriptRoot '../../.build-tools')
)

$ErrorActionPreference = 'Stop'
$ndkRoot = Join-Path $Dependencies 'sdk/ndk'
if ([string]::IsNullOrWhiteSpace($Ndk)) {
    $Ndk = Get-ChildItem -LiteralPath $ndkRoot -Directory |
        Sort-Object Name -Descending |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not $Ndk) { throw "Android NDK was not found under $ndkRoot" }
$Ndk = (Resolve-Path -LiteralPath $Ndk).Path
$Dependencies = [System.IO.Path]::GetFullPath($Dependencies)
New-Item -ItemType Directory -Path $Dependencies -Force | Out-Null
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$toolchain = Join-Path $Ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin'

function Get-PinnedSource($Directory, $Repository, $Commit) {
    if (!(Test-Path -LiteralPath (Join-Path $Directory '.git'))) {
        & git init --quiet $Directory
        if ($LASTEXITCODE -ne 0) { throw "Could not initialize $Directory" }
    }
    $head = & git -C $Directory rev-parse --verify --quiet HEAD
    if ($head -eq $Commit) { return }
    if ($head) { throw "Unexpected revision in $Directory. Use a clean dependencies directory." }

    & git -C $Directory fetch --quiet --depth 1 "https://github.com/$Repository.git" $Commit
    if ($LASTEXITCODE -ne 0) { throw "Could not fetch $Repository at $Commit" }
    & git -C $Directory checkout --quiet --detach FETCH_HEAD
    if ($LASTEXITCODE -ne 0) { throw "Could not check out $Repository at $Commit" }
}

$byeDpi = Join-Path $Dependencies 'byedpi-v0.17.3'
$hevTunnel = Join-Path $Dependencies 'hev-socks5-tunnel-2.20.0'
Get-PinnedSource $byeDpi 'hufrea/byedpi' '7efde1b1296eaaa187b70e951894dde17527489c'
Get-PinnedSource $hevTunnel 'heiher/hev-socks5-tunnel' '75dbc1e9ace6c70d3d1b94df7c283efe1de7effc'
Get-PinnedSource (Join-Path $hevTunnel 'src/core') 'heiher/hev-socks5-core' 'b43fa857fb39c854da01d13bc55eded66b4f4a3b'
Get-PinnedSource (Join-Path $hevTunnel 'third-part/hev-task-system') 'heiher/hev-task-system' 'ded55c412b3951bc7decb5cb3b9135701e762998'
Get-PinnedSource (Join-Path $hevTunnel 'third-part/lwip') 'heiher/lwip' '8115cd6150ab32500db3d4d8bd8ad7ec6648534c'
Get-PinnedSource (Join-Path $hevTunnel 'third-part/yaml') 'heiher/yaml' '0c82efd10dc67b9e7f159d2c7f5d1dc3c1b5bc11'

$hevQuicPatch = Join-Path $PSScriptRoot 'hev-youtube-quic.patch'
$hevMediaCounterPatch = Join-Path $PSScriptRoot 'hev-youtube-media-counter.patch'
$hevSource = Join-Path $hevTunnel 'src/hev-socks5-tunnel.c'

function Test-HevPatchPlacement($SourceText) {
    $handlerStart = $SourceText.IndexOf('udp_recv_handler (')
    if ($handlerStart -lt 0) { return $false }

    $handlerEnd = $SourceText.IndexOf('static void', $handlerStart + 1)
    $dropGuard = $SourceText.IndexOf('if (dns && (port == 443) && (addr->type == IPADDR_TYPE_V4))')
    return ($handlerEnd -gt $handlerStart) -and ($dropGuard -gt $handlerStart) -and ($dropGuard -lt $handlerEnd)
}

$hevSourceText = [System.IO.File]::ReadAllText($hevSource)
$hevQuicMarkers = @(
    [regex]::Matches($hevSourceText, '(?m)^youtube_host_matches\s*\(').Count,
    [regex]::Matches($hevSourceText, '(?m)^youtube_udp_target\s*\(').Count,
    [regex]::Matches($hevSourceText, 'if \(dns && \(port == 443\) && \(addr->type == IPADDR_TYPE_V4\)\)').Count,
    [regex]::Matches($hevSourceText, 'Drop QUIC to let clients retry over TCP\.').Count
) -join ','

$hevMediaCounterFiles = @(
    'src/hev-jni.c',
    'src/hev-main.h',
    'src/hev-socks5-session-tcp.c',
    'src/hev-socks5-session-tcp.h',
    'src/hev-socks5-tunnel.c',
    'src/hev-socks5-tunnel.h'
) | ForEach-Object { [System.IO.File]::ReadAllText((Join-Path $hevTunnel $_)) }
$hevMediaCounterText = $hevMediaCounterFiles -join "`n"
$hevMediaCounterMarkers = @(
    [regex]::Matches($hevMediaCounterText, 'TProxyGetYoutubeMediaBytes').Count,
    [regex]::Matches($hevMediaCounterText, 'native_get_youtube_media_bytes\s*\(').Count,
    [regex]::Matches($hevMediaCounterText, '(?m)^youtube_media_addr\s*\(').Count,
    [regex]::Matches($hevMediaCounterText, 'self->youtube_media').Count,
    [regex]::Matches($hevMediaCounterText, 'stat_youtube_media_bytes').Count,
    [regex]::Matches($hevMediaCounterText, 'hev_socks5_tunnel_add_youtube_media_bytes').Count,
    [regex]::Matches($hevMediaCounterText, 'hev_socks5_tunnel_youtube_media_bytes').Count
) -join ','

$cleanQuicState = $hevQuicMarkers -eq '0,0,0,0'
$patchedQuicState = $hevQuicMarkers -eq '1,1,1,1'
$cleanMediaCounterState = $hevMediaCounterMarkers -eq '0,0,0,0,0,0,0'
$patchedMediaCounterState = $hevMediaCounterMarkers -eq '1,2,1,2,4,3,4'

if ($patchedQuicState -and $patchedMediaCounterState) {
    if (-not (Test-HevPatchPlacement $hevSourceText)) { throw 'The HEV QUIC drop block is outside udp_recv_handler.' }
    & git -C $hevTunnel apply --unidiff-zero --recount --reverse --check --ignore-space-change $hevMediaCounterPatch 2>$null
    if ($LASTEXITCODE -ne 0) {
        $mainHeaderPath = Join-Path $hevTunnel 'src/hev-main.h'
        $mainHeader = [System.IO.File]::ReadAllText($mainHeaderPath)
        $legacyCounterComment = '/** Return downloaded TCP bytes from DNS-mapped googlevideo.com sessions. */'
        $currentCounterComment = '/** Return relayed TCP bytes for sessions addressed to googlevideo.com names. */'
        if ([regex]::Matches($mainHeader, [regex]::Escape($legacyCounterComment)).Count -ne 1) {
            throw 'The HEV media-counter markers exist, but do not match the expected patch.'
        }
        $mainHeader = $mainHeader.Replace($legacyCounterComment, $currentCounterComment)
        [System.IO.File]::WriteAllText($mainHeaderPath, $mainHeader)
        & git -C $hevTunnel apply --unidiff-zero --recount --reverse --check --ignore-space-change $hevMediaCounterPatch 2>$null
        if ($LASTEXITCODE -ne 0) { throw 'The HEV media-counter source differs from both the current and recognized legacy patch.' }
    }
    & git -C $hevTunnel apply --unidiff-zero --recount --reverse --check --ignore-space-change $hevQuicPatch 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'The HEV QUIC markers exist, but do not match the expected patch.' }
} elseif ($cleanQuicState -and $cleanMediaCounterState) {
    & git -C $hevTunnel apply --unidiff-zero --recount --check --ignore-space-change $hevQuicPatch 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'The clean HEV source does not accept the expected QUIC patch.' }
    & git -C $hevTunnel apply --unidiff-zero --recount --check --ignore-space-change $hevMediaCounterPatch 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'The clean HEV source does not accept the expected media-counter patch.' }
    & git -C $hevTunnel apply --unidiff-zero --recount --ignore-space-change $hevQuicPatch
    if ($LASTEXITCODE -ne 0) { throw 'Could not apply the HEV QUIC patch.' }
    & git -C $hevTunnel apply --unidiff-zero --recount --ignore-space-change $hevMediaCounterPatch
    if ($LASTEXITCODE -ne 0) { throw 'Could not apply the HEV media-counter patch.' }
} elseif ($patchedQuicState -and $cleanMediaCounterState) {
    if (-not (Test-HevPatchPlacement $hevSourceText)) { throw 'The existing HEV QUIC drop block is outside udp_recv_handler.' }
    & git -C $hevTunnel apply --unidiff-zero --recount --reverse --check --ignore-space-change $hevQuicPatch 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'The existing HEV QUIC patch does not match the expected patch.' }
    & git -C $hevTunnel apply --unidiff-zero --recount --check --ignore-space-change $hevMediaCounterPatch 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'The HEV QUIC-only source does not accept the media-counter patch.' }
    & git -C $hevTunnel apply --unidiff-zero --recount --ignore-space-change $hevMediaCounterPatch
    if ($LASTEXITCODE -ne 0) { throw 'Could not apply the HEV media-counter patch to the existing QUIC-only source.' }
} else {
    throw "HEV source has a partial or mixed patch state (QUIC markers: $hevQuicMarkers; media-counter markers: $hevMediaCounterMarkers). Restore a clean pinned dependency or complete both patches."
}

$hevSourceText = [System.IO.File]::ReadAllText($hevSource)
$hevQuicMarkers = @(
    [regex]::Matches($hevSourceText, '(?m)^youtube_host_matches\s*\(').Count,
    [regex]::Matches($hevSourceText, '(?m)^youtube_udp_target\s*\(').Count,
    [regex]::Matches($hevSourceText, 'if \(dns && \(port == 443\) && \(addr->type == IPADDR_TYPE_V4\)\)').Count,
    [regex]::Matches($hevSourceText, 'Drop QUIC to let clients retry over TCP\.').Count
) -join ','
$hevMediaCounterFiles = @(
    'src/hev-jni.c', 'src/hev-main.h', 'src/hev-socks5-session-tcp.c',
    'src/hev-socks5-session-tcp.h', 'src/hev-socks5-tunnel.c', 'src/hev-socks5-tunnel.h'
) | ForEach-Object { [System.IO.File]::ReadAllText((Join-Path $hevTunnel $_)) }
$hevMediaCounterText = $hevMediaCounterFiles -join "`n"
$hevMediaCounterMarkers = @(
    [regex]::Matches($hevMediaCounterText, 'TProxyGetYoutubeMediaBytes').Count,
    [regex]::Matches($hevMediaCounterText, 'native_get_youtube_media_bytes\s*\(').Count,
    [regex]::Matches($hevMediaCounterText, '(?m)^youtube_media_addr\s*\(').Count,
    [regex]::Matches($hevMediaCounterText, 'self->youtube_media').Count,
    [regex]::Matches($hevMediaCounterText, 'stat_youtube_media_bytes').Count,
    [regex]::Matches($hevMediaCounterText, 'hev_socks5_tunnel_add_youtube_media_bytes').Count,
    [regex]::Matches($hevMediaCounterText, 'hev_socks5_tunnel_youtube_media_bytes').Count
) -join ','
if ($hevQuicMarkers -ne '1,1,1,1' -or $hevMediaCounterMarkers -ne '1,2,1,2,4,3,4') {
    throw "HEV patch markers are missing, duplicated, or incomplete (QUIC: $hevQuicMarkers; media-counter: $hevMediaCounterMarkers)."
}
if (-not (Test-HevPatchPlacement $hevSourceText)) { throw 'The HEV QUIC drop block was not inserted in udp_recv_handler.' }
& git -C $hevTunnel apply --unidiff-zero --recount --reverse --check --ignore-space-change $hevMediaCounterPatch 2>$null
if ($LASTEXITCODE -ne 0) { throw 'The patched HEV source does not match the expected media-counter patch.' }
& git -C $hevTunnel apply --unidiff-zero --recount --reverse --check --ignore-space-change $hevQuicPatch 2>$null
if ($LASTEXITCODE -ne 0) { throw 'The patched HEV source does not match the expected QUIC patch.' }

$patchedByeDpi = Join-Path $Dependencies 'youtube-byedpi-sources'
New-Item -ItemType Directory -Path $patchedByeDpi -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $byeDpi 'main.c'), (Join-Path $byeDpi 'extend.c') -Destination $patchedByeDpi
& git -C $patchedByeDpi apply --ignore-space-change (Join-Path $PSScriptRoot 'byedpi-host-suffix.patch')
if ($LASTEXITCODE -ne 0) { throw 'Could not patch the ByeDPI hostname matcher.' }

$hevOutput = Join-Path $Dependencies 'youtube-hev-libs'
$hevObjects = Join-Path $Dependencies 'youtube-hev-obj'
& (Join-Path $Ndk 'ndk-build.cmd') 'NDK_PROJECT_PATH=null' "APP_BUILD_SCRIPT=$hevTunnel/Android.mk" `
    'APP_ABI=arm64-v8a armeabi-v7a' 'APP_PLATFORM=android-21' 'APP_MODULES=hev-socks5-tunnel' `
    'REV_ID=75dbc1e' 'APP_CFLAGS=-DPKGNAME=com/amurcanov/tgwsproxy -DCLSNAME=YoutubeTunnel' `
    "NDK_OUT=$hevObjects" "NDK_LIBS_OUT=$hevOutput" -j4
if ($LASTEXITCODE -ne 0) { throw 'The Android packet relay failed to build.' }

$sources = @('conev.c', 'proxy.c', 'desync.c', 'packets.c', 'mpool.c') |
    ForEach-Object { Join-Path $byeDpi $_ }
$sources += Join-Path $patchedByeDpi 'extend.c'
$targets = [ordered]@{ 'arm64-v8a' = 'aarch64-linux-android24'; 'armeabi-v7a' = 'armv7a-linux-androideabi21' }
foreach ($abi in $targets.Keys) {
    $output = Join-Path $project "app/src/main/jniLibs/$abi"
    $library = Join-Path $output 'libyoutube-dpi.so'
    & (Join-Path $toolchain 'clang.exe') "--target=$($targets[$abi])" -D_GNU_SOURCE -Wno-macro-redefined `
        -Os -fPIC -ffunction-sections -fdata-sections -fvisibility=hidden -shared "-I$patchedByeDpi" "-I$byeDpi" `
        '-Wl,--gc-sections,--no-undefined,-z,max-page-size=16384,-soname,libyoutube-dpi.so' `
        (Join-Path $PSScriptRoot 'youtube-dpi.c') @sources -o $library
    if ($LASTEXITCODE -ne 0) { throw "ByeDPI failed to build for $abi." }
    & (Join-Path $toolchain 'llvm-strip.exe') --strip-unneeded $library
    if ($LASTEXITCODE -ne 0) { throw "Could not strip $library." }
    Copy-Item -LiteralPath (Join-Path $hevOutput "$abi/libhev-socks5-tunnel.so") -Destination $output
}

$llvmStrings = Join-Path $toolchain 'llvm-strings.exe'
$llvmReadelf = Join-Path $toolchain 'llvm-readelf.exe'
$expectedMachines = @{ 'arm64-v8a' = 'AArch64'; 'armeabi-v7a' = 'ARM' }
$requiredStrings = @{
    'libyoutube-dpi.so' = @(
        'googlevideo.com',
        'discord.com',
        '.discord-attachments-uploads-prd.storage.googleapis.com'
    )
    'libhev-socks5-tunnel.so' = @('youtube.com', 'googlevideo.com', 'TProxyGetYoutubeMediaBytes')
}

foreach ($abi in $targets.Keys) {
    $output = Join-Path $project "app/src/main/jniLibs/$abi"
    foreach ($libraryName in $requiredStrings.Keys) {
        $library = Join-Path $output $libraryName
        if (!(Test-Path -LiteralPath $library) -or (Get-Item -LiteralPath $library).Length -eq 0) {
            throw "Missing or empty native library: $library"
        }

        $binaryStrings = & $llvmStrings $library 2>&1
        if ($LASTEXITCODE -ne 0) { throw "Could not inspect strings in $library" }
        $binaryStringsText = $binaryStrings -join "`n"
        if ($libraryName -eq 'libyoutube-dpi.so') {
            $hosts = @($binaryStrings | Where-Object { $_.StartsWith('--hosts=:') })
            if ($hosts.Count -ne 1) { throw "Expected one TLS host filter in $library" }
            $rules = $hosts[0].Substring('--hosts=:'.Length).Split(' ')
            if (($rules | Sort-Object -Unique).Count -ne 238 -or $rules.Count -ne 238) {
                throw "Expected 238 distinct TLS host rules in $library"
            }
            foreach ($hostName in 'dns.google','dns.quad9.net','dns.nextdns.io','doh.opendns.com',
                     'doh.cleanbrowsing.org','freedns.controld.com','wikimedia-dns.org','cloudflare-dns.com') {
                if ($rules -notcontains ".$hostName" -or $rules -contains $hostName) {
                    throw "Expected exact-only DNS rule for $hostName in $library"
                }
            }
        }
        foreach ($expectedString in $requiredStrings[$libraryName]) {
            if ($binaryStringsText -notmatch [regex]::Escape($expectedString)) {
                throw "Expected '$expectedString' was not found in $library"
            }
        }

        $header = & $llvmReadelf -h $library 2>&1 | Out-String
        if ($LASTEXITCODE -ne 0) { throw "Could not inspect ELF header for $library" }
        if ($header -notmatch "Machine:\s+$([regex]::Escape($expectedMachines[$abi]))(?:\s|$)") {
            throw "Unexpected ELF machine for $library; expected $($expectedMachines[$abi])."
        }
    }
    Write-Host "Verified $abi native libraries and ELF architecture ($($expectedMachines[$abi]))."
}
