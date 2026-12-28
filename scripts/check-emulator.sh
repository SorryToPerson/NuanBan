#!/usr/bin/env bash
# Requires a dedicated, unlocked portrait emulator with the chosen test APK installed.
set -euo pipefail
serial=${1:?Pass the test emulator serial, e.g. emulator-5554}
[[ "$serial" == emulator-* ]] || { echo "Only run this on a test emulator."; exit 1; }
device() { adb -s "$serial" "$@"; }
shell() { device shell "$@"; }
[[ "$(shell getprop ro.kernel.qemu)" == 1 ]]
[[ "$(shell wm size | tail -1)" == *"1080x2400"* ]] || { echo "Expected 1080x2400"; exit 1; }
shell settings get secure enabled_accessibility_services | grep -q family.care.simulator || {
    echo "Enable 暖伴长辈测试服务 first."; exit 1;
}
case ${2:-douyin} in
    douyin) target=family.care.fixture ;;
    hongguo) target=family.care.fixture.drama ;;
    custom) target=family.care.fixture.custom ;;
    *) echo "Choose douyin, hongguo or custom"; exit 1 ;;
esac
shell am start -W -S -n "$target/family.care.fixture.Board" >/dev/null
# A registered window can still be waiting for its first buffer on a cold boot.
guard_drawn() {
    shell dumpsys window windows | awk '
        /^  Window #[0-9]+ / { guard = ($0 ~ /Care touch guard/) }
        guard && /shown=true.*mDrawState=HAS_DRAWN/ { drawn++ }
        END { exit (drawn != 3) }
    '
}
returned_home() {
    shell dumpsys window | awk '
        /mCurrentFocus=.*family.care.simulator\/family.care.HomeActivity/ { home = 1 }
        /Window #.*Care touch guard/ { overlay = 1 }
        END { exit (!home || overlay) }
    '
}
wait_for_window() {
    for attempt in {1..25}; do
        if "$1"; then return 0; fi
        sleep .2
    done
    echo "Window state timed out: $1"
    return 1
}
wait_for_window guard_drawn
pid=$(shell pidof "$target")
report() {
    device logcat -d --pid="$pid" -s CareFixture:I | grep 'page=' | tail -1 | sed -E 's/^.*page=/page=/'
}
expect() {
    local got
    got=$(report)
    echo "$got"
    [[ "$got" == "page=$1 stray=0 down=$2 cancel=0" ]] || { echo "Unexpected touches"; exit 1; }
}
# Hit both halves, their seam and common video controls. Avoid the home and arrow buttons.
shell 'input tap 420 1250; input tap 420 1250; input tap 955 1720; input tap 496 920; input swipe 680 880 680 880 950; input swipe 120 1330 860 1340 290; input swipe 440 1200 450 1230 200; input swipe 230 1300 720 1800 270'
sleep .65
expect 1 0
for round in {1..10}; do
    shell 'input swipe 620 1630 630 830 310; sleep .72'
    expect 2 "$((2 * round - 1))"
    shell 'input swipe 360 800 370 1640 300; sleep .72'
    expect 1 "$((2 * round))"
done
# Hit the house itself. This also fits the square button when action labels are hidden.
shell input tap 120 217
wait_for_window returned_home
echo "Passed touch filtering, 20 page turns and return home."
