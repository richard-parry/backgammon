#!/usr/bin/env bash
set -euo pipefail

PROFILE="local"

usage() {
  echo "Usage: $0 [-p|--profile <profile>]"
  echo "  -p, --profile <profile>  Spring profile for the backend service (default: local)"
  echo "  -h, --help               Show this help message"
}

while [ $# -gt 0 ]; do
  case "$1" in
    -p|--profile)
      if [ $# -lt 2 ] || [ -z "${2:-}" ]; then
        echo "Error: $1 requires a non-empty profile name." >&2
        usage >&2
        exit 1
      fi
      PROFILE="$2"
      shift 2
      ;;
    --profile=*)
      PROFILE="${1#*=}"
      if [ -z "$PROFILE" ]; then
        echo "Error: --profile requires a non-empty profile name." >&2
        usage >&2
        exit 1
      fi
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Error: Unknown option '$1'." >&2
      usage >&2
      exit 1
      ;;
  esac
done

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
AUTH_DIR="$ROOT_DIR/auth-service"
BACKEND_DIR="$ROOT_DIR/backend"
FRONTEND_DIR="$ROOT_DIR/frontend"

if ! command -v mvn >/dev/null 2>&1; then
  echo "Error: Maven (mvn) is not installed or not in PATH." >&2
  exit 1
fi

if ! command -v npm >/dev/null 2>&1; then
  echo "Error: npm (Node.js) is not installed or not in PATH." >&2
  exit 1
fi

if [ ! -d "$FRONTEND_DIR/node_modules" ]; then
  echo "Installing frontend dependencies..."
  (cd "$FRONTEND_DIR" && npm install)
fi

cleanup() {
  echo ""
  echo "Stopping services..."
  kill "${AUTH_PID:-}" "${BACKEND_PID:-}" "${FRONTEND_PID:-}" 2>/dev/null || true
  wait "${AUTH_PID:-}" "${BACKEND_PID:-}" "${FRONTEND_PID:-}" 2>/dev/null || true
}

trap cleanup INT TERM EXIT

echo "Starting Backgammon auth service (http://localhost:8081, profile: $PROFILE)..."
(cd "$AUTH_DIR" && mvn spring-boot:run "-Dspring-boot.run.profiles=$PROFILE") &
AUTH_PID=$!

echo "Starting Backgammon backend (http://localhost:8080, profile: $PROFILE)..."
(cd "$BACKEND_DIR" && mvn spring-boot:run "-Dspring-boot.run.profiles=$PROFILE") &
BACKEND_PID=$!

echo "Starting Backgammon frontend (http://localhost:5173)..."
(cd "$FRONTEND_DIR" && npm run dev) &
FRONTEND_PID=$!

echo ""
echo "All services are starting:"
echo "  Auth:     http://localhost:8081 (profile: $PROFILE)"
echo "  Backend:  http://localhost:8080 (profile: $PROFILE)"
echo "  Frontend: http://localhost:5173"
echo "Press Ctrl+C to stop all services."
echo ""

wait -n "$AUTH_PID" "$BACKEND_PID" "$FRONTEND_PID"
