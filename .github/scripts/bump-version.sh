#!/usr/bin/env bash
# Sets version.properties on a pull request branch to the next semantic version after the base
# branch's version. Always computed from the base branch, so re-running never bumps twice.
#
# The bump comes from Conventional Commits in the PR title and the PR's commits:
#   type!: ... or BREAKING CHANGE: ...  -> major
#   feat: ...                           -> minor
#   anything else                       -> patch
#
# Env: BASE_REF (e.g. main), PR_TITLE, SKIP_BUMP ("true" keeps the base version).
# Writes version, code, bump and changed to $GITHUB_OUTPUT when set.
set -euo pipefail

file=version.properties
base="origin/${BASE_REF:?BASE_REF is required}"

prop() { sed -n "s/^$1=//p" | head -n 1 | tr -d '[:space:]'; }

if git cat-file -e "$base:$file" 2>/dev/null; then
  base_props=$(git show "$base:$file")
  base_name=$(prop versionName <<<"$base_props")
  base_code=$(prop versionCode <<<"$base_props")
else
  # Bootstrap: before version.properties existed, the version lived in the Gradle file.
  gradle=$(git show "$base:app/build.gradle.kts")
  base_name=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' <<<"$gradle" | head -n 1)
  base_code=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' <<<"$gradle" | head -n 1)
fi

IFS=. read -r major minor patch _ <<<"$base_name"
major=${major:-0}
minor=${minor:-0}
patch=${patch:-0}
for n in "$major" "$minor" "$patch" "$base_code"; do
  if [[ ! $n =~ ^[0-9]+$ ]]; then
    echo "::error::Could not parse base version '$base_name' ($base_code) from $base"
    exit 1
  fi
done

if [[ ${SKIP_BUMP:-false} == true ]]; then
  bump=none
  code=$base_code
else
  # Exclude this workflow's own commits so they don't count toward the bump.
  messages=$(git log --format=%B "$base..HEAD" --invert-grep --grep='^chore(version): ')
  text=$(printf '%s\n%s\n' "${PR_TITLE:-}" "$messages")
  if grep -qE '^[[:alnum:]]+(\([^)]*\))?!:|^BREAKING[ -]CHANGE:' <<<"$text"; then
    bump=major; major=$((major + 1)); minor=0; patch=0
  elif grep -qE '^feat(\([^)]*\))?:' <<<"$text"; then
    bump=minor; minor=$((minor + 1)); patch=0
  else
    bump=patch; patch=$((patch + 1))
  fi
  code=$((base_code + 1))
fi
version="$major.$minor.$patch"

cat >"$file" <<EOF
# App version, bumped automatically on pull requests by .github/workflows/version-bump.yml.
versionName=$version
versionCode=$code
EOF

if [[ -n $(git status --porcelain -- "$file") ]]; then changed=true; else changed=false; fi
echo "Base $base_name ($base_code) -> $version ($code), bump: $bump, changed: $changed"

if [[ -n ${GITHUB_OUTPUT:-} ]]; then
  {
    echo "version=$version"
    echo "code=$code"
    echo "bump=$bump"
    echo "changed=$changed"
  } >>"$GITHUB_OUTPUT"
fi
