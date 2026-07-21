#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
EVIDENCE_ROOT="${TEXTUS_SMOKE_CLOCK_EVIDENCE_ROOT:-$PROJECT_ROOT/target/smoke-virtual-clock}"
SUMMARY_FILE="$EVIDENCE_ROOT/summary.tsv"
BOK_PORT="${TEXTUS_SMOKE_BOK_PORT:-19531}"
SIE_PORT="${TEXTUS_SMOKE_SIE_PORT:-18005}"
CBD_PORT="${TEXTUS_SMOKE_CBD_PORT:-19534}"

if [[ $# -eq 0 ]]; then
  echo "Usage: scripts/smoke/run-virtual-clock-window.sh <ISO-8601-start> [...]" >&2
  exit 2
fi
if [[ -z "${TEXTUS_SMOKE_BOK_ROOT:-}" ]]; then
  echo "TEXTUS_SMOKE_BOK_ROOT must identify a generated BoK site." >&2
  exit 1
fi

mkdir -p "$EVIDENCE_ROOT"
printf 'virtual_start\twall_started_at\tbok_sie_clock\tcbd_clock\tresult\n' >"$SUMMARY_FILE"
current_runtime_dir=""

cleanup_current() {
  if [[ -n "$current_runtime_dir" && -f "$current_runtime_dir/state.env" ]]; then
    TEXTUS_SMOKE_RUNTIME_DIR="$current_runtime_dir" "$SCRIPT_DIR/stop-trial.sh" >/dev/null
  fi
}
trap cleanup_current EXIT INT TERM

wait_for_ports_clear() {
  local deadline=$((SECONDS + 30))
  while (( SECONDS < deadline )); do
    if ! lsof -nP -iTCP:"$BOK_PORT" -sTCP:LISTEN >/dev/null 2>&1 &&
       ! lsof -nP -iTCP:"$SIE_PORT" -sTCP:LISTEN >/dev/null 2>&1 &&
       ! lsof -nP -iTCP:"$CBD_PORT" -sTCP:LISTEN >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  echo "Timed out waiting for smoke ports to clear." >&2
  return 1
}

for virtual_start in "$@"; do
  evidence_name="$(printf '%s' "$virtual_start" | tr ':+' '__')"
  current_runtime_dir="$EVIDENCE_ROOT/$evidence_name"
  if [[ -e "$current_runtime_dir/state.env" ]]; then
    echo "Smoke state already exists: $current_runtime_dir/state.env" >&2
    exit 1
  fi

  TEXTUS_SMOKE_RUNTIME_DIR="$current_runtime_dir" \
    TEXTUS_SMOKE_VIRTUAL_START_AT="$virtual_start" \
    "$SCRIPT_DIR/start-trial.sh"

  sie_clock="$(sed -n 's/.*runtime clock mode=offset \(current=[^ ]* virtual-start=[^ ]*\).*/\1/p' "$current_runtime_dir/bok-sar/server.log" | head -1)"
  cbd_clock="$(sed -n 's/.*runtime clock mode=offset \(current=[^ ]* virtual-start=[^ ]*\).*/\1/p' "$current_runtime_dir/cbd.log" | head -1)"
  wall_started_at="$(sed -n 's/^WALL_STARTED_AT=//p' "$current_runtime_dir/state.env")"
  if [[ -z "$sie_clock" || -z "$cbd_clock" ]]; then
    echo "Virtual clock audit line is missing for: $virtual_start" >&2
    exit 1
  fi

  printf '%s\t%s\t%s\t%s\tPASS\n' \
    "$virtual_start" "$wall_started_at" "$sie_clock" "$cbd_clock" >>"$SUMMARY_FILE"
  TEXTUS_SMOKE_RUNTIME_DIR="$current_runtime_dir" "$SCRIPT_DIR/stop-trial.sh" >/dev/null
  wait_for_ports_clear
  current_runtime_dir=""
done

trap - EXIT INT TERM
cat "$SUMMARY_FILE"
echo "BOK_SIE_VIRTUAL_CLOCK_WINDOW_OK"
