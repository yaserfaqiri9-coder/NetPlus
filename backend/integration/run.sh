#!/usr/bin/env bash
# Only a brand new cluster on a private Unix socket. No external DATABASE_URL.
set -euo pipefail
cd "$(dirname "$0")"
dir=$(mktemp -d)
unset DATABASE_URL PGHOST PGUSER PGPORT PGSERVICE PGPASSWORD PGDATABASE
initdb -D "$dir/data" -U postgres -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$dir/data" -l "$dir/server.log" -o "-k $dir -h '' -p 55437" -w start
trap 'pg_ctl -D "$dir/data" -m fast -w stop; rm -rf -- "$dir"' EXIT
node run.mjs "$dir"
