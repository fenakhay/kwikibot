#!/usr/bin/env bash
set -euo pipefail

out="$(cd "$(dirname "${1:?usage: build_docs.sh OUT_DIR}")" && pwd)/$(basename "$1")"
repo="$(git rev-parse --show-toplevel)"

build() {
  local dir="$1" target="$2" version="$3"
  rm -rf "$dir/docs/brand"
  mkdir -p "$dir/docs/brand" "$target/api"
  cp "$dir"/brand/*.svg "$dir/docs/brand/"
  if [[ -n "$version" ]]; then
    (cd "$dir" && python3 .github/scripts/update_readme.py "$version")
  fi
  (cd "$dir" && zensical build --clean --strict)
  cp -R "$dir/site/." "$target/"
  (cd "$dir" && ./gradlew :dokkaGenerate ${version:+-PreleaseVersion=$version} --stacktrace)
  cp -R "$dir/build/dokka/html/." "$target/api/"
}

rm -rf "$out"
build "$repo" "$out/dev" ""

tag="$(git -C "$repo" tag -l 'v*' --sort=-v:refname | head -1)"
if [[ -n "$tag" ]] && git -C "$repo" cat-file -e "$tag:zensical.toml" 2>/dev/null; then
  release="$(mktemp -d)/release"
  git -C "$repo" worktree add --detach "$release" "$tag"
  build "$release" "$out" "${tag#v}"
  git -C "$repo" worktree remove --force "$release"
  echo "The site's root documents $tag, and /dev/ documents $(git -C "$repo" rev-parse --short HEAD)"
else
  cp -R "$out/dev/." "$out/"
  echo "No release has documentation yet, so the site's root documents $(git -C "$repo" rev-parse --short HEAD) too"
fi
