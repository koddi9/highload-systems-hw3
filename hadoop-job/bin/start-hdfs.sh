#!/usr/bin/env bash
set -euo pipefail

case "${1:-}" in
    namenode)
        sudo install -d -o "$(id -u)" -g "$(id -g)" /hdfs/name
        if [[ ! -f /hdfs/name/current/VERSION ]]; then
            hdfs namenode -format -nonInteractive
        fi
        ;;
    datanode)
        sudo install -d -o "$(id -u)" -g "$(id -g)" /hdfs/data
        ;;
    *)
        echo "Usage: start-hdfs.sh namenode|datanode" >&2
        exit 2
        ;;
esac

exec hdfs "$1"
