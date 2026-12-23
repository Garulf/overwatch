#!/usr/bin/env bash
# Checks that controller state survives a full input queue.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
common="$here/../../main/jni/moonlight-core/moonlight-common-c"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT

"${CC:-cc}" -std=gnu11 -O2 -g -w ${SANITIZE:+-fsanitize="$SANITIZE"} \
  -DHAS_SOCKLEN_T=1 -DHAVE_CLOCK_GETTIME=1 -ffunction-sections -Wl,--gc-sections \
  -I"$common/src" -I"$common/enet/include" \
  "$here/controller_overflow_test.c" "$common/src/LinkedBlockingQueue.c" "$common/src/Platform.c" \
  -lpthread -o "$out/controller_overflow_test"

"$out/controller_overflow_test"
