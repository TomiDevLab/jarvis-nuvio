#!/usr/bin/env bash
# Daily tracking/subtree sync for one upstream module.
# Args: key repo license dir1 [dir2]
# Conflict or unported change -> issue, nothing published.
set -euo pipefail
KEY="$1"; REPO="$2"; LICENSE="$3"; shift 3
git config user.name "TomiDevLab"
git config user.email "TomiDevLab@users.noreply.github.com"
TRACK=.github/upstream-tracking.json
UPSTREAM="https://github.com/$REPO.git"
SYMREF=$(git ls-remote --symref "$UPSTREAM" HEAD)
BRANCH=$(echo "$SYMREF" | awk '/^ref:/{sub("refs/heads/","",$2); print $2}')
COMMIT=$(echo "$SYMREF" | awk '$2=="HEAD"{print $1}')
RELEASE=$(gh api "repos/$REPO/releases/latest" --jq .tag_name 2>/dev/null || true)
OLD_COMMIT=$(jq -r --arg k "$KEY" '.[$k].commit // empty' "$TRACK")
OLD_RELEASE=$(jq -r --arg k "$KEY" '.[$k].latestRelease // empty' "$TRACK")
echo "$KEY $BRANCH @ $COMMIT (release: ${RELEASE:-none}); recorded: ${OLD_COMMIT:-none}"
[ "$COMMIT" = "$OLD_COMMIT" ] && [ "$RELEASE" = "$OLD_RELEASE" ] && { echo "No change."; exit 0; }
MODULE_DIR=""
for d in "$@"; do [ -d "$d" ] && MODULE_DIR="$d" && break; done
record() {
  jq --arg k "$KEY" --arg c "$COMMIT" --arg r "$RELEASE" --arg m "$MODULE_DIR" \
    '.[$k].commit=$c | .[$k].latestRelease=(if $r=="" then null else $r end)
     | .[$k].moduleDir=(if $m=="" then null else $m end)' "$TRACK" > "$TRACK.tmp"
  mv "$TRACK.tmp" "$TRACK"
}
issue_once() {
  if [ -z "$(gh issue list --repo "$GITHUB_REPOSITORY" --state open --search "in:title \"$1\"" --json number --jq '.[0].number // empty')" ]; then
    gh issue create --repo "$GITHUB_REPOSITORY" --title "$1" --body "$2"
  fi
}
if [ -n "$MODULE_DIR" ] && [ -n "$OLD_COMMIT" ]; then
  git remote add "$KEY-upstream" "$UPSTREAM" 2>/dev/null || true
  git fetch "$KEY-upstream" "$BRANCH"
  if ! git subtree pull --prefix="$MODULE_DIR" "$KEY-upstream" "$BRANCH" --squash -m "Sync $KEY upstream"; then
    git merge --abort || true
    issue_once "Upstream sync conflict: $KEY ($(date +%F))" "Daily sync could not merge $REPO ($LICENSE) into $MODULE_DIR. Nothing pushed or published. Resolve manually keeping Jarvis design/name/languages and $LICENSE attribution."
    exit 1
  fi
  record; git add "$TRACK"; git commit -m "Track $KEY upstream $COMMIT" || true
  git push origin dev
  gh workflow run jarvis-nuvio-build.yml --ref dev
  exit 0
fi
record; git add "$TRACK"; git commit -m "Track $KEY upstream $COMMIT"; git push origin dev
if [ -n "$OLD_COMMIT" ]; then
  issue_once "$KEY update available: ${RELEASE:-$COMMIT}" "$REPO ($LICENSE) has a new commit $COMMIT on $BRANCH. Feature set is integrated natively in the YouTube module (Jarvis design); port relevant changes, keep $LICENSE attribution, build green, then publish. Nothing was auto-published."
fi
