#!/system/bin/sh
# Dedicated synthetic-data emulator only. Run via adb shell alongside LargeTextScreensTest.
# Captures outside the target process; never acknowledge an obscured/empty capture.
set -u
package=com.saldovault.app
root_owner() {
    sed 's/package="/\nROOT_PACKAGE=/' | sed -n 's/^ROOT_PACKAGE=\([^"]*\)".*/\1/p'
}
if [ "${1:-}" = "--self-test" ]; then
    own=$(printf '<hierarchy><node package="com.saldovault.app"/></hierarchy>' | root_owner)
    overlay=$(printf '<hierarchy><node package="android"><node package="com.saldovault.app"/></node></hierarchy>' | root_owner)
    [ "$own" = "$package" ] && [ "$overlay" = "android" ] || exit 1
    printf 'Root-owner parser accepts app and rejects obscuring system root.\n'
    exit 0
fi
folder=/sdcard/saldovault-qa-large-text
mkdir -p "$folder"
rm -f "$folder/STOP"
count=0
attempt=0
while [ "$count" -lt 8 ] && [ "$attempt" -lt 900 ]; do
    attempt=$((attempt+1))
    if [ -f "$folder/STOP" ]; then exit 1; fi
    token=$(run-as "$package" cat files/qa-screenshots/host-capture-request 2>/dev/null)
    if ! printf '%s\n' "$token" | grep -Eq '^[a-f0-9-]{36}_(large-home|large-rates)-(dark|light)-(en|ar)$'; then sleep 1; continue; fi
    if run-as "$package" test -f "files/qa-screenshots/$token.ack"; then sleep 1; continue; fi
    mode=${token#*_}
    tree="$folder/$mode.xml"
    rm -f "$tree"
    uiautomator dump "$tree" >/dev/null 2>&1
    if [ ! -s "$tree" ]; then sleep 1; continue; fi
    owner=$(root_owner < "$tree")
    if [ "$owner" != "$package" ]; then printf 'Rejected obscured root for %s: %s\n' "$mode" "$owner"; sleep 1; continue; fi
    screenshot="$folder/$mode.png"
    rm -f "$screenshot"
    screencap -p "$screenshot"
    header=$(head -c 8 "$screenshot" 2>/dev/null | od -An -tx1 | tr -d ' \n')
    if [ ! -s "$screenshot" ] || [ "$header" != "89504e470d0a1a0a" ]; then printf 'Rejected empty screenshot for %s\n' "$mode"; sleep 1; continue; fi
    run-as "$package" touch "files/qa-screenshots/$token.ack"
    count=$((count+1))
    printf 'Captured %s (%s/8) owner=%s\n' "$mode" "$count" "$owner"
done
[ "$count" -eq 8 ]
