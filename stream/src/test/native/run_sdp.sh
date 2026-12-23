#!/usr/bin/env bash
# Checks what the client asks the host for.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
common="$here/../../main/jni/moonlight-core/moonlight-common-c"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT

"${CC:-cc}" -std=gnu11 -O2 -g -w ${SANITIZE:+-fsanitize="$SANITIZE"} \
  -DHAS_SOCKLEN_T=1 -DHAVE_CLOCK_GETTIME=1 -ffunction-sections -Wl,--gc-sections \
  -I"$common/src" -I"$common/enet/include" \
  "$here/sdp_test.c" "$common/src/SdpGenerator.c" "$common/src/VideoFormats.c" "$common/src/PlatformSockets.c" "$common/src/Platform.c" \
  -lpthread -o "$out/sdp_test"

"$out/sdp_test"
