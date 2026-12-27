#!/usr/bin/env bash
# Checks the summary of losses in the log.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
common="$here/../../main/jni/moonlight-core/moonlight-common-c"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT

"${CC:-cc}" -std=gnu11 -O2 -g -Wall ${SANITIZE:+-fsanitize="$SANITIZE"} \
  -DHAS_SOCKLEN_T=1 -DHAVE_CLOCK_GETTIME=1 \
  -I"$common/src" -I"$common/enet/include" \
  "$here/loss_summary_test.c" "$common/src/LossSummary.c" -lpthread -o "$out/loss_summary_test"

"$out/loss_summary_test"
