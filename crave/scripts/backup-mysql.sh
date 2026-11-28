#!/usr/bin/env bash
# Daily MySQL backup for Crave (NFR 4: at most 24 hours of data loss).
# Schedule with cron, e.g.:  0 3 * * *  /path/to/crave/scripts/backup-mysql.sh
# Keeps the 14 most recent backups in ./backups (copy that folder to separate/cloud storage).
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p backups
STAMP=$(date +%Y%m%d-%H%M%S)
FILE="backups/crave-$STAMP.sql.gz"
docker exec crave-mysql sh -c 'exec mysqldump --single-transaction --routines -ucrave -pcrave crave' | gzip > "$FILE"
echo "Backup written to $FILE"
ls -1t backups/crave-*.sql.gz | tail -n +15 | xargs -r rm --
