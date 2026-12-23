#!/usr/bin/env bash
set -euo pipefail

python download_bg_matches.py --start-page 1 --max-pages 1 --token "TOKEN_GOES_HERE" -o tmp --skip-existing --save-raw-matches