<#
.SYNOPSIS
    Devuz sürümünü yerelde derler, özetler ve GitLab Releases'ta yayımlar.

.DESCRIPTION
    Adımlar sırayla:
      1. Git ağacı temiz mi, -Version gradle.properties içindeki seyirVersion ile aynı mı
      2. :core:test :app:test
      3. :app:packageExe :app:createDistributable (Windows kurulumu + taşınabilir ZIP)
      4. dist/<tag>/ altına .exe, Devuz-windows-x64.zip, SHA256SUMS-windows.txt toplanır
      5. İmza anahtarı varsa SHA256SUMS + SHA256SUMS.sig (Ed25519) da eklenir
      6. GitLab Generic Packages + Releases REST API ile sürüm yayımlanır ($env:GITLAB_TOKEN)

    -DryRun: paketlemeyi ve yüklemeyi atlar; denetimler, testler ve özetler çalışır.
#>
param(
    [Parameter(Mandatory)][string]$Version,
    [switch]$DryRun,
    [string]$NotesFile = '',
    [string]$Token = $env:GITLAB_TOKEN,
    [string]$Remote = 'gitlab'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$onWindows = [System.IO.Path]::DirectorySeparatorChar -eq '\'
$gradle = Join-Path $root ($(if ($onWindows) { 'gradlew.bat' } else { 'gradlew' }))
$repository = 'devadobe11/devuz'
$encodedRepo = [uri]::EscapeDataString($repository)
$apiBase = 'https://gitlab.com/api/v4'

function Write-Step([string]$text) { Write-Host "`n==> $text" -ForegroundColor Cyan }

function Invoke-Checked([string]$what, [scriptblock]$command) {
    & $command
    if ($LASTEXITCODE -ne 0) { throw "$what başarısız (çıkış kodu $LASTEXITCODE)" }
}

function Assert-Release([string]$message) {
    if ($DryRun) { Write-Warning "$message (-DryRun olduğu için devam ediliyor)" } else { throw $message }
}

# ---- 1. Ön denetimler ----
Write-Step '1/6 Ön denetimler'
$Version = $Version.TrimStart('v', 'V')
if ($Version -notmatch '^(\d+\.\d+\.\d+)(-[0-9A-Za-z.]+)?$') { throw "Sürüm x.y.z ya da x.y.z-ek biçiminde olmalı: $Version" }
$packageVersion = $Matches[1]

$propsLine = Get-Content (Join-Path $root 'gradle.properties') | Where-Object { $_ -match '^\s*seyirVersion\s*=' } | Select-Object -First 1
if (-not $propsLine) { throw 'gradle.properties içinde seyirVersion yok' }
$buildVersion = ($propsLine -split '=', 2)[1].Trim()
if ($buildVersion -ne $packageVersion) {
    throw "Sürüm uyuşmuyor: -Version $Version, gradle.properties seyirVersion=$buildVersion."
}

$dirty = git status --porcelain
if ($LASTEXITCODE -ne 0) { throw 'git status çalışmadı' }
if ($dirty) {
    if ($DryRun) { Write-Warning "Git ağacı temiz değil (-DryRun):`n$($dirty -join "`n")" }
    else { throw "Git ağacı temiz değil; önce commit'leyin:`n$($dirty -join "`n")" }
}

$tag = $Version
if (-not $DryRun) {
    if (-not $NotesFile) { throw '-NotesFile zorunlu (yalnız -DryRun onsuz çalışır).' }
    if (-not (Test-Path $NotesFile) -or -not (Get-Content $NotesFile -Raw).Trim()) { throw "Sürüm notları dosyası yok ya da boş: $NotesFile" }
    if (-not $Token) { throw 'GITLAB_TOKEN ortam değişkeni (veya -Token) gerekli (api + write_repository kapsamıyla).' }
}

$remoteTag = git ls-remote --tags $Remote "refs/tags/$tag"
if ($LASTEXITCODE -ne 0) { Assert-Release "Uzaktaki etiketler okunamadı ($Remote)" }
elseif ($remoteTag) { Assert-Release "$tag etiketi uzakta ($Remote) zaten var" }

git fetch $Remote --quiet
if ($LASTEXITCODE -ne 0) {
    Assert-Release "git fetch $Remote çalışmadı"
} else {
    $head = git rev-parse HEAD
    $containing = git branch -r --contains $head | Where-Object { $_ -match "^\s*$Remote/" }
    if (-not $containing) { Assert-Release "HEAD ($($head.Substring(0, 8))) '$Remote' uzağına itilmemiş; önce 'git push $Remote main' yapın" }
}

$keyPath = $env:SEYIR_SIGNING_KEY
if (-not $keyPath) { $keyPath = Join-Path $HOME '.seyir-release/ed25519-private.pem' }
$hasKey = Test-Path $keyPath
Write-Host "Sürüm $Version, hedef: https://gitlab.com/$repository (imza anahtarı: $(if ($hasKey) { $keyPath } else { 'yok, SHA256SUMS-windows.txt kullanılacak' }))"

# ---- 2. Testler ----
Write-Step '2/6 Testler'
Invoke-Checked 'Testler' { & $gradle --no-daemon --console=plain ':core:test' ':app:test' }

# ---- 3. Paketleme ----
Write-Step '3/6 Windows Paketleme'
if ($DryRun) {
    Write-Host '(-DryRun: paketleme atlandı; mevcut dosyalar kullanılır)'
} else {
    $mpvExe = Join-Path $root 'app/resources/windows/mpv/mpv.exe'
    if (-not (Test-Path $mpvExe)) {
        Invoke-Checked 'fetch-mpv.ps1' { powershell -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'fetch-mpv.ps1') }
    }
    Invoke-Checked 'Paketleme' { & $gradle --no-daemon --console=plain ':app:packageExe' ':app:createDistributable' "-PseyirReleaseVersion=$Version" }
}

# ---- 4. Kurulum dosyalarını topla ----
Write-Step "4/6 Kurulum dosyaları -> dist/$tag"
$dist = Join-Path $root "dist/$tag"
New-Item -ItemType Directory -Force $dist | Out-Null
Get-ChildItem $dist -File | Where-Object { $_.Name -in 'SHA256SUMS', 'SHA256SUMS.sig', 'SHA256SUMS-windows.txt' } | Remove-Item -Force
$binaries = Join-Path $root 'app/build/compose/binaries/main'
$exeFiles = @(Get-ChildItem (Join-Path $binaries 'exe') -Filter "*$packageVersion*.exe" -ErrorAction SilentlyContinue)
if ($exeFiles.Count -eq 0 -and -not $DryRun) { throw "EXE derleme çıktısı bulunamadı: $binaries\exe" }
foreach ($file in $exeFiles) { Copy-Item $file.FullName $dist -Force }

$appDir = Get-ChildItem (Join-Path $binaries 'app') -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
if ($appDir) {
    $zipPath = Join-Path $dist 'Devuz-windows-x64.zip'
    Compress-Archive -Path $appDir.FullName -DestinationPath $zipPath -Force
} elseif (-not $DryRun) {
    throw "Taşınabilir uygulama klasörü bulunamadı: $binaries\app"
}

$packages = @(Get-ChildItem $dist -File | Where-Object { $_.Extension -in '.exe', '.msi', '.zip' } | Sort-Object Name)
$packages | ForEach-Object { Write-Host ('  {0}  {1:N1} MB' -f $_.Name, ($_.Length / 1MB)) }

# ---- 5. SHA256SUMS-windows.txt (+ isteğe bağlı Ed25519) ----
Write-Step '5/6 SHA256 özetleri'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$lines = foreach ($file in $packages) {
    '{0}  {1}' -f (Get-FileHash $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant(), $file.Name
}
$winSumsPath = Join-Path $dist 'SHA256SUMS-windows.txt'
$sumsText = if ($lines) { ($lines -join "`n") + "`n" } else { '' }
[System.IO.File]::WriteAllText($winSumsPath, $sumsText, $utf8NoBom)
Get-Content $winSumsPath | ForEach-Object { Write-Host "  $_" }

$assets = @($packages.FullName) + @($winSumsPath)
if ($hasKey) {
    $sumsPath = Join-Path $dist 'SHA256SUMS'
    [System.IO.File]::WriteAllText($sumsPath, $sumsText, $utf8NoBom)
    Invoke-Checked 'İmzalama' { & $gradle -q ':cli:run' "--args=sign '$sumsPath' --key '$keyPath'" }
    Invoke-Checked 'İmza doğrulama' { & $gradle -q ':cli:run' "--args=verify '$sumsPath'" }
    if (-not (Test-Path "$sumsPath.sig")) { throw 'SHA256SUMS.sig üretilemedi' }
    $assets += @($sumsPath, "$sumsPath.sig")
}

# ---- 6. GitLab yayını ----
Write-Step '6/6 GitLab sürümü'
if ($DryRun) {
    Write-Host "(-DryRun: GitLab yüklemesi atlandı) Paketler: $($assets.Count) dosya -> https://gitlab.com/$repository/-/releases/$tag"
    return
}

function Invoke-GitLabCurl([string[]]$CurlArgs) {
    $base = @('-4', '--http1.1', '--retry', '3', '--retry-delay', '2', '--fail-with-body', '-sS')
    if ($onWindows) { $base += '--ssl-revoke-best-effort' }
    $resp = & curl.exe @base @CurlArgs
    # Windows Schannel'ın TLS 1.3 el sıkışması/yeniden anlaşma düşmesinde TLS 1.2 ile yeniden dene
    for ($i = 1; $i -le 3 -and $LASTEXITCODE -in 35, 52, 56; $i++) {
        Write-Warning "GitLab TLS/bağlantı hatası ($LASTEXITCODE); TLS 1.2 ile yeniden deneniyor ($i/3)..."
        Start-Sleep -Seconds (2 * $i)
        $resp = & curl.exe @base '--tlsv1.2' '--tls-max' '1.2' @CurlArgs
    }
    return $resp
}

function Invoke-NodeUpload([string]$FilePath, [string]$PkgUrl) {
    $env:DEVUZ_UPLOAD_FILE = $FilePath
    $env:DEVUZ_UPLOAD_URL = $PkgUrl
    $env:DEVUZ_UPLOAD_TOKEN = $Token
    $tmpScript = Join-Path ([System.IO.Path]::GetTempPath()) "devuz-upload-$PID.cjs"
    $prevErr = $ErrorActionPreference
    try {
        $script = @'
const fs = require("fs");
const https = require("https");
const file = process.env.DEVUZ_UPLOAD_FILE;
const url = new URL(process.env.DEVUZ_UPLOAD_URL);
const stat = fs.statSync(file);
const req = https.request({
  hostname: url.hostname,
  port: url.port || 443,
  path: url.pathname + url.search,
  method: "PUT",
  family: 4,
  headers: { "PRIVATE-TOKEN": process.env.DEVUZ_UPLOAD_TOKEN, "Content-Length": String(stat.size) },
}, (res) => {
  let body = "";
  res.on("data", (c) => body += c);
  res.on("end", () => {
    if (res.statusCode >= 200 && res.statusCode < 300) { console.log(body); process.exit(0); }
    console.error(`HTTP ${res.statusCode}: ${body}`);
    process.exit(1);
  });
});
req.setTimeout(0);
req.on("error", (err) => { console.error(err.message); process.exit(1); });
const stream = fs.createReadStream(file);
stream.on("error", (err) => { console.error(err.message); req.destroy(err); process.exit(1); });
stream.pipe(req);
'@
        [System.IO.File]::WriteAllText($tmpScript, $script, $utf8NoBom)
        $ErrorActionPreference = 'Continue'
        $out = & node $tmpScript 2>&1
        return ($out | Out-String).Trim()
    } finally {
        $ErrorActionPreference = $prevErr
        Remove-Item $tmpScript -Force -ErrorAction SilentlyContinue
        Remove-Item Env:\DEVUZ_UPLOAD_FILE, Env:\DEVUZ_UPLOAD_URL, Env:\DEVUZ_UPLOAD_TOKEN -ErrorAction SilentlyContinue
    }
}

$links = @()
foreach ($assetPath in $assets) {
    $name = Split-Path -Leaf $assetPath
    $pkgUrl = "$apiBase/projects/$encodedRepo/packages/generic/devuz/$Version/$name"
    Write-Host "  Yükleniyor: $name"
    $resp = Invoke-GitLabCurl @('-X', 'PUT', '-H', "PRIVATE-TOKEN: $Token", '--upload-file', $assetPath, $pkgUrl)
    if ($LASTEXITCODE -in 35, 52, 56 -and (Get-Command node -ErrorAction SilentlyContinue)) {
        Write-Warning "Schannel hatası sürdü; Node OpenSSL ile yeniden yükleniyor ($name)..."
        $resp = Invoke-NodeUpload $assetPath $pkgUrl
    }
    if ($LASTEXITCODE -ne 0) { throw "Generic package yükleme ($name) başarısız ($LASTEXITCODE): $resp" }
    $links += @{
        name              = $name
        url               = $pkgUrl
        direct_asset_path = "/$name"
        link_type         = 'package'
    }
}

$notes = [System.IO.File]::ReadAllText((Resolve-Path $NotesFile).Path, [System.Text.Encoding]::UTF8)
$payload = @{
    name        = "Devuz $Version"
    tag_name    = $tag
    ref         = (git rev-parse HEAD).Trim()
    description = $notes
    assets      = @{ links = $links }
} | ConvertTo-Json -Depth 5

$payloadFile = Join-Path $dist 'gitlab-release.json'
[System.IO.File]::WriteAllText($payloadFile, $payload, $utf8NoBom)
try {
    $relResp = Invoke-GitLabCurl @('-X', 'POST', '-H', "PRIVATE-TOKEN: $Token", '-H', 'Content-Type: application/json', '--data-binary', "@$payloadFile", "$apiBase/projects/$encodedRepo/releases")
    if ($LASTEXITCODE -ne 0) { throw "GitLab release oluşturma başarısız ($LASTEXITCODE): $relResp" }
} finally {
    Remove-Item $payloadFile -Force -ErrorAction SilentlyContinue
}
Write-Host "`nYayımlandı: https://gitlab.com/$repository/-/releases/$tag" -ForegroundColor Green
