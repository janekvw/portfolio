#!/usr/bin/env bash
# Copies the database and the uploaded images to /srv/portfolio/backups and keeps a week of them.
# A systemd timer runs it every night (deploy/portfolio-backup.timer); by hand:
#   sudo -u deploy portfolio-backup
# The copies stay on the server, so they help after a mistake (something deleted in the CMS, a bad
# update), not when the whole server is lost. Restoring is explained in the README.
#
# Installed as /usr/local/bin/portfolio-backup, owned by root.
set -euo pipefail

KEEP_DAYS=7
# The copies hold visitors' messages: only the deploy user and its group may read them.
umask 027
cd /srv/portfolio

# Not at the same time as a deploy, which restarts the database.
exec 9>.deploy.lock
flock 9

mkdir -p -m 750 backups
stamp=$(date +%Y-%m-%d-%H%M)

# pg_dump makes a consistent copy while the site keeps running. The custom format is compressed
# and lets pg_restore put back single tables too.
docker compose exec -T db pg_dump -U portfolio -d portfolio --format=custom >"backups/database-$stamp.tmp"
mv "backups/database-$stamp.tmp" "backups/database-$stamp.dump"

# The images volume, read-only, packed by a short-lived container. The postgres image is used
# because it is already on the server and has tar.
docker run --rm -v portfolio-live_uploads:/data:ro postgres:18 tar -C /data -cf - . \
  | gzip >"backups/uploads-$stamp.tmp"
mv "backups/uploads-$stamp.tmp" "backups/uploads-$stamp.tar.gz"

# Older copies go, and so do leftovers of an attempt that failed halfway.
find backups -name '*.tmp' -delete
find backups -type f -mtime +$((KEEP_DAYS - 1)) -delete

echo "Backup ready: $(du -sh backups | cut -f1) in /srv/portfolio/backups"
