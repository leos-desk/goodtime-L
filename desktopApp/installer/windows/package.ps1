# SPDX-License-Identifier: GPL-3.0-or-later
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$JdkPath,
    [Parameter(Mandatory)][string]$WixPath,
    [Parameter(Mandatory)][string]$AppImage,
    [Parameter(Mandatory)][string]$OutputDirectory,
    [Parameter(Mandatory)][string]$Version,
    [Parameter(Mandatory)][string]$UpgradeUuid
)
$ErrorActionPreference = 'Stop'

$jpackage = (Resolve-Path -LiteralPath (Join-Path $JdkPath 'bin/jpackage.exe')).Path
$wix = (Resolve-Path -LiteralPath $WixPath).Path
$source = (Resolve-Path -LiteralPath $AppImage).Path
$destination = (New-Item -ItemType Directory -Force -Path $OutputDirectory).FullName
$languages = Get-Content -LiteralPath "$PSScriptRoot/languages.json" -Raw -Encoding UTF8 | ConvertFrom-Json
$template = Get-Content -LiteralPath "$PSScriptRoot/ui.wxf" -Raw -Encoding UTF8
$utf8 = New-Object System.Text.UTF8Encoding($false)
$previousPath = $env:PATH
$env:PATH = "$wix;$previousPath"

# Keep WiX working paths short, including files deep inside the application image.
$tempRoot = (Resolve-Path -LiteralPath ([IO.Path]::GetTempPath())).Path.TrimEnd('\')
$stage = (New-Item -ItemType Directory -Path (Join-Path $tempRoot ("msi-" + [Guid]::NewGuid().ToString("N").Substring(0, 8)))).FullName
try {
    $closeApp = Join-Path $stage 'CloseRunningApp.exe'
    $compiler = Join-Path $env:WINDIR 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
    $closeAppSource = (Resolve-Path -LiteralPath "$PSScriptRoot/CloseRunningApp.cs").Path
    & $compiler /nologo /target:winexe /platform:x64 /optimize+ "/out:$closeApp" "$closeAppSource"
    if ($LASTEXITCODE) { throw "Goodtime-L upgrade helper build failed with exit code $LASTEXITCODE." }

    $packagedImage = Join-Path $stage 'app'
    Copy-Item -LiteralPath $source -Destination $packagedImage -Recurse
    $launcher = Join-Path $packagedImage 'app/Goodtime-L.cfg'
    $settings = [IO.File]::ReadAllLines($launcher) | Where-Object { $_ -notmatch '^java-options=-D(goodtime\.desktop\.dataDir|skiko\.data\.path)=' }
    [IO.File]::WriteAllLines($launcher, [string[]]$settings, $utf8)
    $name = "Goodtime-L-$Version.msi"
    # jpackage otherwise derives a different product ID for each localized package.
    $hasher = [Security.Cryptography.SHA256]::Create()
    try {
        $identity = [Text.Encoding]::UTF8.GetBytes("$UpgradeUuid/$Version")
        $digest = $hasher.ComputeHash($identity)
        $productCode = [Guid]::new([byte[]]$digest[0..15])
    } finally {
        $hasher.Dispose()
    }

    Add-Type -Path "$PSScriptRoot/MsiLanguages.cs"
    foreach ($locale in $languages.PSObject.Properties) {
        $strings = $locale.Value
        $root = (New-Item -ItemType Directory -Path (Join-Path $stage $locale.Name)).FullName
        $resources = (New-Item -ItemType Directory -Path (Join-Path $root 'resources')).FullName
        $ui = $template.Replace('@Title@', [Security.SecurityElement]::Escape($strings.title)).
            Replace('@Description@', [Security.SecurityElement]::Escape($strings.description)).
            Replace('@PathLabel@', [Security.SecurityElement]::Escape($strings.pathLabel)).
            Replace('@LegacyError@', [Security.SecurityElement]::Escape($strings.legacyError)).
            Replace('@OpenApp@', [Security.SecurityElement]::Escape($strings.openApp)).
            Replace('@DesktopShortcut@', [Security.SecurityElement]::Escape($strings.desktopShortcut)).
            Replace('@ProductCode@', $productCode.ToString()).
            Replace('@CloseApp@', [Security.SecurityElement]::Escape($closeApp))
        [IO.File]::WriteAllText("$resources/ui.wxf", $ui, $utf8)
        [IO.File]::WriteAllText("$resources/overrides.wxi", @"
<?xml version="1.0" encoding="utf-8"?>
<Include>
  <?undef JpProductLanguage?>
  <?define JpProductLanguage=$($strings.id)?>
  <?undef JpProductCode?>
  <?define JpProductCode=$($productCode)?>
</Include>
"@, $utf8)
        & $jpackage "-J-Duser.language=$($strings.language)" "-J-Duser.country=$($strings.country)" `
            --type msi --name Goodtime-L --app-version $Version --app-image $packagedImage `
            --win-per-user-install --win-dir-chooser --win-upgrade-uuid $UpgradeUuid `
            --verbose --resource-dir $resources --temp (Join-Path $root 'wix') --dest $root
        if ($LASTEXITCODE) { throw "jpackage failed for $($locale.Name) with exit code $LASTEXITCODE." }
        [Goodtime.Installer.MsiLanguages]::ConfigurePackage((Join-Path $root $name))
    }

    $basePath = Join-Path (Join-Path $stage 'en-US') $name
    $result = Join-Path $stage $name
    Copy-Item -LiteralPath $basePath -Destination $result
    $localized = @($languages.PSObject.Properties | Where-Object Name -ne 'en-US')
    $packages = [string[]]@($localized | ForEach-Object { Join-Path (Join-Path $stage $_.Name) $name })
    $ids = [int[]]@($localized | ForEach-Object { $_.Value.id })
    [Goodtime.Installer.MsiLanguages]::Embed($result, $packages, $ids)
} finally {
    $env:PATH = $previousPath
}
$published = Join-Path $destination $name
Move-Item -LiteralPath $result -Destination $published -Force
# This directory was created by this invocation and contains only intermediate build output.
$resolvedStage = (Resolve-Path -LiteralPath $stage).Path
if ((Split-Path -Parent $resolvedStage) -eq $tempRoot -and (Split-Path -Leaf $resolvedStage) -match '^msi-[0-9a-f]{8}$') {
    try {
        Remove-Item -LiteralPath $resolvedStage -Recurse -Force -ErrorAction Stop
    } catch {
        Write-Warning "The completed MSI is available, but the staging directory could not be removed: $resolvedStage"
    }
}
Get-Item -LiteralPath $published
