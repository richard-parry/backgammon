#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JAR_PATH="$ROOT_DIR/mat-importer/target/backgammon-mat-importer-0.1.0-SNAPSHOT.jar"

if [[ ! -f "$JAR_PATH" ]]; then
  echo "Building mat-importer..."
  (cd "$ROOT_DIR" && mvn -pl mat-importer -am package -DskipTests)
fi

exec java -jar "$JAR_PATH" "$@"
