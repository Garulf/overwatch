#!/usr/bin/env bats

@test "the stream receives every packet while the decoder stalls" {
  run "$BATS_TEST_DIRNAME/../../stream/src/test/native/run.sh"
  echo "$output"
  [ "$status" -eq 0 ]
}
