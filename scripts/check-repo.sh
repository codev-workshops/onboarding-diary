#!/usr/bin/env bash
# Repository checks run in CI: required docs/files exist and no obvious secrets are committed.
set -euo pipefail
cd "$(dirname "$0")/.."

required=(
  AGENTS.md
  .env.example
  docs/requirements.md
  docs/api-spec.md
  docs/database-design.md
  docs/decisions.md
  docs/testing.md
  docs/local-setup.md
  docs/openapi.yaml
)

status=0
for f in "${required[@]}"; do
  if [[ -s "$f" ]]; then
    echo "ok       $f"
  else
    echo "MISSING  $f (must exist and be non-empty)"
    status=1
  fi
done

# Real env files must never be committed; only .env.example.
if git ls-files | grep -E '(^|/)\.env($|\.)' | grep -v '\.env\.example$'; then
  echo "ERROR: committed .env file(s) above — remove them and use .env.example"
  status=1
fi

exit "$status"
