#!/bin/sh
# Rebuilds app/webApp/dist, the built web app that the Docker image serves (see Dockerfile), from
# the committed code: commit your changes first, then run this before building the image.
# app/webApp/dist is build output and is not committed (see .gitignore).
#
# It builds in a separate worktree in a neutral folder, because the compiler writes the absolute
# path of the build folder into the .wasm file and that path should not end up in the repository.
# Set WEB_DIST_BUILD_DIR to use another folder.
set -e

root=$(git rev-parse --show-toplevel)
if [ -n "$WEB_DIST_BUILD_DIR" ]; then
  dir=$WEB_DIST_BUILD_DIR
elif [ -d /c ]; then
  dir=/c/incident-web-build # Windows (Git Bash)
else
  dir=/tmp/incident-web-build
fi

if [ -d "$dir/.git" ] || [ -f "$dir/.git" ]; then
  git -C "$dir" checkout --quiet --detach "$(git -C "$root" rev-parse HEAD)"
else
  git -C "$root" worktree add --detach "$dir" HEAD
fi

if ! (cd "$dir" && sh ./kotlin build -m webApp -v release); then
  rm -rf "$dir/build/tasks/_webApp_npmInstallWasmJs/node_modules/.bin"
  (cd "$dir" && sh ./kotlin build -m webApp -v release)
fi

rm -rf "$root/app/webApp/dist"
cp -r "$dir/build/tasks/_webApp_buildWasmJsAppWasmJsRelease" "$root/app/webApp/dist"
echo "app/webApp/dist rebuilt from $(git -C "$root" rev-parse --short HEAD)"
