#!/usr/bin/env bash
(
    set -euo pipefail
    hash=$(printf '%s' "$CLICKHOUSE_ANALYST_PASSWORD" | sha256sum | cut -d ' ' -f 1)
    sed "s/@ANALYST_SHA256@/$hash/g" /docker-entrypoint-initdb.d/sql/02_users.sql |
        clickhouse-client --multiquery --user default --password "$CLICKHOUSE_PASSWORD"
)
