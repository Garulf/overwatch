# shellcheck shell=bash
# The inventory is local to the machine that runs adb. One serial per line.
load_tvs() {
  local file="${OVERWATCH_TVS_FILE:-${XDG_CONFIG_HOME:-$HOME/.config}/overwatch/tvs}" serial
  [[ -r "$file" ]] || fail "no TV inventory at $file"
  tvs=()
  while read -r serial || [[ -n "$serial" ]]; do
    [[ -z "$serial" || "$serial" == '#'* ]] && continue
    [[ "$serial" =~ ^[a-zA-Z0-9][a-zA-Z0-9.-]*(:[0-9]{1,5})?$ ]] || fail "invalid TV address in $file"
    [[ "$serial" == *:* ]] || serial+=:5555
    [[ " ${tvs[*]} " != *" $serial "* ]] || fail "duplicate TV $serial in $file"
    tvs+=("$serial")
  done <"$file"
  (("${#tvs[@]}")) || fail "empty TV inventory at $file"
}
