#Requires -Version 5.1
<#
  Готовит папку s3-site\ — её целиком копируем в публичный S3-бакет.

  Источники:
    deliverables\android\*.apk
    deliverables\windows\your_vpn-*-x64-*.exe

  Результат (корень бакета):
    s3-site\index.html            — витрина (тёмная, адаптивная)
    s3-site\update.json           — манифест для автообновления
    s3-site\android\*.apk         — текущая версия
    s3-site\windows\*.exe         — текущая версия
    s3-site\previous\...          — предыдущая версия (только для скачивания с сайта)

  При смене версии текущие android/windows переносятся в previous (заменяются).

  Пример:
    powershell -ExecutionPolicy Bypass -File tools\s3-site\build-s3.ps1
    powershell -ExecutionPolicy Bypass -File tools\s3-site\build-s3.ps1 -Version 1.5.1
#>
param(
    [string]$Version = "",
    [string]$BaseUrl = "https://your-vpn.website.yandexcloud.net",
    [string]$LogoPath = "",
    # Помечает релиз как обязательный (нельзя отложить): update.json -> mandatory=true.
    [switch]$Mandatory,
    [string]$RepoRoot = (Split-Path -Parent (Split-Path -Parent $PSScriptRoot))
)

$ErrorActionPreference = "Stop"

$srcAndroid = Join-Path $RepoRoot "deliverables\android"
$srcWindows = Join-Path $RepoRoot "deliverables\windows"
$out        = Join-Path $RepoRoot "s3-site"
$template   = Join-Path $PSScriptRoot "index.template.html"

if (-not (Test-Path $template)) { throw "Не найден шаблон: $template" }
if (-not (Test-Path $srcAndroid)) { throw "Не найдена папка Android-сборок: $srcAndroid" }

function Get-ArtifactVersion([string]$dir) {
    $versions = Get-ChildItem -Path $dir -Filter *.apk -ErrorAction SilentlyContinue |
        ForEach-Object { if ($_.Name -match 'your_vpn-(\d+(?:\.\d+)+)-') { $matches[1] } } |
        Select-Object -Unique
    if (-not $versions) { return "" }
    return ($versions | Sort-Object { [version]$_ } | Select-Object -Last 1)
}

# Версия: приоритетно -Version, затем olcbox.version из gradle.properties, затем имя APK.
if (-not $Version) {
    $gradleProps = Join-Path $RepoRoot "olcvpn-client-main\yourvpn\gradle.properties"
    if (Test-Path $gradleProps) {
        $m = Select-String -LiteralPath $gradleProps -Pattern '^\s*olcbox\.version\s*=\s*(.+)$' | Select-Object -First 1
        if ($m) { $Version = $m.Matches[0].Groups[1].Value.Trim() }
    }
}
if (-not $Version) { $Version = Get-ArtifactVersion $srcAndroid }
if (-not $Version) { throw "Не удалось определить версию. Передайте -Version X.Y.Z" }

Write-Host "Версия: $Version"

# --- 1. Каталоги ---------------------------------------------------------------
New-Item -ItemType Directory -Force -Path $out | Out-Null
New-Item -ItemType Directory -Force -Path (Join-Path $out "previous") | Out-Null

# Логотип приложения (шапка, favicon, og:image) — берём иконку из репозитория приложения.
if (-not $LogoPath) {
    $LogoPath = Join-Path $RepoRoot "olcvpn-client-main\yourvpn\desktopApp\appIcons\LinuxIcon.png"
}
if (Test-Path -LiteralPath $LogoPath) {
    Copy-Item -Force -LiteralPath $LogoPath -Destination (Join-Path $out "logo.png")
} else {
    Write-Host "ПРЕДУПРЕЖДЕНИЕ: логотип не найден: $LogoPath"
}

# Скриншоты интерфейса (галерея на сайте) — из tools\s3-site\screenshots.
$srcShots = Join-Path $PSScriptRoot "screenshots"
if (Test-Path $srcShots) {
    $outShots = Join-Path $out "screenshots"
    New-Item -ItemType Directory -Force -Path $outShots | Out-Null
    Remove-Item -Recurse -Force (Join-Path $outShots "*") -ErrorAction SilentlyContinue
    Copy-Item -Force (Join-Path $srcShots "*") $outShots
}

$outUpdateJson = Join-Path $out "update.json"
$prevVersion = ""
if (Test-Path $outUpdateJson) {
    try { $prevVersion = (Get-Content -Raw $outUpdateJson | ConvertFrom-Json).version } catch {}
}

if ($prevVersion -and $prevVersion -ne $Version) {
    $previousDir = Join-Path $out "previous"
    Remove-Item -Recurse -Force (Join-Path $previousDir "*") -ErrorAction SilentlyContinue
    foreach ($sub in @("android", "windows")) {
        $cur = Join-Path $out $sub
        if (Test-Path $cur) { Move-Item -Force $cur (Join-Path $previousDir $sub) }
    }
    Write-Host "Предыдущая версия ($prevVersion) перенесена в previous\"
} else {
    $prevVersion = ""
    $previousDir = Join-Path $out "previous"
    $archivedVersions = Get-ChildItem -Path $previousDir -File -Recurse -ErrorAction SilentlyContinue |
        ForEach-Object { if ($_.Name -match 'your_vpn-(\d+(?:\.\d+)+)-') { $matches[1] } } |
        Select-Object -Unique
    if ($archivedVersions) {
        $pv = $archivedVersions | Sort-Object { [version]$_ } | Select-Object -Last 1
        if ($pv -ne $Version) { $prevVersion = $pv }
    }
}

# Чистим текущие каталоги: иначе при повторной сборке той же версии старые файлы остаются и
# попадают в update.json/на сайт.
Remove-Item -Recurse -Force (Join-Path $out "android") -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force (Join-Path $out "windows") -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path (Join-Path $out "android") | Out-Null
New-Item -ItemType Directory -Force -Path (Join-Path $out "windows") | Out-Null

# --- 2. Копирование текущих артефактов -----------------------------------------
$apks = Get-ChildItem -Path $srcAndroid -Filter "your_vpn-$Version-*.apk" -ErrorAction SilentlyContinue
if (-not $apks) { $apks = Get-ChildItem -Path $srcAndroid -Filter *.apk -ErrorAction SilentlyContinue }
foreach ($f in $apks) { Copy-Item -Force $f.FullName (Join-Path $out "android") }

# installer/portable для любой архитектуры (x64/arm64).
$exes = Get-ChildItem -Path $srcWindows -Filter "your_vpn-*.exe" -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -match 'installer|portable' }
foreach ($f in $exes) { Copy-Item -Force $f.FullName (Join-Path $out "windows") }

# --- 3. Метаданные --------------------------------------------------------------
function Get-AndroidMeta([string]$name) {
    $l = $name.ToLower()
    if ($l -match 'universal')     { return @{ key="universal";    label="Universal";     desc="Подходит любому устройству" } }
    if ($l -match 'arm64')         { return @{ key="arm64-v8a";    label="arm64-v8a";     desc="Современные телефоны (64-бит)" } }
    if ($l -match 'armeabi')       { return @{ key="armeabi-v7a";  label="armeabi-v7a";   desc="Старые 32-битные устройства" } }
    if ($l -match 'x86_64')        { return @{ key="x86_64";       label="x86_64";        desc="Эмуляторы и редкие устройства" } }
    return @{ key="other"; label="APK"; desc="" }
}

function Format-Size([long]$bytes) {
    if ($bytes -ge 1GB) { return ("{0:N2} ГБ" -f ($bytes / 1GB)) }
    if ($bytes -ge 1MB) { return ("{0:N1} МБ" -f ($bytes / 1MB)) }
    return ("{0:N0} КБ" -f ($bytes / 1KB))
}

function New-Meta([string]$file, [string]$relPrefix) {
    $hash = (Get-FileHash -Algorithm SHA256 -Path $file).Hash.ToLower()
    $size = (Get-Item $file).Length
    return @{ name=[IO.Path]::GetFileName($file); sha256=$hash; size=$size;
              url=($BaseUrl.TrimEnd('/') + "/" + $relPrefix + "/" + [IO.Path]::GetFileName($file)) }
}

function New-Card([string]$os, $meta, [string]$title, [string]$desc, [string]$kind, [bool]$recommended) {
    $safeTitle = [System.Net.WebUtility]::HtmlEncode($title)
    $safeDesc = [System.Net.WebUtility]::HtmlEncode($desc)
    $href = $os + "/" + [System.Uri]::EscapeDataString($meta.name)
    $badge = if ($recommended) { ' <span class="badge">рекомендуется</span>' } else { '' }
    $primary = if ($recommended) { "1" } else { "0" }
    $sizeText = Format-Size $meta.size
    @"
    <a class="card" data-os="$os" data-primary="$primary" href="$href">
      <span class="ic"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3v10.2l3.5-3.5 1.4 1.4L12 16.9l-4.9-4.8 1.4-1.4L12 13.2V3zM5 19h14v2H5z"/></svg></span>
      <span class="meta">
        <span class="t">$safeTitle$badge</span>
        <span class="d">$safeDesc</span>
        <span class="f">$sizeText · $kind</span>
      </span>
      <svg class="dl" viewBox="0 0 24 24" aria-hidden="true"><path d="M9 6l6 6-6 6"/></svg>
    </a>
"@
}

# Простой markdown → HTML для блока «Что нового».
function Convert-Notes([string]$text) {
    $sb = New-Object System.Text.StringBuilder
    $inList = $false
    foreach ($line in ($text -split "`r?`n")) {
        $t = $line.Trim()
        if ($t -eq "") { if ($inList) { [void]$sb.AppendLine("</ul>"); $inList = $false }; continue }
        if ($t -match '^#{1,6}\s+(.*)$') {
            if ($inList) { [void]$sb.AppendLine("</ul>"); $inList = $false }
            [void]$sb.AppendLine("<h3>" + $matches[1] + "</h3>"); continue
        }
        if ($t -match '^[-*]\s+(.*)$') {
            if (-not $inList) { [void]$sb.AppendLine("<ul>"); $inList = $true }
            [void]$sb.AppendLine("<li>" + $matches[1] + "</li>"); continue
        }
        if ($inList) { [void]$sb.AppendLine("</ul>"); $inList = $false }
        [void]$sb.AppendLine("<p>" + $t + "</p>")
    }
    if ($inList) { [void]$sb.AppendLine("</ul>") }
    return $sb.ToString()
}

# --- 4. Сборка данных -----------------------------------------------------------
$order = @("universal","arm64-v8a","armeabi-v7a","x86_64","other")
$androidFiles = Get-ChildItem (Join-Path $out "android") -Filter *.apk
$androidMeta = @{}
foreach ($f in $androidFiles) {
    $m = Get-AndroidMeta $f.Name
    $androidMeta[$m.key] = @{ meta = (New-Meta $f.FullName "android"); label = $m.label; desc = $m.desc }
}

$windowsFiles = Get-ChildItem (Join-Path $out "windows") -Filter *.exe
$winInstaller = $windowsFiles | Where-Object { $_.Name -match 'installer' } | Select-Object -First 1
$winPortable  = $windowsFiles | Where-Object { $_.Name -match 'portable' }  | Select-Object -First 1

# Диагностика: релиз «успешен», но платформа пустая → клиенты не обновятся.
if ($androidFiles.Count -eq 0) { Write-Warning "Нет Android-артефактов ($srcAndroid) — сайт и update.json будут без Android." }
if ($windowsFiles.Count -eq 0) { Write-Warning "Нет Windows-артефактов ($srcWindows) — сайт и update.json будут без Windows." }

# --- 5. update.json -------------------------------------------------------------
$notesFilePath = Join-Path $PSScriptRoot "release-notes.md"
$notesText = if (Test-Path $notesFilePath) { (Get-Content -Raw -Encoding UTF8 $notesFilePath).Trim() } else { "" }

$jsonAndroid = [ordered]@{}
foreach ($k in $order) {
    if ($androidMeta.ContainsKey($k)) {
        $m = $androidMeta[$k].meta
        $jsonAndroid[$k] = [ordered]@{ file=$m.name; url=$m.url; sha256=$m.sha256; size=$m.size }
    }
}
$jsonWindows = [ordered]@{}
if ($winInstaller) { $m = New-Meta $winInstaller.FullName "windows"; $jsonWindows["installer"] = [ordered]@{ file=$m.name; url=$m.url; sha256=$m.sha256; size=$m.size } }
if ($winPortable)  { $m = New-Meta $winPortable.FullName  "windows"; $jsonWindows["portable"]  = [ordered]@{ file=$m.name; url=$m.url; sha256=$m.sha256; size=$m.size } }

$update = [ordered]@{
    version      = $Version
    channel      = "stable"
    minSupported = "0.0.0"
    mandatory    = [bool]$Mandatory
    notes        = $notesText
    siteUrl      = $BaseUrl.TrimEnd('/') + "/"
    android      = $jsonAndroid
    windows      = $jsonWindows
    previous     = [ordered]@{ version = $prevVersion; url = $BaseUrl.TrimEnd('/') + "/previous/" }
}
$update | ConvertTo-Json -Depth 6 | ForEach-Object {
    [IO.File]::WriteAllText($outUpdateJson, $_, (New-Object System.Text.UTF8Encoding($false)))
}

# --- 6. index.html --------------------------------------------------------------
$androidCards = @()
foreach ($k in $order) {
    if ($androidMeta.ContainsKey($k)) {
        $m = $androidMeta[$k]
        $androidCards += New-Card "android" $m.meta $m.label $m.desc "APK" ($k -eq "universal")
    }
}
$androidCards = $androidCards -join "`n"

$windowsCards = @()
if ($winInstaller) {
    $windowsCards += New-Card "windows" (New-Meta $winInstaller.FullName "windows") "Установщик" "Ставит приложение и службу" "EXE" $true
}
if ($winPortable) {
    $windowsCards += New-Card "windows" (New-Meta $winPortable.FullName "windows") "Portable" "Один .exe, без установки" "EXE" $false
}
$windowsCards = $windowsCards -join "`n"
$windowsInstallerUrl = if ($winInstaller) { "windows/$($winInstaller.Name)" } else { "#windows-download" }

# Что нового (свёрнутый блок)
$whatNewBlock = ""
$notesPath = Join-Path $PSScriptRoot "release-notes.md"
if (Test-Path $notesPath) {
    $notesHtml = Convert-Notes (Get-Content -Raw -Encoding UTF8 $notesPath)
    if ($notesHtml.Trim()) {
        $whatNewBlock = @"
  <details id="whats-new" class="block" open>
    <summary>Что нового в $Version</summary>
    <div class="notes">
$notesHtml    </div>
  </details>
"@
    }
}

# Предыдущая версия (только реально существующая)
$prevBlock = ""
$prevRoot = Join-Path $out "previous"
if ($prevVersion -and (Test-Path $prevRoot)) {
    $pApks = Get-ChildItem (Join-Path $prevRoot "android") -Filter *.apk -ErrorAction SilentlyContinue
    $pExes = Get-ChildItem (Join-Path $prevRoot "windows") -Filter *.exe -ErrorAction SilentlyContinue
    if ($pApks -or $pExes) {
        $links = @()
        foreach ($f in $pApks) { $links += "        <a class=`"prevlink`" href=`"previous/android/$($f.Name)`">$($f.Name) · $(Format-Size $f.Length)</a>" }
        foreach ($f in $pExes) { $links += "        <a class=`"prevlink`" href=`"previous/windows/$($f.Name)`">$($f.Name) · $(Format-Size $f.Length)</a>" }
        $prevBlock = @"
  <details class="block">
    <summary>Предыдущая версия $prevVersion</summary>
    <div class="blockbody">
      <div class="prevrow">
$($links -join "`n")
      </div>
      <div class="note"><span>Автообновление всегда предлагает только актуальную версию. Предыдущая доступна здесь вручную.</span></div>
    </div>
  </details>
"@
    }
}

# SHA-256 файлов (доверие к дистрибутиву)
$shaItems = @()
foreach ($k in $order) {
    if ($androidMeta.ContainsKey($k)) {
        $m = $androidMeta[$k].meta
        $shaItems += "        <li><b>android/$($m.name)</b><br>$($m.sha256)</li>"
    }
}
if ($winInstaller) { $m = New-Meta $winInstaller.FullName "windows"; $shaItems += "        <li><b>windows/$($m.name)</b><br>$($m.sha256)</li>" }
if ($winPortable)  { $m = New-Meta $winPortable.FullName  "windows"; $shaItems += "        <li><b>windows/$($m.name)</b><br>$($m.sha256)</li>" }
$shaBlock = if ($shaItems.Count -gt 0) {
@"
  <details id="sha" class="block">
    <summary>SHA-256 файлов</summary>
    <div class="blockbody sha">
      <ul>
$($shaItems -join "`n")
      </ul>
    </div>
  </details>
"@
} else { "" }

# Мобильная sticky-кнопка (универсальный APK, иначе установщик Windows)
$sticky = ""
$universalMeta = $androidMeta["universal"].meta
if ($universalMeta) {
    $sticky = "  <div class=`"sticky`"><a href=`"android/$($universalMeta.name)`">Скачать APK (Universal)</a></div>"
} elseif ($winInstaller) {
    $sticky = "  <div class=`"sticky`"><a href=`"windows/$($winInstaller.Name)`">Скачать установщик</a></div>"
}

$html = Get-Content -Raw -Encoding UTF8 $template
$html = $html.Replace("{{VERSION}}", $Version)
$html = $html.Replace("{{DATE}}", (Get-Date).ToString("dd.MM.yyyy"))
$html = $html.Replace("{{SITE_URL}}", $BaseUrl.TrimEnd('/') + "/")
$html = $html.Replace("{{ANDROID_CARDS}}", $androidCards)
$html = $html.Replace("{{WINDOWS_CARDS}}", $windowsCards)
$html = $html.Replace("{{WINDOWS_INSTALLER_URL}}", $windowsInstallerUrl)
$html = $html.Replace("{{WHAT_NEW_BLOCK}}", $whatNewBlock)
$html = $html.Replace("{{PREV_BLOCK}}", $prevBlock)
$html = $html.Replace("{{SHA_BLOCK}}", $shaBlock)
$html = $html.Replace("{{STICKY}}", $sticky)
$html = $html.Replace("{{YEAR}}", (Get-Date).Year.ToString())
$html = $html.Replace("{{GENERATED}}", (Get-Date).ToString("dd.MM.yyyy"))
[IO.File]::WriteAllText((Join-Path $out "index.html"), $html, (New-Object System.Text.UTF8Encoding($false)))

Write-Host ""
Write-Host "Готово. Папка для выгрузки в S3: $out"
Write-Host ("  Текущая версия:  {0}" -f $Version)
Write-Host ("  Предыдущая:      {0}" -f ($(if ($prevVersion) { $prevVersion } else { "нет" })))
Write-Host ("  Android APK:     {0}" -f ($androidFiles.Count))
Write-Host ("  Windows exe:     {0}" -f ($windowsFiles.Count))
Write-Host "  Скопируйте ВСЮ эту папку в S3 (public-read), index-документ — index.html."
