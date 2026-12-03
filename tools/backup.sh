#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
mkdir -p backups
chmod 700 backups
file="backups/TechBuild-$(date +%Y%m%d-%H%M%S).dump"
umask 077
docker compose exec -T db pg_dump -U techbuild -d TechBuild -Fc > "$file.tmp"
mv "$file.tmp" "$file"
printf 'Сохранена копия: %s\n' "$file"
