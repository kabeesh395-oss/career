#!/usr/bin/env bash
# Run only against a clean CI emulator. No user accounts or production data.
set -euo pipefail
apk="${1:?APK required}"
out="${2:?output directory required}"
package="com.aistudio.careerpilot.vynwkq"
activity="com.example.careerpilot.MainActivity"
marker='resource-id="career_hub_dashboard_heading"'
[[ "${CI:-}" == "true" && "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == "1" ]] || { echo "Refusing screenshot reset outside a CI emulator" >&2; exit 1; }
mkdir -p "$out"
adb install -r -g "$apk"
cleanup() { adb shell am force-stop "$package" >/dev/null 2>&1 || true; adb shell pm clear "$package" >/dev/null 2>&1 || true; adb shell cmd uimode night auto >/dev/null 2>&1 || true;  }
trap cleanup EXIT
adb shell pm clear "$package"
adb shell cmd uimode night yes
adb shell am start -W -n "$package/$activity"

# Verify the dashboard is actually visible, not the launcher, splash or permission dialog.
wait_for_dashboard() {
  for attempt in $(seq 1 15); do
    if timeout 15s adb shell uiautomator dump /sdcard/dashboard-preview.xml >/dev/null 2>&1 &&
      adb shell cat /sdcard/dashboard-preview.xml > "$out/window.xml" &&
      grep -Fq "$marker" "$out/window.xml" && grep -Fq "$package" "$out/window.xml"; then
      return 0
    fi
    sleep 2
  done
  echo "Dashboard never became visible" >&2
  return 1
}

capture() {
  local name="$1"
  wait_for_dashboard
  adb exec-out screencap -p > "$out/$name.png"
  python3 - "$out/$name.png" <<'PY'
import pathlib, struct, sys
image = pathlib.Path(sys.argv[1]).read_bytes()
assert image[:8] == b'\x89PNG\r\n\x1a\n' and len(image) > 1024, "Invalid screenshot"
width, height = struct.unpack(">II", image[16:24])
assert width >= 320 and height >= 480, "Unexpected screenshot size"
print(f"Verified emulator screenshot: {width}x{height}")
PY
  rm -f "$out/window.xml"
}
capture "career-hub-dashboard-dark"
adb shell cmd uimode night no
adb shell am force-stop "$package"
adb shell am start -W -n "$package/$activity"
capture "career-hub-dashboard-light"

# Keep the hackathon recording separate from the dashboard snapshots and test result.
# Use the existing CI diagnostics upload; a capture failure never skips the Compose tests.
demo_dir="${RUNNER_TEMP:-/tmp}/career-hub-android-diagnostics/forge-demo"
mkdir -p "$demo_dir"
if ! timeout --kill-after=10s 180s python3 "$(dirname "$0")/capture-forgehacks-demo.py" "$demo_dir" >"$demo_dir/forge-demo-capture.log" 2>&1; then
  echo "::warning::ForgeHacks demo recording did not complete; check the capture log."
fi

# Capture the actual unauthenticated account entry on the same clean CI emulator.
# This exercise opens the email form but does not enter credentials or trigger a provider.
adb shell am force-stop "$package"
adb shell am start -W -n "$package/$activity"
wait_for_dashboard

tap_visible_node() {
  local attr="$1" value="$2" coords x y
  coords="$(python3 - "$out/window.xml" "$attr" "$value" <<'PY'
import sys, re
from xml.etree import ElementTree as ET
xml, attr, value = sys.argv[1:]
for node in ET.parse(xml).iter('node'):
    if node.get(attr) == value:
        bounds = [int(n) for n in re.findall(r'\d+', node.get('bounds', ''))]
        if len(bounds) == 4 and bounds[2] > bounds[0] and bounds[3] > bounds[1]:
            print((bounds[0] + bounds[2]) // 2, (bounds[1] + bounds[3]) // 2)
            break
else:
    raise SystemExit(f"Expected visible UI node not found: {attr}={value}")
PY
)"
  read -r x y <<< "$coords"
  adb shell input tap "$x" "$y"
}

wait_for_login_node() {
  local marker="$1"
  for attempt in $(seq 1 15); do
    if timeout 15s adb shell uiautomator dump /sdcard/dashboard-preview.xml >/dev/null 2>&1 &&
      adb shell cat /sdcard/dashboard-preview.xml > "$out/window.xml" &&
      grep -Fq 'resource-id="'"$marker"'"' "$out/window.xml" && grep -Fq "$package" "$out/window.xml"; then
      return 0
    fi
    sleep 2
  done
  echo "Login screen node never became visible: $marker" >&2
  return 1
}

capture_login() {
  local name="$1"
  adb exec-out screencap -p > "$out/$name.png"
  python3 - "$out/$name.png" <<'PY'
import pathlib, struct, sys
image = pathlib.Path(sys.argv[1]).read_bytes()
assert image[:8] == b'\x89PNG\r\n\x1a\n' and len(image) > 1024
width, height = struct.unpack(">II", image[16:24])
assert width >= 320 and height >= 480
print(f"Verified login emulator capture: {width}x{height}")
PY
}
tap_visible_node "resource-id" "topbar_profile_btn"
wait_for_login_node "career_login_heading"
capture_login "career-hub-login"
tap_visible_node "resource-id" "auth_email_method"
wait_for_login_node "auth_email_field"
capture_login "career-hub-login-email"
rm -f "$out/window.xml"
