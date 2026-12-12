#!/usr/bin/env bash
set -euo pipefail

case "${1:-}" in
    01_hourly|02_top_buyers|03_quantiles) ;;
    *)
        echo "Usage: query.sh 01_hourly|02_top_buyers|03_quantiles" >&2
        exit 2
        ;;
esac

exec clickhouse-client --user analyst_ro --password "$CLICKHOUSE_ANALYST_PASSWORD" \
    --format TabSeparatedWithNames --queries-file "/opt/hw3/queries/$1.sql"
