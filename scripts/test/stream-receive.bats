#!/usr/bin/env bats

@test "the stream receives every packet while the decoder stalls" {
  run "$BATS_TEST_DIRNAME/../../stream/src/test/native/run.sh"
  echo "$output"
  [ "$status" -eq 0 ]
}

@test "the stream asks the host for the right bitrate" {
  run "$BATS_TEST_DIRNAME/../../stream/src/test/native/run_sdp.sh"
  echo "$output"
  [ "$status" -eq 0 ]
}
