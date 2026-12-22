#!/bin/sh
# T-B8: the remove verb: the stage is deleted when nothing of a session is left, and only the stage.

# _r_run [args...]: the app's copy of the root script (the staged one is deleted by the verb itself)
_r_run() { run_sc "$SCRIPTS/asoft_root.sh" remove "$@"; }

# _r_outside: everything of the fake phone except the stage, the fake phone's trace folder and /data/adb itself
_r_outside() {
  _snap_text | grep -v -e 'data/adb/asoft-ios' -e '[.]asoft' -e '^[.]/data/adb d '
}

# _r_stuff: logs, control files and a link that leads out of the stage, as a used stage has
_r_stuff() {
  mkdir -p "$STAGE/logs" "$STAGE/control" "$STAGE/session" "$STAGE/view"
  printf 'a log line\n' > "$STAGE/logs/session.log"
  printf 'returned\n' > "$STAGE/control/state"
  cat "$T/proc/sys/kernel/random/boot_id" > "$STAGE/control/boot"
  ln -s "$IMG" "$STAGE/view/image"
  ln -s "$DATA" "$STAGE/view/data"
}

test_TB8() {
  good_phone
  _r_stuff
  _r_outside > "$TW/outside.before"
  _r_run
  assert_rc 0
  check_answer
  assert_closing '@@OK remove'
  _n=$(grep '^@@RESULT stage removed [0-9][0-9]*$' "$OUTF" | sed 's/.* //')
  [ -n "$_n" ] && [ "$_n" -gt 0 ] || fail "no byte count in the answer:${EOL}$OUT"
  assert_nofile "$STAGE"
  # only the stage went: the app's image set and Data store, the root manager's folder and every other file are as they were
  assert_file "$IMG/manifest.json"
  assert_file "$IMG/os.img"
  [ -d "$DATA" ] || fail "the Data store's folder is gone"
  assert_file "$T/data/adb/ksu/bin/busybox"
  _r_outside > "$TW/outside.after"
  cmp -s "$TW/outside.before" "$TW/outside.after" || fail "something outside the stage changed:${EOL}$(diff "$TW/outside.before" "$TW/outside.after" | head -20)"
  assert_trace_empty
  # no stage any more: nothing to do
  _r_run
  assert_rc 0
  check_answer
  assert_out_line "@@RESULT stage none"
  assert_closing '@@OK remove'
  # usage
  _r_run now
  assert_rc 3
}
reg T-B8 remove_idle_stage_only

# _r_open <state>: a session that may be alive refuses, with one reason, and changes nothing
_r_open() {
  good_phone
  _r_stuff
  printf '%s\n' "$1" > "$STAGE/control/state"
  snap rm1
  _r_run
  assert_rc 2
  check_answer
  assert_closing_kind '@@REFUSED'
  assert_contains "$OUT" "session is open (state $1)" "$1"
  assert_snap_same rm1
  assert_trace_empty
  # returned: nothing is left of it
  printf '%s\n' returned > "$STAGE/control/state"
  _r_run
  assert_rc 0
  assert_nofile "$STAGE"
}
test_TB8b1() { _r_open starting; }
reg T-B8b1 remove_refuses_starting_session
test_TB8b2() { _r_open running; }
reg T-B8b2 remove_refuses_running_session
test_TB8b3() { _r_open returning; }
reg T-B8b3 remove_refuses_returning_session

test_TB8c() {
  # a state of an earlier boot says nothing about this one
  good_phone
  _r_stuff
  printf '%s\n' running > "$STAGE/control/state"
  printf 'some-other-boot\n' > "$STAGE/control/boot"
  _r_run
  assert_rc 0
  assert_nofile "$STAGE"
}
reg T-B8c remove_ignores_earlier_boot_state

# _r_helper <file of the stage>: a helper of control/ or session/ that is alive refuses, whatever file names it
_r_helper() {
  good_phone
  _r_stuff
  mkdir -p "$STAGE/${1%/*}"
  mkdir -p "$T/proc/4242"
  printf 'sh\0/data/adb/asoft-ios/bin/asoft_session.sh\0--watch\0' > "$T/proc/4242/cmdline"
  printf '9\n4242\n' > "$STAGE/$1"
  snap rm2
  _r_run
  assert_rc 2
  check_answer
  assert_contains "$OUT" "still alive (pid 4242, $1)" "$1"
  assert_snap_same rm2
  # the same pid handed to an unrelated process (the return leaves the pid files): nothing left to wait for
  printf 'com.samsung.android.smartsuggestions:moneta\0' > "$T/proc/4242/cmdline"
  _r_run
  assert_rc 0
  assert_nofile "$STAGE"
}
test_TB8d1() { _r_helper control/watcher.pid; }
reg T-B8d1 remove_refuses_live_watcher
test_TB8d2() { _r_helper control/inner.pid; }
reg T-B8d2 remove_refuses_live_inner
test_TB8d3() { _r_helper control/keys/pids; }
reg T-B8d3 remove_refuses_live_key_reader
test_TB8d4() { _r_helper session/xnuhost.pid; }
reg T-B8d4 remove_refuses_live_engine

test_TB8d5() {
  # a list from an earlier boot is stale: its pid is somebody else's now
  good_phone
  _r_stuff
  mkdir -p "$T/proc/4242"
  printf '4242\n' > "$STAGE/control/guard.pid"
  printf 'some-other-boot\n' > "$STAGE/control/boot"
  _r_run
  assert_rc 0
  assert_nofile "$STAGE"
}
reg T-B8d5 remove_ignores_earlier_boot_pids

# _r_mounted <mountinfo line>: anything of the stage still mounted refuses (as a mount point, or as the root of a mount)
_r_mounted() {
  good_phone
  _r_stuff
  ph_mountinfo "$1"
  snap rm3
  _r_run
  assert_rc 2
  check_answer
  assert_contains "$OUT" "still mounted" "$1"
  assert_snap_same rm3
  assert_trace_empty
}
test_TB8e1() { _r_mounted "300 100 0:60 / /data/adb/asoft-ios/view/runtime rw - tmpfs tmpfs rw"; }
reg T-B8e1 remove_refuses_stage_mount_point
test_TB8e2() { _r_mounted "301 100 0:50 /adb/asoft-ios/view/data /somewhere rw - ext4 /dev/block/dm-9 rw"; }
reg T-B8e2 remove_refuses_stage_as_mount_root
test_TB8e3() { _r_mounted "302 100 0:50 /adb/asoft-ios /somewhere rw - ext4 /dev/block/dm-9 rw"; }
reg T-B8e3 remove_refuses_whole_stage_as_mount_root

test_TB8e4() {
  # a folder that only starts with the stage's name is not the stage
  good_phone
  _r_stuff
  ph_mountinfo "303 100 0:60 / /data/adb/asoft-ios2/view rw - tmpfs tmpfs rw" "304 100 0:50 /adb/asoft-ios-old /elsewhere rw - ext4 /dev/x rw"
  _r_run
  assert_rc 0
  assert_nofile "$STAGE"
}
reg T-B8e4 remove_ignores_look_alike_mounts

test_TB8f() {
  # the stage is a link: it is not followed and nothing is deleted
  good_phone
  _r_stuff
  mv "$STAGE" "$T/data/adb/asoft-ios.real"
  ln -s asoft-ios.real "$STAGE"
  _r_run
  assert_rc 2
  check_answer
  assert_file "$T/data/adb/asoft-ios.real/logs/session.log"
  [ -L "$STAGE" ] || fail "the link went"
}
reg T-B8f remove_does_not_follow_a_link

test_TB8g() {
  # a Data store still owed to the app is given back before the stage goes
  good_phone
  _r_stuff
  _b_owner_line
  _r_run
  assert_rc 0
  check_answer
  assert_trace_count '^RUN chown -R -h ' 1
  assert_trace_count '^RUN chcon -R -h ' 1
  assert_nofile "$STAGE"
}
reg T-B8g remove_gives_the_owed_store_back_first

test_TB8h() {
  # when it cannot be given back, nothing is removed
  good_phone
  _r_stuff
  _b_owner_line
  printf 'chown\n' > "$TD/run_fail"
  _r_run
  assert_rc 4
  assert_closing_kind '@@FAILED'
  assert_file "$STAGE/control/store.owner"
}
reg T-B8h remove_keeps_the_stage_when_the_store_is_not_given

test_TB8i() {
  good_phone
  _r_stuff
  _b_owner_line
  rm -f "$STAGE/bin/app.path"
  _r_run
  assert_rc 2
  assert_contains "$OUT" "bin/app.path is missing"
  assert_file "$STAGE/control/store.owner"
}
reg T-B8i remove_refuses_owed_store_without_app_path
