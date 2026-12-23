#!/usr/bin/env bash
set -euo pipefail

PROFILE="local"
FRONTEND="react"
SELECT_INTERACTIVE=false

usage() {
  echo "Usage: $0 [-p|--profile <profile>] [-f|--frontend <react|angular|jsf>] [-s|--select]"
  echo "  -p, --profile <profile>           Spring profile for Java services (default: local)"
  echo "  -f, --frontend <react|angular|jsf> Frontend to start (default: react)"
  echo "  -s, --select                      Prompt interactively to pick a frontend"
  echo "  -h, --help                        Show this help message"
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
    -f|--frontend)
      if [ $# -lt 2 ] || [ -z "${2:-}" ]; then
        echo "Error: $1 requires react, angular, or jsf." >&2
        usage >&2
        exit 1
      fi
      FRONTEND="$2"
      shift 2
      ;;
    --frontend=*)
      FRONTEND="${1#*=}"
      shift
      ;;
    -s|--select)
      SELECT_INTERACTIVE=true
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

if [ "$SELECT_INTERACTIVE" = true ]; then
  echo "Select a Backgammon frontend to start:"
  echo "  1) React   (frontend-react/   -> http://localhost:5173)"
  echo "  2) Angular (frontend-angular/ -> http://localhost:4200)"
  echo "  3) JSF     (frontend-jsf/     -> http://localhost:8082)"
  read -r -p "Enter choice [1-3] (default: 1): " choice
  case "${choice:-1}" in
    1) FRONTEND="react" ;;
    2) FRONTEND="angular" ;;
    3) FRONTEND="jsf" ;;
    *)
      echo "Error: Invalid selection '$choice'. Please enter 1, 2, or 3." >&2
      exit 1
      ;;
  esac
fi

FRONTEND="$(echo "$FRONTEND" | tr '[:upper:]' '[:lower:]')"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
AUTH_DIR="$ROOT_DIR/auth-service"
BACKEND_DIR="$ROOT_DIR/backend"
NEEDS_NPM=true

case "$FRONTEND" in
  react)
    FRONTEND_LABEL="React (Vite)"
    FRONTEND_DIR="$ROOT_DIR/frontend-react"
    FRONTEND_URL="http://localhost:5173"
    ;;
  angular)
    FRONTEND_LABEL="Angular"
    FRONTEND_DIR="$ROOT_DIR/frontend-angular"
    FRONTEND_URL="http://localhost:4200"
    ;;
  jsf)
    FRONTEND_LABEL="JSF (Spring Boot + JoinFaces)"
    FRONTEND_DIR="$ROOT_DIR/frontend-jsf"
    FRONTEND_URL="http://localhost:8082"
    NEEDS_NPM=false
    ;;
  *)
    echo "Error: Unknown frontend '$FRONTEND'. Expected react, angular, or jsf." >&2
    usage >&2
    exit 1
    ;;
esac

if ! command -v mvn >/dev/null 2>&1; then
  echo "Error: Maven (mvn) is not installed or not in PATH." >&2
  exit 1
fi

if [ "$NEEDS_NPM" = true ] && ! command -v npm >/dev/null 2>&1; then
  echo "Error: npm (Node.js) is not installed or not in PATH." >&2
  exit 1
fi

if [ "$NEEDS_NPM" = true ] && [ ! -d "$FRONTEND_DIR/node_modules" ]; then
  echo "Installing $FRONTEND_LABEL dependencies in $FRONTEND_DIR..."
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

echo "Starting Backgammon frontend [$FRONTEND_LABEL] ($FRONTEND_URL)..."
case "$FRONTEND" in
  react)
    (cd "$FRONTEND_DIR" && npm run dev) &
    ;;
  angular)
    (cd "$FRONTEND_DIR" && npm start) &
    ;;
  jsf)
    (cd "$FRONTEND_DIR" && mvn spring-boot:run "-Dspring-boot.run.profiles=$PROFILE") &
    ;;
esac
FRONTEND_PID=$!

echo ""
echo "All services are starting:"
echo "  Auth:     http://localhost:8081 (profile: $PROFILE)"
echo "  Backend:  http://localhost:8080 (profile: $PROFILE)"
echo "  Frontend: $FRONTEND_URL ($FRONTEND_LABEL)"
echo "Tip: Switch frontend with --frontend react|angular|jsf or --select."
echo "Press Ctrl+C to stop all services."
echo ""

wait -n "$AUTH_PID" "$BACKEND_PID" "$FRONTEND_PID"
