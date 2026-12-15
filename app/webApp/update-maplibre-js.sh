#!/bin/sh
set -eu

script_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
root=$(CDPATH= cd -- "$script_dir/../.." && pwd)
tasks_dir=$root/build/tasks
version=$(sed -n 's/^maplibre[[:space:]]*=[[:space:]]*"\([^"]*\)"[[:space:]]*$/\1/p' "$root/libs.versions.toml" | head -n 1)
if [ -z "$version" ]; then
  printf '%s\n' 'Could not read the MapLibre Compose version from libs.versions.toml.' >&2
  exit 1
fi

if [ -n "${1:-}" ]; then
  build_dir=$1
  case "$build_dir" in
    /*) ;;
    *) build_dir=$root/$build_dir ;;
  esac
elif [ -f "$tasks_dir/_webApp_buildWasmJsAppWasmJsDebug/import-map-loader.js" ]; then
  build_dir=$tasks_dir/_webApp_buildWasmJsAppWasmJsDebug
elif [ -f "$tasks_dir/_webApp_buildWasmJsAppWasmJsRelease/import-map-loader.js" ]; then
  build_dir=$tasks_dir/_webApp_buildWasmJsAppWasmJsRelease
else
  printf '%s\n' 'Build webApp for wasmJs first so its import-map-loader.js and npm dependencies exist.' >&2
  exit 1
fi

loader=$build_dir/import-map-loader.js
if [ ! -f "$loader" ]; then
  printf 'No import-map-loader.js found in %s. Build webApp for wasmJs first.\n' "$build_dir" >&2
  exit 1
fi

pnpm_store=$tasks_dir/_webApp_npmInstallWasmJs/node_modules/.pnpm
vt_pbf_store=
for candidate in "$pnpm_store"/@maplibre+vt-pbf@*; do
  if [ -f "$candidate/node_modules/pbf/index.js" ] &&
     [ -f "$candidate/node_modules/@mapbox/point-geometry/index.js" ]; then
    vt_pbf_store=$candidate
    break
  fi
done
if [ -z "$vt_pbf_store" ]; then
  printf '%s\n' 'Could not find vt-pbf and its pbf/point-geometry dependencies. Build webApp for wasmJs first.' >&2
  exit 1
fi

resource_root=$root/app/webApp/resources
maplibre_target=$resource_root/maplibre-compose/maplibre-gl
pbf_target=$resource_root/js-deps/pbf
point_geometry_target=$resource_root/js-deps/@mapbox/point-geometry
mkdir -p "$maplibre_target" "$pbf_target" "$point_geometry_target"

archive=$root/build/maplibre-compose-wasm-js-$version.klib
extract_dir=$(mktemp -d "$root/build/maplibre-compose-assets.XXXXXX")
trap 'rm -f "$archive"; rm -rf "$extract_dir"' EXIT HUP INT TERM
curl -fsSL "https://repo.maven.apache.org/maven2/org/maplibre/compose/maplibre-compose-wasm-js/$version/maplibre-compose-wasm-js-$version.klib" -o "$archive"
unzip -q "$archive" 'maplibre-gl/*.mjs' 'maplibre-gl/LICENSE.txt' -d "$extract_dir"
for file in index.mjs maplibre-gl-shared.mjs maplibre-gl.mjs worker-source.mjs worker.mjs; do
  if [ ! -f "$extract_dir/maplibre-gl/$file" ]; then
    printf 'MapLibre Compose %s does not contain maplibre-gl/%s.\n' "$version" "$file" >&2
    exit 1
  fi
  cp "$extract_dir/maplibre-gl/$file" "$maplibre_target/$file"
done
if [ -f "$extract_dir/maplibre-gl/LICENSE.txt" ]; then
  cp "$extract_dir/maplibre-gl/LICENSE.txt" "$maplibre_target/LICENSE.txt"
fi

pbf_source=$vt_pbf_store/node_modules/pbf
point_geometry_source=$vt_pbf_store/node_modules/@mapbox/point-geometry
cp "$pbf_source/index.js" "$pbf_target/index.js"
cp "$point_geometry_source/index.js" "$point_geometry_target/index.js"
for license in LICENSE LICENSE.md LICENSE.txt; do
  [ ! -f "$pbf_source/$license" ] || cp "$pbf_source/$license" "$pbf_target/$license"
  [ ! -f "$point_geometry_source/$license" ] || cp "$point_geometry_source/$license" "$point_geometry_target/$license"
done

node - "$loader" "$resource_root/index.html" <<'NODE'
const fs = require('node:fs');

const [loaderPath, indexPath] = process.argv.slice(2);
const loader = fs.readFileSync(loaderPath, 'utf8');
const match = loader.match(/JSON\.stringify\((\{[\s\S]*?\})\);/);
if (!match) throw new Error(`Could not parse the generated import map in ${loaderPath}`);

const generatedMap = JSON.parse(match[1]);
const imports = {
  ...generatedMap.imports,
  'maplibre-compose/maplibre-gl/index.mjs': './maplibre-compose/maplibre-gl/index.mjs',
  pbf: './js-deps/pbf/index.js',
  '@mapbox/point-geometry': './js-deps/@mapbox/point-geometry/index.js',
};
const importMap = JSON.stringify({ imports }, null, 2);

const startMarker = '<!-- MAPLIBRE_IMPORT_MAP_START -->';
const endMarker = '<!-- MAPLIBRE_IMPORT_MAP_END -->';
const html = fs.readFileSync(indexPath, 'utf8');
const start = html.indexOf(startMarker);
const end = html.indexOf(endMarker);
if (start < 0 || end < start) throw new Error(`Expected import-map markers were not found in ${indexPath}`);

const before = html.slice(0, start + startMarker.length);
const after = html.slice(end);
const block = `\n<script type="importmap">\n${importMap}\n</script>\n`;
fs.writeFileSync(indexPath, before + block + after, 'utf8');
NODE

printf 'Updated web MapLibre assets and import map for version %s.\n' "$version"