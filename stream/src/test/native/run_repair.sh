#!/usr/bin/env bash
# Checks how lost, late and repeated video packets are handled.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
common="$here/../../main/jni/moonlight-core/moonlight-common-c"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT

"${CC:-cc}" -std=gnu11 -O2 -g -w ${SANITIZE:+-fsanitize="$SANITIZE"} \
  -DHAS_SOCKLEN_T=1 -DHAVE_CLOCK_GETTIME=1 \
  -I"$common/src" -I"$common/enet/include" -I"$common/nanors" -I"$common/nanors/deps/obl" \
  "$here/video_repair_test.c" "$common/src/RtpVideoQueue.c" "$common/src/HostReports.c" "$common/src/LossSummary.c" \
  "$common/nanors/rs.c" "$common/nanors/deps/obl/oblas_common.c" "$common/nanors/deps/obl/oblas_lite.c" \
  -Wl,--wrap=malloc,--wrap=calloc -lpthread -o "$out/video_repair_test"

"$out/video_repair_test"
