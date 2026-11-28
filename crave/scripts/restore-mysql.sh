#!/usr/bin/env bash
# Restores a Crave MySQL backup (documented recovery procedure, target < 60 minutes).
# Usage: scripts/restore-mysql.sh backups/crave-YYYYMMDD-HHMMSS.sql.gz
# 1) stop the application  2) run this script  3) start the application again
set -euo pipefail
if [ $# -ne 1 ] || [ ! -f "$1" ]; then
  echo "Usage: $0 <backup-file.sql.gz>"; exit 1
fi
gunzip -c "$1" | docker exec -i crave-mysql sh -c 'exec mysql -ucrave -pcrave crave'
echo "Restored $1 - start the application and check http://localhost:8080/actuator/health"
