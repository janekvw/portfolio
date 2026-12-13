#!/usr/bin/env bash
# Puts one version of the site live on the server, or goes back to the version before it.
#
# GitHub runs this over SSH as the user "deploy". That user's key may run nothing else, so the
# requested version arrives in SSH_ORIGINAL_COMMAND. By hand: sudo -u deploy portfolio-deploy <sha>
#
#   <commit sha>  fetch that commit's compose.yaml and images and start them
#   rollback      start the version that ran before the last deploy
#
# Installed as /usr/local/bin/portfolio-deploy, owned by root; the site lives in /srv/portfolio.
set -euo pipefail

# Keep going when the connection drops halfway, so the site is never left half updated.
trap '' HUP

REPOSITORY=janekvw/portfolio
cd /srv/portfolio

# One deploy at a time: a second one waits here until the first has finished.
exec 9>.deploy.lock
flock 9

request=${SSH_ORIGINAL_COMMAND:-${1:-}}

# The running version is stored in .env, so a plain "docker compose up" also uses it.
current=$(sed -n 's/^VERSION=//p' .env)
current=${current:-latest}

set_version() {
  if grep -q '^VERSION=' .env; then
    sed -i "s/^VERSION=.*/VERSION=$1/" .env
  else
    echo "VERSION=$1" >>.env
  fi
}

# Waits until every container reports healthy. The application needs about a minute to start.
start() {
  set_version "$1"
  docker compose up -d --wait --wait-timeout 300 --remove-orphans
}

if [ "$request" = rollback ]; then
  if [ ! -f compose.previous.yaml ] || [ ! -f .previous-version ]; then
    echo "There is no earlier version to go back to."
    exit 1
  fi
  previous=$(cat .previous-version)
  cp compose.previous.yaml compose.yaml
  start "$previous"
  echo "Back on $previous."
  exit 0
fi

if [[ ! $request =~ ^[0-9a-f]{40}$ ]]; then
  echo "Give a full commit sha, or rollback."
  exit 2
fi
new=$request

# Fetch and check everything first. If that fails, the running site has not been touched.
curl -fsS --retry 3 -o compose.next.yaml \
  "https://raw.githubusercontent.com/$REPOSITORY/$new/deploy/compose.yaml"
VERSION=$new docker compose -f compose.next.yaml config --quiet
VERSION=$new docker compose -f compose.next.yaml pull --quiet

if [ "$new" != "$current" ]; then
  cp compose.yaml compose.previous.yaml
  echo "$current" >.previous-version
fi
mv compose.next.yaml compose.yaml

if ! start "$new"; then
  # Only the status, no logs: the GitHub log of this repository is public.
  docker compose ps --format '{{.Service}}: {{.Status}}'
  echo "The new version did not become healthy. Going back to $current."
  cp compose.previous.yaml compose.yaml
  start "$current"
  exit 1
fi

# Old versions are no longer needed on the small disk; GitHub keeps them for a rollback.
docker image prune -af >/dev/null
echo "Live: $new"
