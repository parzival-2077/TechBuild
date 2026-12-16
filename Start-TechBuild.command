#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ ! -f .env ]; then python3 tools/configure.py; fi
sh tools/update.sh
open "https://localhost:8443"
