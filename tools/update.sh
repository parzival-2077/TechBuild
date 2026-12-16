#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
# Do not replace running containers if compilation or tests fail.
python3 tools/configure_tls.py
docker compose --progress=plain build api web
docker compose up -d --wait
python3 tools/check_https.py
version='2026.12.17.1'
health=$(docker compose exec -T api curl -fsS http://localhost:8080/api/health)
index=$(docker compose exec -T web cat /usr/share/nginx/html/index.html)
case "$health" in *"$version"*) ;; *) printf '%s\n' 'Сервер не обновился: версия ответа не совпадает.' >&2; exit 1;; esac
case "$index" in *"techbuild-v7.js"*"$version"*|*"$version"*"techbuild-v7.js"*) ;; *) printf '%s\n' 'Клиент не обновился: версия HTML не совпадает.' >&2; exit 1;; esac
docker compose exec -T web sh -c 'test -s /usr/share/nginx/html/techbuild-v7.js'
printf '\nОбновлены сервер и клиент TechBuild: %s\n' "$version"
address=$(docker compose port web 443)
printf 'Адрес: https://%s\n' "$address"
printf '%s\n' 'Откройте https://localhost:8443 (при стандартном порте). Проверьте номер версии внизу страницы.'
