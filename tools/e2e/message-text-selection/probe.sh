#!/usr/bin/env bash
set -euo pipefail

# Critical capability probe P1-P6 for message-text-selection (plan §10).
# Uses plain serial-pinned adb + uiautomator dump (respects ANDROID_ADB_SERVER_PORT).

SERIAL="${ANDROID_SERIAL:-}"
EVIDENCE_DIR="build/e2e/message-text-selection"
SEED_M1=0
M1_TEXT="Alpha bravo charlie delta echo foxtrot"

usage() {
  cat <<EOF
Usage: $0 [--device <serial>] [--evidence-dir <dir>] [--seed-m1]
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --device) SERIAL="${2:-}"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="${2:-}"; shift 2 ;;
    --seed-m1) SEED_M1=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done

if [[ -z "$SERIAL" ]]; then
  echo "ERROR: Provide --device <serial> or set ANDROID_SERIAL." >&2
  exit 2
fi

mkdir -p "$EVIDENCE_DIR"
d() { adb -s "$SERIAL" "$@"; }

on_err() {
  d logcat -d -b crash > "${EVIDENCE_DIR}/crash.log" 2>/dev/null || true
}
trap on_err ERR

dump_ax() {
  d shell uiautomator dump /data/local/tmp/mts-probe.xml >/dev/null
  d exec-out cat /data/local/tmp/mts-probe.xml > "${EVIDENCE_DIR}/${1}.xml"
}

shot() {
  d exec-out screencap -p > "${EVIDENCE_DIR}/${1}.png"
}

find_bounds() {
  local xml_file="$1" query="$2" mode="${3:-text}"
  python3 - "$xml_file" "$query" "$mode" <<'PY'
import re, sys, xml.etree.ElementTree as ET
xml_file, query, mode = sys.argv[1], sys.argv[2], sys.argv[3]
for n in ET.parse(xml_file).iter("node"):
    a = n.attrib
    matched = False
    if mode == "text":
        matched = (a.get("text") == query or a.get("content-desc") == query)
    elif mode == "contains-text":
        matched = (query in (a.get("text") or "") or query in (a.get("content-desc") or ""))
    elif mode == "resource-id":
        rid = a.get("resource-id") or ""
        matched = (rid == query or rid.endswith("/" + query))
    elif mode == "textview-contains":
        matched = (a.get("class") == "android.widget.TextView" and query in (a.get("text") or ""))
    elif mode == "composer-edittext":
        matched = (a.get("class") == "android.widget.EditText")
    if matched:
        nums = list(map(int, re.findall(r"\d+", a.get("bounds", ""))))
        if len(nums) == 4 and nums[2] > nums[0] and nums[3] > nums[1]:
            x1, y1, x2, y2 = nums
            print((x1 + x2) // 2, (y1 + y2) // 2, x1, y1, x2, y2)
            sys.exit(0)
sys.exit(1)
PY
}

read_composer_text() {
  python3 - "$1" <<'PY'
import sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).iter("node"):
    a = n.attrib
    if a.get("class") == "android.widget.EditText":
        print(a.get("text") or "")
        sys.exit(0)
sys.exit(1)
PY
}

open_select_text_for_m1() {
  local prefix="$1"
  dump_ax "${prefix}-room"
  read -r mx my _ < <(find_bounds "${EVIDENCE_DIR}/${prefix}-room.xml" "$M1_TEXT" "contains-text")
  d shell input swipe "$mx" "$my" "$mx" "$my" 850
  sleep 1
  dump_ax "${prefix}-action-sheet"
  if ! find_bounds "${EVIDENCE_DIR}/${prefix}-action-sheet.xml" "Select text" "text" >/dev/null 2>&1; then
    d shell input swipe 500 1700 500 900 300
    sleep 1
    dump_ax "${prefix}-action-sheet"
  fi
  shot "${prefix}-action-sheet"
  python3 - "${EVIDENCE_DIR}/${prefix}-action-sheet.xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
coords = {}
for n in ET.parse(sys.argv[1]).iter("node"):
    t = n.attrib.get("text", "")
    if t in ("Copy text", "Select text"):
        coords[t] = list(map(int, re.findall(r"\d+", n.attrib["bounds"])))
assert "Copy text" in coords and "Select text" in coords, f"Missing expected actions: {coords}"
assert coords["Select text"][1] >= coords["Copy text"][1], f"Unexpected order: {coords}"
PY
  read -r stx sty _ < <(find_bounds "${EVIDENCE_DIR}/${prefix}-action-sheet.xml" "Select text" "text")
  d shell input tap "$stx" "$sty"
  sleep 1
}

if [[ "$SEED_M1" == "1" ]]; then
  dump_ax "00-before-seed"
  read -r cx cy _ < <(find_bounds "${EVIDENCE_DIR}/00-before-seed.xml" "" "composer-edittext")
  d shell input tap "$cx" "$cy"
  sleep 0.5
  d shell input text "${M1_TEXT// /%s}"
  sleep 0.5
  dump_ax "00-typed-m1"
  read -r sx sy _ < <(find_bounds "${EVIDENCE_DIR}/00-typed-m1.xml" "Send" "text")
  d shell input tap "$sx" "$sy"
  sleep 2
fi

# P1 & P2: Action sheet has Select text after Copy text; tap Select text -> overlay opens with M1 & selectable TextView bounds
open_select_text_for_m1 "P1"
dump_ax "P2-overlay"
shot "P2-overlay"
read -r _ _ left top right bottom < <(find_bounds "${EVIDENCE_DIR}/P2-overlay.xml" "$M1_TEXT" "textview-contains")
find_bounds "${EVIDENCE_DIR}/P2-overlay.xml" "Select text" "text" >/dev/null

# P3: Native long-press on a partial word inside the selectable TextView
word_x=$(( left + (right - left) / 3 ))
word_y=$(( top + 72 ))
d shell input swipe "$word_x" "$word_y" "$word_x" "$word_y" 900
sleep 1
dump_ax "P3-selection-active"
shot "P3-selection-active"

# P4: Native Copy (AX Copy node or KEYCODE_COPY=278 after P3) -> Close overlay
if read -r copy_x copy_y _ < <(find_bounds "${EVIDENCE_DIR}/P3-selection-active.xml" "Copy" "text"); then
  d shell input tap "$copy_x" "$copy_y"
else
  d shell input keyevent 278
fi
sleep 1
read -r close_x close_y _ < <(find_bounds "${EVIDENCE_DIR}/P2-overlay.xml" "message_text_selection-close" "resource-id")
d shell input tap "$close_x" "$close_y"
sleep 1
dump_ax "P4-after-close"

# P5: Paste into room composer EditText, assert strict partial substring, then clear draft
read -r comp_x comp_y _ < <(find_bounds "${EVIDENCE_DIR}/P4-after-close.xml" "" "composer-edittext")
d shell input tap "$comp_x" "$comp_y"
sleep 0.5
d shell input keyevent 279 # KEYCODE_PASTE
sleep 1
dump_ax "P5-composer-pasted"
shot "P5-composer-pasted"
pasted="$(read_composer_text "${EVIDENCE_DIR}/P5-composer-pasted.xml")"
python3 - "$pasted" "$M1_TEXT" <<'PY'
import sys
pasted, full_text = sys.argv[1], sys.argv[2]
print("Composer text after paste:", repr(pasted))
assert pasted and pasted in full_text and len(pasted) < len(full_text), (
    f"Expected strict non-empty partial substring of {full_text!r}, got {pasted!r}"
)
PY
d shell input keyevent 123
d shell input keyevent --longpress 67 67 67 67 67 67 67 67 67 67

# P6: Reopen Select text and press system Back -> returns to same room
open_select_text_for_m1 "P6"
d shell input keyevent 4 # KEYCODE_BACK
sleep 1
dump_ax "P6-after-back"
shot "P6-after-back"
find_bounds "${EVIDENCE_DIR}/P6-after-back.xml" "" "composer-edittext" >/dev/null
echo "PROBE P1-P6 PASS"
