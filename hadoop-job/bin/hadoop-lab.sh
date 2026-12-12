#!/usr/bin/env bash
set -euo pipefail
export HADOOP_ROOT_LOGGER=${HADOOP_ROOT_LOGGER:-WARN,console}

events=/lab/input/events.csv
jar=/opt/hw3/hadoop-job.jar
min_bytes=$((200 * 1024 * 1024))

wait_for_datanodes() {
    local expected=$1 report deadline=$((SECONDS + 120))
    until report=$(hdfs dfsadmin -report -live 2>/dev/null) &&
            [[ "$report" == *"Live datanodes ($expected):"* ]]; do
        if (( SECONDS >= deadline )); then
            echo "Timed out waiting for $expected live DataNodes" >&2
            hdfs dfsadmin -report
            return 1
        fi
        sleep 2
    done
    echo "Live DataNodes: $expected"
}

seed() {
    wait_for_datanodes 3
    timeout 120 hdfs dfsadmin -safemode wait
    if hdfs dfs -test -f "$events"; then
        echo "Keeping existing input: $events ($(hdfs dfs -stat '%b' "$events") bytes)"
        return
    fi

    hdfs dfs -mkdir -p /lab/input /lab/runs
    staging="/lab/input/.events-$(cat /proc/sys/kernel/random/uuid)"
    trap 'hdfs dfs -rm -f "$staging" >/dev/null || true' EXIT
    java -cp "$jar" ru.itmo.highload.hw3.hadoop.EventsGenerator "$min_bytes" |
        hdfs dfs -put - "$staging"
    hdfs dfs -mv "$staging" "$events"
    trap - EXIT
    echo "Seeded $events ($(hdfs dfs -stat '%b' "$events") bytes)"
}

run_directory() {
    local run="/lab/runs/$(cat /proc/sys/kernel/random/uuid)"
    hdfs dfs -mkdir -p "$run"
    echo "$run"
}

aggregate() {
    hadoop jar "$jar" "$@"
}

fsck() {
    hdfs dfsadmin -report -live | awk '/^(Name:|Hostname:)/'
    replication_report
}

smoke() {
    local run logs expected actual
    run=$(run_directory)
    hdfs dfs -put - "$run/sample.csv" <<'CSV'
1,7,purchase,2026-09-01T00:00:00Z,10.10
2,9,view,2026-09-01T00:01:00Z,0.00
bad-row
3,7,purchase,2026-09-01T00:02:00Z,0.95
CSV
    logs=$(aggregate "$run/sample.csv" "$run/output" on)
    printf '%s\n' "$logs"
    grep -Fx 'Malformed rows: 1' <<< "$logs" >/dev/null
    expected=$'purchase\t2\t11.05\nview\t1\t0.00'
    actual=$(hdfs dfs -cat "$run/output/part-r-00000")
    [[ "$expected" == "$actual" ]]
    printf 'Smoke test passed (type, count, amount):\n%s\n' "$actual"
}

compare() {
    local run with_combiner without_combiner
    run=$(run_directory)
    aggregate "$events" "$run/with-combiner" on
    aggregate "$events" "$run/without-combiner" off
    with_combiner=$(hdfs dfs -cat "$run/with-combiner/part-r-00000")
    without_combiner=$(hdfs dfs -cat "$run/without-combiner/part-r-00000")
    diff -u <(printf '%s\n' "$with_combiner") <(printf '%s\n' "$without_combiner")
    printf 'Outputs match (type, count, amount):\n%s\n' "$with_combiner"
}

replication_report() {
    hdfs fsck "$events" -files -blocks -locations
}

degraded() {
    local report under_replicated lines run
    wait_for_datanodes 2
    report=$(replication_report)
    awk '/^Status:|Under-replicated blocks:/' <<< "$report"
    under_replicated=$(awk '/Under-replicated blocks:/ {print $3}' <<< "$report")
    [[ "$under_replicated" =~ ^[1-9][0-9]*$ ]]
    lines=$(hdfs dfs -cat "$events" | wc -l)
    echo "Input read successfully: $lines lines"
    run=$(run_directory)
    aggregate "$events" "$run/output" on
    hdfs dfs -cat "$run/output/part-r-00000"
}

restored() {
    local report deadline=$((SECONDS + 120))
    wait_for_datanodes 3
    until report=$(replication_report) &&
            grep -Eq 'Under-replicated blocks:[[:space:]]+0([[:space:]]|$)' <<< "$report"; do
        if (( SECONDS >= deadline )); then
            echo "Timed out waiting for all replicas" >&2
            printf '%s\n' "$report"
            return 1
        fi
        sleep 2
    done
    awk '/^Status:|Under-replicated blocks:/' <<< "$report"
}

case "${1:-}" in
    seed|fsck|smoke|compare|degraded|restored) "$1" ;;
    *)
        echo "Usage: hadoop-lab.sh seed|fsck|smoke|compare|degraded|restored" >&2
        exit 2
        ;;
esac
