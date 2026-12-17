#!/usr/bin/env bash
set -euo pipefail
BASE="${NEXUS_BASE_URL:-http://127.0.0.1:8080}"
PORTAL="${NEXUS_PORTAL_URL:-http://127.0.0.1:8088}"
ADMIN_USER="${NEXUS_ADMIN_USERNAME:-admin}"
ADMIN_PASS="${NEXUS_ADMIN_PASSWORD:-admin123}"
PLUGIN_KEY="${NEXUS_PLUGIN_KEY:-dev-plugin-key}"
PY="${PYTHON:-python}"
echo "[1/7] portal: $PORTAL"
curl -fsS -o /dev/null "$PORTAL/"
echo "[2/7] login"
TOKEN=$(curl -fsS -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$ADMIN_USER\",\"password\":\"$ADMIN_PASS\"}" | "$PY" -c "import sys,json;print(json.load(sys.stdin)['accessToken'])")
AUTH="Authorization: Bearer $TOKEN"
echo "[3/7] plugins + enable mock/ask-kb"
curl -fsS "$BASE/api/v1/plugins/reload" -X POST -H "$AUTH" -o /dev/null
PLUGINS=$(curl -fsS "$BASE/api/v1/plugins" -H "$AUTH")
for KEY in mock-adapter ask-kb; do
  PID=$(echo "$PLUGINS" | "$PY" -c "import sys,json
key=sys.argv[1]
for p in json.load(sys.stdin):
    if p['pluginId']==key: print(p['id']); break
" "$KEY")
  if [ -n "$PID" ]; then
    curl -sS -o /dev/null -X POST "$BASE/api/v1/plugins/$PID/enable" -H "$AUTH" || true
  fi
done
echo "[4/7] available chat plugins"
curl -fsS "$BASE/api/v1/chat/plugins" -H "$AUTH" | "$PY" -c "import sys,json;print([p['pluginId'] for p in json.load(sys.stdin)])"
echo "[5/7] chat mock-adapter"
CONV=$(curl -fsS -X POST "$BASE/api/v1/chat/conversations" -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"pluginId":"mock-adapter","title":"smoke"}' | "$PY" -c "import sys,json;print(json.load(sys.stdin)['id'])")
SSE_LOG=$(mktemp)
curl -fsS -N -X POST "$BASE/api/v1/chat/stream" -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"conversationId\":$CONV,\"pluginId\":\"mock-adapter\",\"query\":\"smoke test\"}" > "$SSE_LOG"
grep -E "^event:" "$SSE_LOG" | tr '\n' ' '
echo
rm -f "$SSE_LOG"
echo "[6/7] audit latest"
curl -fsS "$BASE/api/v1/audit-logs?limit=5" -H "$AUTH" | "$PY" -c "import sys,json;print([(x['action'],x['resource']) for x in json.load(sys.stdin)])"
echo "[7/7] model calls stats"
curl -fsS "$BASE/api/v1/model-calls/stats?days=7" -H "$AUTH" | "$PY" -c "import sys,json;d=json.load(sys.stdin);print('total=',d['totalCalls'],'successRate=',d['successRate'])"
echo "SMOKE OK"
