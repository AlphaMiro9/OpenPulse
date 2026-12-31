#!/bin/bash
# iroh-ffi publishes no library for Windows on ARM and Intel Macs. Builds the one for this machine
# from the official source into iroh-natives/, under the folder name JNA looks in.
# The version has to match `iroh` in gradle/libs.versions.toml: the Kotlin side checks it on loading.
set -euo pipefail
version=2.0.0
commit=ea9c213ac66d898a4c650c8ae6194ad2a6ed8ccb
case "$(uname -s)-${RUNNER_ARCH:-$(uname -m)}" in
  MINGW*-ARM64 | MSYS*-ARM64) target=aarch64-pc-windows-msvc folder=win32-aarch64 file=iroh_ffi.dll ;;
  Darwin-X64 | Darwin-x86_64) target=x86_64-apple-darwin folder=darwin-x86-64 file=libiroh_ffi.dylib ;;
  *) echo "iroh comes ready-made for this system"; exit 0 ;;
esac
out="$PWD/iroh-natives/$folder"
[ -f "$out/$file" ] && exit 0
work=$(mktemp -d)
git clone -q --depth 1 --branch "v$version" https://github.com/n0-computer/iroh-ffi "$work"
cd "$work"
[ "$(git rev-parse HEAD)" = "$commit" ] || { echo "v$version is not the commit this was checked with"; exit 1; }
rustup target add "$target"
cargo build --release --locked --lib --target "$target"
mkdir -p "$out"
cp "target/$target/release/$file" "$out/"
ls -la "$out"
