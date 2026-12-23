param(
    [Parameter(Mandatory = $true)]
    [string]$ZipPath
)

$ErrorActionPreference = "Stop"
$repoRoot = (Get-Location).Path
$projectRoot = Join-Path $repoRoot "engine-main\client\Shells\Android\Blockmango"
if (-not (Test-Path (Join-Path $projectRoot "app\build.gradle"))) {
    throw "Run this script from the repository root (the folder containing engine-main)."
}
if (-not (Test-Path $ZipPath -PathType Leaf)) { throw "ZIP not found: $ZipPath" }

$tempRoot = Join-Path ([System.IO.Path]::GetTempPath()) ("bmg-package-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tempRoot | Out-Null
try {
    Expand-Archive -LiteralPath (Resolve-Path $ZipPath).Path -DestinationPath $tempRoot
    $packageRoot = Get-ChildItem -LiteralPath $tempRoot -Directory -Recurse |
        Where-Object {
            (Test-Path (Join-Path $_.FullName "assets")) -and
            (Test-Path (Join-Path $_.FullName "res")) -and
            (Test-Path (Join-Path $_.FullName "lib"))
        } | Select-Object -First 1
    if (-not $packageRoot) { throw "Could not find a package root containing assets, res, and lib folders." }

    # Stage decoded Android res separately: merging it straight into app/src/main/res
    # can cause duplicate resource names and missing-reference build failures.
    $targets = @(
        @{ Source = (Join-Path $packageRoot.FullName "assets"); Destination = (Join-Path $projectRoot "app\src\main\assets"); Label = "assets" },
        @{ Source = (Join-Path $packageRoot.FullName "res"); Destination = (Join-Path $projectRoot "app\src\main\bmg-import\res"); Label = "res (staged for selective merge)" },
        @{ Source = (Join-Path $packageRoot.FullName "lib"); Destination = (Join-Path $projectRoot "libs"); Label = "lib" }
    )

    foreach ($target in $targets) {
        New-Item -ItemType Directory -Path $target.Destination -Force | Out-Null
        $files = Get-ChildItem -LiteralPath $target.Source -File -Recurse |
            Where-Object { $_.FullName -notmatch '(?i)discord' }
        $count = 0
        foreach ($file in $files) {
            $relative = $file.FullName.Substring($target.Source.Length).TrimStart([char[]]@('\', '/'))
            $destinationFile = Join-Path $target.Destination $relative
            New-Item -ItemType Directory -Path (Split-Path -Parent $destinationFile) -Force | Out-Null
            Copy-Item -LiteralPath $file.FullName -Destination $destinationFile -Force
            $count++
        }
        Write-Host ("Imported {0}: {1} files (Discord-named paths excluded)" -f $target.Label, $count)
    }

    $arm64 = Join-Path $projectRoot "libs\arm64-v8a"
    if (Test-Path $arm64) {
        $nativeCount = (Get-ChildItem -LiteralPath $arm64 -Filter "*.so" -File).Count
        Write-Host ("ARM64 native libraries present: {0}" -f $nativeCount)
    } else {
        Write-Warning "No libs\arm64-v8a directory found after import."
    }
    Write-Host ""
    Write-Host "Import finished. Files are copied locally only; this script does not commit or upload proprietary assets to GitHub."
}
finally {
    Remove-Item -LiteralPath $tempRoot -Recurse -Force -ErrorAction SilentlyContinue
}
