#!/usr/bin/env bats

@test "the stream receives every packet while the decoder stalls" {
  run "$BATS_TEST_DIRNAME/../../stream/src/test/native/run.sh"
  echo "$output"
  sed -n '/ns per packet with reuse/s/^/# /p' <<<"$output" >&3
  [ "$status" -eq 0 ]
}

@test "the stream repairs lost, late and repeated packets" {
  run "$BATS_TEST_DIRNAME/../../stream/src/test/native/run_repair.sh"
  echo "$output"
  [ "$status" -eq 0 ]
}

@test "the stream asks the host for the right bitrate" {
  run "$BATS_TEST_DIRNAME/../../stream/src/test/native/run_sdp.sh"
  echo "$output"
  [ "$status" -eq 0 ]
}

@test "the stream sums up losses in the log" {
  run "$BATS_TEST_DIRNAME/../../stream/src/test/native/run_loss_summary.sh"
  echo "$output"
  [ "$status" -eq 0 ]
}

@test "the stream reports losses and display timing the way the host reads them" {
  run "$BATS_TEST_DIRNAME/../../stream/src/test/native/run_host_reports.sh"
  echo "$output"
  [ "$status" -eq 0 ]
}
