#!/usr/bin/env bash
# Decides whether a commit may be released under a tag. Used by the release-gate workflow before anything is
# published for a v* tag, and by scripts/release before a tag is made, so both apply the same rules.
#
# Usage: release-gate.sh <tag> <commit sha> [--wait]
#
# A commit may be released when:
#   1. it is on origin/main (a release is never cut from a branch);
#   2. its VERSION file matches the tag (v0.2.0 releases VERSION 0.2.0);
#   3. every workflow in REQUIRED_WORKFLOWS has a successful run for that exact commit on its push to main, so the
#      backend, frontend and end-to-end tests and the Docker build all passed on what is being shipped.
#
# With --wait, a required run that has not started yet, or is still queued or in progress, is waited for (up to
# WAIT_MINUTES), so a tag pushed straight after a merge is released once CI on main finishes. Without it, a missing
# or unfinished run fails the check. A failed call to the GitHub API is retried while waiting, never read as "no run".
#
# Needs git with origin fetched and the gh CLI signed in (GH_TOKEN in Actions). Exits 0 when the commit may be
# released, 1 with the reason when it may not.
set -euo pipefail

REQUIRED_WORKFLOWS=(ci.yml docker.yml)
WAIT_MINUTES="${WAIT_MINUTES:-60}"
POLL_SECONDS=30

die() {
  echo "::error::Release refused: $*" >&2
  exit 1
}

[[ $# -ge 2 ]] || die "usage: release-gate.sh <tag> <commit sha> [--wait]"
TAG="$1"
SHA="$(git rev-parse "$2^{commit}")"
WAIT=false
[[ "${3:-}" == "--wait" ]] && WAIT=true
REPO="${GITHUB_REPOSITORY:-$(gh repo view --json nameWithOwner --jq .nameWithOwner)}"

[[ "$TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]] || die "$TAG is not a version tag such as v0.2.0-alpha.8"

git fetch --quiet origin main
git merge-base --is-ancestor "$SHA" origin/main || die "$SHA is not on main. Merge it first, then tag main."

VERSION="$(git show "$SHA:VERSION" | tr -d '[:space:]')"
[[ "v$VERSION" == "$TAG" ]] || die "VERSION at $SHA is $VERSION, but the tag is $TAG. Bump VERSION in a pull request first."

# The newest push-to-main run of a workflow for this commit, as "status conclusion", or empty when there is none.
# Fails when the API call fails.
latest_run() {
  gh api "repos/$REPO/actions/workflows/$1/runs?head_sha=$SHA&event=push&branch=main&per_page=1" \
    --jq '.workflow_runs[0] | select(. != null) | "\(.status) \(.conclusion)"'
}

# Waits (with --wait) or refuses, saying why
not_yet() {
  if ! $WAIT || (( $(date +%s) >= deadline )); then
    die "$1"
  fi
  echo "waiting: $1"
  sleep "$POLL_SECONDS"
}

deadline=$(( $(date +%s) + WAIT_MINUTES * 60 ))
for workflow in "${REQUIRED_WORKFLOWS[@]}"; do
  while :; do
    if ! run="$(latest_run "$workflow")"; then
      not_yet "GitHub did not answer about $workflow for $SHA."
      continue
    fi
    status="${run%% *}"
    conclusion="${run#* }"
    if [[ -z "$run" ]]; then
      not_yet "$workflow has not run on main for $SHA. Only a commit CI has tested on main can be released."
    elif [[ "$status" != "completed" ]]; then
      not_yet "$workflow is still '$status' for $SHA. Wait for it to pass, then release."
    elif [[ "$conclusion" == "success" ]]; then
      echo "ok: $workflow passed for $SHA"
      break
    else
      die "$workflow finished '$conclusion' on main for $SHA. Fix main (or re-run it if it was cancelled), then release."
    fi
  done
done

echo "Release $TAG of $SHA may go ahead."
