#!/bin/sh
# T-94a to T-94e: the line that says which clock is held below what the session wrote (the session and the watcher), and
# the key readers' pids written at the same moment.

# ck_phone: a session phone whose nodes take what is written; policy0 is held at 1363200 of 3532800 from the moment it
# was written, by a limit this phone shows in three places
ck_phone() {
  sess_phone
  true > "$TD/write_through"
  hook_act_on '*WRITE\ /sys/kernel/gpu/*' 'printf "%s" 1363200 > "$ASOFT_TEST_ROOT/sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq"'
  put_file "$T/sys/module/msm_performance/parameters/cpu_max_freq" "0:1363200 1:4294967295 "
  put_file "$T/sys/class/thermal/cooling_device0/type" "thermal-cpufreq-0"
  put_file "$T/sys/class/thermal/cooling_device0/cur_state" 4
  put_file "$T/sys/class/thermal/cooling_device0/max_state" 15
  put_file "$T/sys/class/thermal/cooling_device1/type" "panel0-backlight"
  put_file "$T/sys/class/thermal/cooling_device1/cur_state" 1
  put_file "$T/sys/class/thermal/cooling_device1/max_state" 9
}

test_T94a() {
  ck_phone
  run_sess
  assert_rc 0
  assert_contains "$OUT" "clocks held below what was written: policy0/scaling_max_freq 1363200 of 3532800; cpufreq_limit max -1 min -1; msm_performance cpu_max_freq 0:1363200 1:4294967295; cooling thermal-cpufreq-0 4/15; scaling_max_freq did not change within 0.3 s"
  assert_eq 1 "$(printf '%s\n' "$OUT" | grep -c 'clocks held')"
  # looking changes nothing
  assert_no_trace '^WRITE /sys/module/'
  assert_no_trace '^WRITE /sys/class/thermal/'
}
reg T-94a session_says_what_holds_a_clock

test_T94b() {
  # every clock reads what was written: no line and no extra wait
  sess_phone
  true > "$TD/write_through"
  run_sess
  assert_rc 0
  assert_not_contains "$OUT" "clocks held"
  assert_no_trace '^SLEEP 0.3$'
  # a phone without any of the three places, and a value that moves between the two looks
  sess_reset
  ck_phone
  rm -rf "$T/sys/module/msm_performance" "$T/sys/class/thermal" "$T/sys/devices/system/cpu/cpufreq_limit"
  hook_act_on '*SLEEP\ 0.3' 'printf "%s" 1200000 > "$ASOFT_TEST_ROOT/sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq"'
  run_sess
  assert_rc 0
  assert_contains "$OUT" "policy0/scaling_max_freq 1363200 of 3532800; cooling devices with cpufreq: none; scaling_max_freq changed within 0.3 s (policy0 1363200 policy6 3532800 -> policy0 1200000 policy6 3532800): something is writing it"
}
reg T-94b session_clock_line_only_when_held

# the watcher: looks at 15, 45, 75 ... s; a line when it begins, again after 10 minutes, and when it ends
test_T94c() {
  hp_phone
  hp_engine
  _n=/sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq
  printf '%s\n' "/sys/devices/system/cpu/cpufreq/policy0/scaling_min_freq 400000 307200" "$_n 2745600 3532800" \
    "/sys/kernel/gpu/gpu_max_clock 600 600" > "$STAGE/control/base/clocks"
  put_file "$T$_n" 2169600
  true > "$STAGE/session/ready"
  hook_nap_after 700 "printf '%s' 3532800 > \"\$ASOFT_TEST_ROOT$_n\""
  hp_state_after 760 returned
  hp_watch 0
  assert_rc 0
  assert_eq 2 "$(printf '%s\n' "$OUT" | grep -c 'watcher: clocks held below what was written: policy0/scaling_max_freq 2169600 of 3532800; the engine.s own heat limit: none in its log; ')"
  assert_eq 1 "$(printf '%s\n' "$OUT" | grep -c 'watcher: the clocks read what was written again')"
  assert_no_trace '^WRITE /sys/devices/system/cpu/'
}
reg T-94c watcher_clock_watch

# the engine's own heat limit is named, as its log last gave it; a line of the guest's that says the same is not taken
test_T94e() {
  hp_phone
  hp_engine
  _n=/sys/devices/system/cpu/cpufreq/policy6/scaling_max_freq
  printf '%s\n' "$_n 4473600 4473600" > "$STAGE/control/base/clocks"
  put_file "$T$_n" 2841600
  true > "$STAGE/session/ready"
  {
    printf '%s\n' '[134054.521] xnuhost I thermal: host limits: on: policy6 up to 4473600 kHz (16 steps), GPU level 0 of 15' \
      '[134079.534] xnuhost I thermal: host limits: case 42.8 C: CPU clocks not limited, GPU not limited, charging 0%' \
      '[134109.554] xnuhost I thermal: host limits: case 47.3 C: CPU clocks at most 65% (policy6 2841600 kHz), GPU level 8, charging 0%' \
      '[134110.000] guest     xnuhost I thermal: host limits: case 1.0 C: made up'
  } > "$STAGE/session/xnuhost.log"
  hp_state_after 60 returned
  hp_watch 0
  assert_rc 0
  assert_contains "$OUT" "watcher: clocks held below what was written: policy6/scaling_max_freq 2841600 of 4473600; the engine's own heat limit: case 47.3 C: CPU clocks at most 65% (policy6 2841600 kHz), GPU level 8, charging 0%; "
  assert_not_contains "$OUT" "made up"
}
reg T-94e watcher_names_the_engines_heat_limit

# Two readers append their pids at the same moment. printf stands for toybox's, which writes the number and the line
# feed apart: with it the two lines ran together and the session took living readers for dead ones.
test_T94d() {
  mkdir -p "$TW/keys"
  {
    printf '%s\n' 'CONTROL=$1; TR=; rd1() { return 1; }; step_aside() { :; }' \
      'printf() { command printf "%s" "$2"; sleep 0.2; command printf "\n"; }'
    sed -n '/^keys_start() {$/,/^}$/p' "$SCRIPTS/asoft_session.sh"
    printf '%s\n' keys_start
  } > "$TW/reader.sh"
  grep -q '^keys_start() {$' "$TW/reader.sh" || fail "keys_start was not found in the session script"
  for _i in 1 2 3; do "$SH" "$TW/reader.sh" "$TW" & done
  wait
  assert_eq 3 "$(wc -l < "$TW/keys/pids" | tr -d ' ')"
  assert_eq 3 "$(grep -c -E '^[0-9]{1,7}$' "$TW/keys/pids")" "every reader has a line of its own: $(tr '\n' '|' < "$TW/keys/pids")"
}
reg T-94d keys_pids_in_one_write
