#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
KIBANA_URL="${KIBANA_URL:-http://localhost:5601}"
FILE="$ROOT_DIR/elk/kibana/saved-objects.ndjson"

echo "Waiting for Kibana at $KIBANA_URL..."
until curl -fsS "$KIBANA_URL/api/status" >/dev/null 2>&1; do
  sleep 3
done

curl -fsS -X POST "$KIBANA_URL/api/saved_objects/_import?createNewCopies=true" \
  -H "kbn-xsrf: true" \
  --form "file=@$FILE"

echo
echo "Kibana saved objects imported."
