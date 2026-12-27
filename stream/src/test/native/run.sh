#!/usr/bin/env bash
# Builds the video receive path for this computer and streams to it over loopback.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
common="$here/../../main/jni/moonlight-core/moonlight-common-c"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT

sources=(
  VideoStream VideoDepacketizer VideoFormats RtpVideoQueue VideoFrameCounts HostReports LossSummary
  LinkedBlockingQueue ByteBuffer Platform PlatformSockets
)
[[ -f "$common/src/VideoReceiver.c" ]] && sources+=(VideoReceiver)

sources=("${sources[@]/#/$common/src/}")
sources=("${sources[@]/%/.c}")

"${CC:-cc}" -std=gnu11 -O2 -g -w ${SANITIZE:+-fsanitize="$SANITIZE"} \
  -DHAS_SOCKLEN_T=1 -DHAVE_CLOCK_GETTIME=1 \
  -I"$common/src" -I"$common/enet/include" -I"$common/nanors" -I"$common/nanors/deps/obl" \
  "$here/video_receive_test.c" "${sources[@]}" \
  "$common/nanors/rs.c" "$common/nanors/deps/obl/oblas_common.c" "$common/nanors/deps/obl/oblas_lite.c" \
  -Wl,--wrap=bindUdpSocket,--wrap=receivePacketBatch,--wrap=malloc,--wrap=PltGetMillis -lpthread -o "$out/video_receive_test"

"$out/video_receive_test"
