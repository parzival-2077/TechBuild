#!/bin/sh
# Restore into an isolated temporary database; production data is never replaced.
set -eu
cd "$(dirname "$0")/.."
file="${1:?Укажите путь к архиву pg_dump}"
test -f "$file"
check_db="restore_check_$(date +%s)_$$"
cleanup() { docker compose exec -T db dropdb -U techbuild --if-exists "$check_db"; }
trap cleanup EXIT INT TERM
docker compose exec -T db createdb -U techbuild "$check_db"
docker compose exec -T db pg_restore --exit-on-error --single-transaction --no-owner --no-privileges -U techbuild -d "$check_db" < "$file"
docker compose exec -T db psql -U techbuild -d "$check_db" -v ON_ERROR_STOP=1 -c 'SELECT count(*) AS products FROM products; SELECT count(*) AS users FROM users; SELECT count(*) AS orders FROM orders;'
printf 'Восстановление проверено. Основная база не изменялась.\n'
