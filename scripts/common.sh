#!/usr/bin/env bash
set -euo pipefail
action="${1:?action required}"
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"
case "$action" in
  check-prerequisites)
    for command in java javac node npm docker; do
      if command -v "$command" >/dev/null; then echo "PASS: $command"; else echo "MISSING: $command" >&2; exit 1; fi
    done ;;
  build)
    (cd backend && sh ./mvnw clean verify)
    (cd frontend && npm install && npm run build) ;;
  start)
    command -v docker >/dev/null || { echo 'Docker is required' >&2; exit 1; }
    docker compose up --build -d ;;
  stop)
    command -v docker >/dev/null || { echo 'Docker is required' >&2; exit 1; }
    docker compose down ;;
  test-all)
    failures=0
    (cd backend && sh ./mvnw clean verify) || failures=$((failures+1))
    (cd frontend && npm install && npm run build && npm run lint && npm run test) || failures=$((failures+1))
    if (( failures > 0 )); then echo "$failures verification groups failed" >&2; exit 1; fi
    echo 'All executable build and test steps passed. Runtime integration requires Docker.' ;;
  health-check|verify-apis)
    curl --fail --silent --show-error http://localhost:8080/actuator/health
    curl --fail --silent --show-error http://localhost:5173/ >/dev/null
    echo 'Health checks passed; business API assertions require seeded synthetic IDs.' ;;
  generate-coverage)
    (cd backend && sh ./mvnw clean verify)
    echo 'Inspect backend/services/*/target/site/jacoco/index.html and jacoco.xml.' ;;
  *) echo "Unknown action: $action" >&2; exit 2 ;;
esac
