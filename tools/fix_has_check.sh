#!/usr/bin/env bash
# CLAUDE.md "Bugs become checks": a branch with a fix commit also adds or changes a test and its row in docs/BUGS.md.
set -euo pipefail

base=$(git merge-base origin/main HEAD)
fixes=$(git log --format=%s "$base"..HEAD | grep -E '^fix(\(|!|:)' || true)
if [ -z "$fixes" ]; then
  echo "No fix commits on this branch."
  exit 0
fi
files=$(git diff --name-only "$base" HEAD)
missing=()
grep -qx 'docs/BUGS.md' <<<"$files" || missing+=("a row in docs/BUGS.md (what broke, why, which test catches it)")
grep -qE '/src/(test|screenshotTest)/' <<<"$files" || missing+=("a test that fails without the fix")
if [ ${#missing[@]} -gt 0 ]; then
  echo "This branch fixes a bug:"
  echo "$fixes" | sed 's/^/  /'
  echo "but it has no:"
  printf '  %s\n' "${missing[@]}"
  exit 1
fi
echo "Fix commits come with a test and a docs/BUGS.md row."
