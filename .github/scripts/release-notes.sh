#!/bin/sh
# Writes release notes for a tag from the Conventional Commit subjects since the previous tag,
# or prints .github/release-notes/<tag>.md when a tag is given and that file exists.
# Usage: release-notes.sh <tag-or-commit> [tag] > notes.md
set -eu
to="$1"
tag="${2:-}"
written="$(dirname "$0")/../release-notes/$tag.md"
if [ -n "$tag" ] && [ -f "$written" ]; then
  cat "$written"
  exit 0
fi

previous=$(git describe --tags --abbrev=0 "$to^" 2>/dev/null || true)
range="${previous:+$previous..}$to"

section() {
  title="$1"; types="$2"
  lines=$(git log --no-merges --reverse --format='%s' "$range" \
    | grep -E "^($types)(\([^)]*\))?!?: " \
    | sed -E 's/^[a-z]+\(([^)]*)\)!?: (.*)$/- **\1:** \2/; s/^[a-z]+!?: (.*)$/- \1/' || true)
  [ -n "$lines" ] && printf '## %s\n\n%s\n\n' "$title" "$lines"
  return 0
}

section "New" "feat"
section "Fixed" "fix"
section "Faster" "perf"
[ -n "$previous" ] && printf 'Changes since %s.\n' "$previous"
exit 0
