#!/usr/bin/env bash
# Checks the reports the client sends to hosts that take them.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
common="$here/../../main/jni/moonlight-core/moonlight-common-c"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT

"${CC:-cc}" -std=gnu11 -O2 -g -Wall ${SANITIZE:+-fsanitize="$SANITIZE"} \
  -DHAS_SOCKLEN_T=1 -DHAVE_CLOCK_GETTIME=1 \
  -I"$common/src" -I"$common/enet/include" \
  "$here/host_reports_test.c" "$common/src/HostReports.c" "$common/src/LossSummary.c" -lpthread -o "$out/host_reports_test"

"$out/host_reports_test"
