#!/usr/bin/env bats

@test "a controller release survives a full input queue" {
  run bash "$BATS_TEST_DIRNAME/../../stream/src/test/native/run_controller_overflow.sh"
  echo "$output"
  [ "$status" -eq 0 ]
}
