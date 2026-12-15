param([string]$BuildDir)

$ErrorActionPreference = 'Stop'

$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$tasksDir = Join-Path $root 'build\tasks'
$catalogPath = Join-Path $root 'libs.versions.toml'
$catalog = [System.IO.File]::ReadAllText($catalogPath)
$versionMatch = [regex]::Match($catalog, '(?m)^maplibre\s*=\s*"([^"]+)"\s*$')
if (-not $versionMatch.Success) {
    throw 'Could not read the MapLibre Compose version from libs.versions.toml.'
}
$version = $versionMatch.Groups[1].Value

if ($BuildDir) {
    if ([System.IO.Path]::IsPathRooted($BuildDir)) {
        $buildDirPath = $BuildDir
    } else {
        $buildDirPath = Join-Path $root $BuildDir
    }
} else {
    $buildCandidates = @(
        @(
            (Join-Path $tasksDir '_webApp_buildWasmJsAppWasmJsDebug'),
            (Join-Path $tasksDir '_webApp_buildWasmJsAppWasmJsRelease')
        ) | Where-Object { Test-Path (Join-Path $_ 'import-map-loader.js') } |
            Sort-Object { (Get-Item $_).LastWriteTimeUtc } -Descending
    )
    if (-not $buildCandidates) {
        throw 'Build webApp for wasmJs first so its import-map-loader.js and npm dependencies exist.'
    }
    $buildDirPath = $buildCandidates[0]
}

$loaderPath = Join-Path $buildDirPath 'import-map-loader.js'
if (-not (Test-Path $loaderPath)) {
    throw "No import-map-loader.js found in '$buildDirPath'. Build webApp for wasmJs first."
}

$npmNodeModules = Join-Path $tasksDir '_webApp_npmInstallWasmJs\node_modules'
$pnpmStore = Join-Path $npmNodeModules '.pnpm'
$vtPbfStore = Get-ChildItem $pnpmStore -Directory -Filter '@maplibre+vt-pbf@*' |
    Where-Object {
        (Test-Path (Join-Path $_.FullName 'node_modules\pbf\index.js')) -and
        (Test-Path (Join-Path $_.FullName 'node_modules\@mapbox\point-geometry\index.js'))
    } | Select-Object -First 1
if (-not $vtPbfStore) {
    throw 'Could not find vt-pbf and its pbf/point-geometry dependencies. Build webApp for wasmJs first.'
}

$resourceRoot = Join-Path $root 'app\webApp\resources'
$maplibreTarget = Join-Path $resourceRoot 'maplibre-compose\maplibre-gl'
$pbfTarget = Join-Path $resourceRoot 'js-deps\pbf'
$pointGeometryTarget = Join-Path $resourceRoot 'js-deps\@mapbox\point-geometry'
New-Item -ItemType Directory -Path $maplibreTarget, $pbfTarget, $pointGeometryTarget -Force | Out-Null

$archivePath = Join-Path $root "build\maplibre-compose-wasm-js-$version.klib"
$archiveUrl = "https://repo.maven.apache.org/maven2/org/maplibre/compose/maplibre-compose-wasm-js/$version/maplibre-compose-wasm-js-$version.klib"
try {
    Invoke-WebRequest -Uri $archiveUrl -OutFile $archivePath -UseBasicParsing
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [System.IO.Compression.ZipFile]::OpenRead($archivePath)
    try {
        foreach ($file in @('index.mjs', 'maplibre-gl-shared.mjs', 'maplibre-gl.mjs', 'worker-source.mjs', 'worker.mjs')) {
            $entry = $archive.GetEntry("maplibre-gl/$file")
            if (-not $entry) {
                throw "MapLibre Compose $version does not contain maplibre-gl/$file."
            }
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $maplibreTarget $file), $true)
        }
        $license = $archive.GetEntry('maplibre-gl/LICENSE.txt')
        if ($license) {
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($license, (Join-Path $maplibreTarget 'LICENSE.txt'), $true)
        }
    } finally {
        $archive.Dispose()
    }
} finally {
    Remove-Item -LiteralPath $archivePath -Force -ErrorAction SilentlyContinue
}

$pbfSource = Join-Path $vtPbfStore.FullName 'node_modules\pbf'
$pointGeometrySource = Join-Path $vtPbfStore.FullName 'node_modules\@mapbox\point-geometry'
Copy-Item -LiteralPath (Join-Path $pbfSource 'index.js') -Destination (Join-Path $pbfTarget 'index.js') -Force
Copy-Item -LiteralPath (Join-Path $pointGeometrySource 'index.js') -Destination (Join-Path $pointGeometryTarget 'index.js') -Force
foreach ($licenseName in @('LICENSE', 'LICENSE.md', 'LICENSE.txt')) {
    $pbfLicense = Join-Path $pbfSource $licenseName
    $pointGeometryLicense = Join-Path $pointGeometrySource $licenseName
    if (Test-Path $pbfLicense) {
        Copy-Item -LiteralPath $pbfLicense -Destination (Join-Path $pbfTarget $licenseName) -Force
    }
    if (Test-Path $pointGeometryLicense) {
        Copy-Item -LiteralPath $pointGeometryLicense -Destination (Join-Path $pointGeometryTarget $licenseName) -Force
    }
}

$loader = [System.IO.File]::ReadAllText($loaderPath)
$mapMatch = [regex]::Match($loader, 'JSON\.stringify\((\{[\s\S]*?\})\);')
if (-not $mapMatch.Success) {
    throw "Could not parse the generated import map in '$loaderPath'."
}
$generatedMap = $mapMatch.Groups[1].Value | ConvertFrom-Json
$imports = [ordered]@{}
foreach ($property in $generatedMap.imports.PSObject.Properties) {
    $imports[$property.Name] = $property.Value
}
$imports['maplibre-compose/maplibre-gl/index.mjs'] = './maplibre-compose/maplibre-gl/index.mjs'
$imports['pbf'] = './js-deps/pbf/index.js'
$imports['@mapbox/point-geometry'] = './js-deps/@mapbox/point-geometry/index.js'
$importMapJson = ([ordered]@{ imports = $imports } | ConvertTo-Json -Depth 20)

$indexPath = Join-Path $resourceRoot 'index.html'
$index = [System.IO.File]::ReadAllText($indexPath)
$startMarker = '<!-- MAPLIBRE_IMPORT_MAP_START -->'
$endMarker = '<!-- MAPLIBRE_IMPORT_MAP_END -->'
$start = $index.IndexOf($startMarker, [System.StringComparison]::Ordinal)
$end = $index.IndexOf($endMarker, [System.StringComparison]::Ordinal)
if ($start -lt 0 -or $end -lt $start) {
    throw "Expected import-map markers were not found in '$indexPath'."
}
$before = $index.Substring(0, $start + $startMarker.Length)
$after = $index.Substring($end)
$block = "`n<script type=`"importmap`">`n$importMapJson`n</script>`n"
$updatedIndex = $before + $block + $after
[System.IO.File]::WriteAllText($indexPath, $updatedIndex, [System.Text.UTF8Encoding]::new($false))

Write-Host "Updated web MapLibre assets and import map for version $version."