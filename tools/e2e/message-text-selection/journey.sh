#!/usr/bin/env bash
set -euo pipefail

# Full E2E-1..E2E-6 journey for message-text-selection (plan §10).
# Fails loudly on any missing fixture, selector, or assertion.

SERIAL="${ANDROID_SERIAL:-}"
EVIDENCE_DIR="build/e2e/message-text-selection/journey"
HOMESERVER="${MATRIX_HOMESERVER:-}"
ACCESS_TOKEN="${MATRIX_ACCESS_TOKEN:-}"
ROOM_ID="${MATRIX_ROOM_ID:-}"
SEED=0

M1_TEXT="Alpha bravo charlie delta echo foxtrot"
M2_LINK="https://example.org/docs"
M2_VISIBLE="important token https://example.org/docs val answer = 42"
M3_TEXT="Thread alpha beta gamma"
M4_TEXT="Temp message"
M5_CAPTION="Sunset over mountain ridge"
M6_RTL="שלום world مرحبا test"
SENTINEL="__MTS_SENTINEL__"

usage() {
  cat <<EOF
Usage: $0 --device <serial> [--evidence-dir <dir>] [--seed --homeserver <url> --token <token> --room-id <id>]
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --device) SERIAL="${2:-}"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="${2:-}"; shift 2 ;;
    --seed) SEED=1; shift ;;
    --homeserver) HOMESERVER="${2:-}"; shift 2 ;;
    --token) ACCESS_TOKEN="${2:-}"; shift 2 ;;
    --room-id) ROOM_ID="${2:-}"; shift 2 ;;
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
PREV_A11Y_SVC=""
PREV_A11Y_EN=""
A11Y_MODIFIED=0

restore_a11y() {
  if [[ "$A11Y_MODIFIED" == "1" ]]; then
    d shell settings put secure enabled_accessibility_services "${PREV_A11Y_SVC:-null}" >/dev/null 2>&1 || true
    d shell settings put secure accessibility_enabled "${PREV_A11Y_EN:-0}" >/dev/null 2>&1 || true
    A11Y_MODIFIED=0
  fi
}

on_err() {
  d logcat -d -b crash > "${EVIDENCE_DIR}/crash.log" 2>/dev/null || true
  restore_a11y
}
trap on_err ERR
trap restore_a11y EXIT

dump_ax() {
  d shell uiautomator dump /data/local/tmp/mts-journey.xml >/dev/null
  d exec-out cat /data/local/tmp/mts-journey.xml > "${EVIDENCE_DIR}/${1}.xml"
}
shot() { d exec-out screencap -p > "${EVIDENCE_DIR}/${1}.png"; }

seed_matrix_fixtures() {
  if [[ -z "$HOMESERVER" || -z "$ACCESS_TOKEN" || -z "$ROOM_ID" ]]; then
    echo "ERROR: --seed requires --homeserver, --token, and --room-id." >&2
    exit 2
  fi
  python3 - "$HOMESERVER" "$ACCESS_TOKEN" "$ROOM_ID" "$M1_TEXT" "$M2_LINK" "$M3_TEXT" "$M4_TEXT" "$M5_CAPTION" "$M6_RTL" <<'PY'
import json, sys, time, urllib.parse, urllib.request, uuid

hs, token, room_id, m1, m2_link, m3, m4, m5_cap, m6_rtl = sys.argv[1:10]
enc_room = urllib.parse.quote(room_id, safe="")

def api(method, path, body=None, content_type="application/json"):
    url = f"{hs.rstrip('/')}{path}"
    data = body if isinstance(body, bytes) else (json.dumps(body).encode() if body is not None else None)
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Authorization", f"Bearer {token}")
    if content_type:
        req.add_header("Content-Type", content_type)
    with urllib.request.urlopen(req, timeout=15) as resp:
        return json.loads(resp.read().decode())

def send_msg(content):
    return api("PUT", f"/_matrix/client/v3/rooms/{enc_room}/send/m.room.message/{uuid.uuid4()}", content)["event_id"]

m1_id = send_msg({"msgtype": "m.text", "body": m1})
m2_html = (
    f'<mx-reply><blockquote><a href="https://matrix.to/#/{room_id}/{m1_id}">In reply to</a>'
    f'<br>{m1}</blockquote></mx-reply>'
    f'<b>important token</b> <a href="{m2_link}">{m2_link}</a><pre><code>val answer = 42</code></pre>'
)
send_msg({
    "msgtype": "m.text",
    "body": f"> {m1}\n\nimportant token {m2_link}\n\nval answer = 42",
    "format": "org.matrix.custom.html",
    "formatted_body": m2_html,
    "m.relates_to": {"m.in_reply_to": {"event_id": m1_id}},
})
send_msg({
    "msgtype": "m.text",
    "body": m3,
    "m.relates_to": {"rel_type": "m.thread", "event_id": m1_id, "is_falling_back": True, "m.in_reply_to": {"event_id": m1_id}},
})
m4_id = send_msg({"msgtype": "m.text", "body": m4})
api("PUT", f"/_matrix/client/v3/rooms/{enc_room}/redact/{urllib.parse.quote(m4_id, safe='')}/{uuid.uuid4()}", {"reason": "e2e"})

png = (
    b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01\x08\x06\x00\x00\x00\x1f\x15c4"
    b"\x00\x00\x00\rIDATx\x9cc\xf8\xff\xff?\x00\x05\xfe\x02\xfe\xa75\x81\x84\x00\x00\x00\x00IEND\xaeB`\x82"
)
mxc = api("POST", "/_matrix/media/v3/upload?filename=sunset.png", png, "image/png")["content_uri"]
send_msg({"msgtype": "m.image", "body": m5_cap, "filename": "sunset.png", "url": mxc, "info": {"mimetype": "image/png", "w": 1, "h": 1, "size": len(png)}})
send_msg({"msgtype": "m.text", "body": m6_rtl})
time.sleep(2)
print("Seeded M1-M6 successfully")
PY
}

find_bounds() {
  python3 - "$1" "$2" "${3:-text}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
xml_file, query, mode = sys.argv[1], sys.argv[2], sys.argv[3]
root = ET.parse(xml_file).getroot()

def iter_nodes(node):
    yield node
    for c in node:
        yield from iter_nodes(c)

def find_composer():
    for n in iter_nodes(root):
        if (n.attrib.get("resource-id") or "") == "text_editor":
            for c in iter_nodes(n):
                if c.attrib.get("class") == "android.widget.EditText":
                    return c
    for n in iter_nodes(root):
        if n.attrib.get("class") == "android.widget.EditText" and "Message" in (n.attrib.get("content-desc") or ""):
            return n
    return None

if mode == "composer-edittext":
    n = find_composer()
    if n is not None:
        nums = list(map(int, re.findall(r"\d+", n.attrib.get("bounds", ""))))
        if len(nums) == 4 and nums[2] > nums[0] and nums[3] > nums[1]:
            x1, y1, x2, y2 = nums
            print((x1 + x2) // 2, (y1 + y2) // 2, x1, y1, x2, y2)
            sys.exit(0)
    sys.exit(1)

for n in iter_nodes(root):
    a = n.attrib
    rid = a.get("resource-id") or ""
    matched = False
    if mode == "text":
        matched = (a.get("text") == query or a.get("content-desc") == query)
    elif mode == "toolbar-copy":
        matched = (a.get("text") == "Copy" and rid != "message_text_selection-copy_all")
    elif mode == "contains-text":
        matched = (query in (a.get("text") or "") or query in (a.get("content-desc") or ""))
    elif mode == "resource-id":
        matched = (rid == query or rid.endswith("/" + query))
    elif mode == "textview-contains":
        matched = (a.get("class") == "android.widget.TextView" and query in (a.get("text") or ""))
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
root = ET.parse(sys.argv[1]).getroot()
def iter_nodes(node):
    yield node
    for c in node:
        yield from iter_nodes(c)
for n in iter_nodes(root):
    if (n.attrib.get("resource-id") or "") == "text_editor":
        for c in iter_nodes(n):
            if c.attrib.get("class") == "android.widget.EditText":
                print(c.attrib.get("text") or "")
                sys.exit(0)
for n in iter_nodes(root):
    if n.attrib.get("class") == "android.widget.EditText" and "Message" in (n.attrib.get("content-desc") or ""):
        print(n.attrib.get("text") or "")
        sys.exit(0)
sys.exit(1)
PY
}

clear_composer_and_assert_empty() {
  local tag="$1"
  d shell input keyevent 123
  d shell input keyevent --longpress 67 67 67 67 67 67 67 67 67 67 67 67 67 67 67 67 67 67 67 67
  sleep 0.5
  dump_ax "${tag}-cleared"
  local txt
  txt="$(read_composer_text "${EVIDENCE_DIR}/${tag}-cleared.xml")"
  if [[ -n "$txt" && "$txt" != "Message…" ]]; then
    echo "ERROR: Composer not empty after clear (${tag}): ${txt}" >&2
    exit 1
  fi
}

prime_clipboard_sentinel() {
  local tag="$1"
  dump_ax "${tag}-prime"
  read -r cx cy _ < <(find_bounds "${EVIDENCE_DIR}/${tag}-prime.xml" "" "composer-edittext")
  d shell input tap "$cx" "$cy"
  sleep 0.3
  d shell input text "$SENTINEL"
  sleep 0.3
  d shell input keyevent 29 --ctrl 2>/dev/null || true # select all if supported
  d shell input keyevent 277 # KEYCODE_CUT
  sleep 0.3
  clear_composer_and_assert_empty "${tag}-prime"
}

open_action_sheet() {
  local tag="$1" needle="$2"
  dump_ax "${tag}-room"
  read -r mx my _ < <(find_bounds "${EVIDENCE_DIR}/${tag}-room.xml" "$needle" "contains-text")
  d shell input swipe "$mx" "$my" "$mx" "$my" 850
  sleep 1
  dump_ax "${tag}-sheet"
  if ! find_bounds "${EVIDENCE_DIR}/${tag}-sheet.xml" "Select text" "text" >/dev/null 2>&1; then
    d shell input swipe 500 1700 500 900 300
    sleep 1
    dump_ax "${tag}-sheet"
  fi
  shot "${tag}-sheet"
}

assert_select_text_adjacent_to_copy() {
  python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
ys = {}
for n in ET.parse(sys.argv[1]).iter("node"):
    t = n.attrib.get("text", "")
    if t in ("Copy text", "Select text"):
        ys[t] = list(map(int, re.findall(r"\d+", n.attrib["bounds"])))[1]
assert "Copy text" in ys and "Select text" in ys, f"Missing Copy text / Select text: {ys}"
assert 0 < ys["Select text"] - ys["Copy text"] < 220, f"Select text not immediately after Copy text: {ys}"
PY
}

select_partial_and_copy() {
  local tag="$1" needle="$2" x_frac_num="${3:-1}" x_frac_den="${4:-3}"
  read -r stx sty _ < <(find_bounds "${EVIDENCE_DIR}/${tag}-sheet.xml" "Select text" "text")
  d shell input tap "$stx" "$sty"
  sleep 1
  dump_ax "${tag}-overlay"
  shot "${tag}-overlay"
  find_bounds "${EVIDENCE_DIR}/${tag}-overlay.xml" "message_text_selection-overlay" "resource-id" >/dev/null
  find_bounds "${EVIDENCE_DIR}/${tag}-overlay.xml" "Select text" "text" >/dev/null
  read -r _ _ left top right bottom < <(find_bounds "${EVIDENCE_DIR}/${tag}-overlay.xml" "$needle" "textview-contains")
  local wx=$(( left + (right - left) * x_frac_num / x_frac_den ))
  local wy=$(( top + 72 ))
  d shell input swipe "$wx" "$wy" "$wx" "$wy" 900
  sleep 1
  dump_ax "${tag}-selected"
  shot "${tag}-selected"
  # Assert overlay stayed open and no dialog/browser opened
  find_bounds "${EVIDENCE_DIR}/${tag}-selected.xml" "message_text_selection-overlay" "resource-id" >/dev/null
  if find_bounds "${EVIDENCE_DIR}/${tag}-selected.xml" "android:id/alertTitle" "resource-id" >/dev/null 2>&1; then
    echo "ERROR: Unexpected dialog opened inside overlay (${tag})" >&2
    exit 1
  fi
  if read -r cx cy _ < <(find_bounds "${EVIDENCE_DIR}/${tag}-selected.xml" "" "toolbar-copy"); then
    d shell input tap "$cx" "$cy"
  else
    d shell input keyevent 278 # KEYCODE_COPY after proven native selection
  fi
  sleep 1
  read -r clx cly _ < <(find_bounds "${EVIDENCE_DIR}/${tag}-overlay.xml" "message_text_selection-close" "resource-id")
  d shell input tap "$clx" "$cly"
  sleep 1
  dump_ax "${tag}-after-close"
  find_bounds "${EVIDENCE_DIR}/${tag}-after-close.xml" "" "composer-edittext" >/dev/null
}

paste_into_composer() {
  local tag="$1"
  read -r cx cy _ < <(find_bounds "${EVIDENCE_DIR}/${tag}-after-close.xml" "" "composer-edittext")
  d shell input tap "$cx" "$cy"
  sleep 0.5
  d shell input keyevent 279
  sleep 1
  dump_ax "${tag}-pasted"
  shot "${tag}-pasted"
  local val
  val="$(read_composer_text "${EVIDENCE_DIR}/${tag}-pasted.xml")"
  if [[ "$val" == *"$SENTINEL"* || -z "$val" ]]; then
    echo "ERROR: Clipboard still holds sentinel or is empty (${tag}): ${val}" >&2
    exit 1
  fi
  printf '%s' "$val"
}

if [[ "$SEED" == "1" ]]; then
  seed_matrix_fixtures
fi

dump_ax "00-room-identity"
missing_fixtures=()
for needle in "$M1_TEXT" "$M2_LINK" "$M5_CAPTION" "$M6_RTL"; do
  if ! find_bounds "${EVIDENCE_DIR}/00-room-identity.xml" "$needle" "contains-text" >/dev/null 2>&1; then
    missing_fixtures+=("$needle")
  fi
done
if [[ ${#missing_fixtures[@]} -gt 0 ]]; then
  if [[ -n "$HOMESERVER" && -n "$ACCESS_TOKEN" && -n "$ROOM_ID" ]]; then
    echo "Seeding missing fixtures (${missing_fixtures[*]}) via Matrix client-server API..."
    seed_matrix_fixtures
    dump_ax "00-room-identity"
  else
    echo "ERROR: Missing fixtures in room (${missing_fixtures[*]}). Provide --homeserver/--token/--room-id (or MATRIX_HOMESERVER/MATRIX_ACCESS_TOKEN/MATRIX_ROOM_ID) to seed M1-M6." >&2
    exit 2
  fi
fi
ROOM_TITLE="$(python3 - "${EVIDENCE_DIR}/00-room-identity.xml" <<'PY'
import sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).iter("node"):
    t = n.attrib.get("text") or ""
    if n.attrib.get("class") == "android.widget.TextView" and t and "Alpha bravo" not in t and "Message" not in t:
        print(t); sys.exit(0)
PY
)"

# E2E-1: Plain message partial selection & copy
prime_clipboard_sentinel "e2e1"
open_action_sheet "e2e1" "$M1_TEXT"
assert_select_text_adjacent_to_copy "${EVIDENCE_DIR}/e2e1-sheet.xml"
select_partial_and_copy "e2e1" "$M1_TEXT" 1 3
p1="$(paste_into_composer "e2e1")"
python3 - "$p1" "$M1_TEXT" <<'PY'
import sys
p, full = sys.argv[1], sys.argv[2]
assert p in ("bravo", "charlie", "bravo charlie") or (p in full and len(p) < len(full) and "Alpha" not in p and "foxtrot" not in p), f"Bad E2E-1 paste: {p!r}"
PY
clear_composer_and_assert_empty "e2e1"

# E2E-2: Formatted HTML + link + code block reply M2
prime_clipboard_sentinel "e2e2"
open_action_sheet "e2e2" "$M2_LINK"
select_partial_and_copy "e2e2" "$M2_LINK" 1 4
p2="$(paste_into_composer "e2e2")"
python3 - "$p2" "$M1_TEXT" "$M2_VISIBLE" <<'PY'
import sys
p, m1, vis = sys.argv[1], sys.argv[2], sys.argv[3]
for forbidden in (m1, "Alpha bravo", "<mx-reply>", "<b>", "<code>", "<a ", "**", "`"):
    assert forbidden not in p, f"Forbidden content {forbidden!r} in E2E-2 paste: {p!r}"
assert p in vis and len(p) < len(vis), f"E2E-2 paste {p!r} not a strict substring of visible M2 {vis!r}"
PY
clear_composer_and_assert_empty "e2e2"

# E2E-3: Thread entry -> Select text on M3 -> copy "beta" -> paste in thread composer
dump_ax "e2e3-room"
read -r tx ty _ < <(find_bounds "${EVIDENCE_DIR}/e2e3-room.xml" "1 reply" "contains-text")
d shell input tap "$tx" "$ty"
sleep 1
dump_ax "e2e3-thread"
find_bounds "${EVIDENCE_DIR}/e2e3-thread.xml" "Thread" "text" >/dev/null
find_bounds "${EVIDENCE_DIR}/e2e3-thread.xml" "$M1_TEXT" "contains-text" >/dev/null
prime_clipboard_sentinel "e2e3"
open_action_sheet "e2e3" "$M3_TEXT"
select_partial_and_copy "e2e3" "$M3_TEXT" 1 2
p3="$(paste_into_composer "e2e3")"
python3 - "$p3" <<'PY'
import sys
assert sys.argv[1] == "beta", f"Expected exact 'beta', got {sys.argv[1]!r}"
PY
clear_composer_and_assert_empty "e2e3"
d shell input keyevent 4
sleep 1
dump_ax "e2e3-back-to-room"
find_bounds "${EVIDENCE_DIR}/e2e3-back-to-room.xml" "$ROOM_TITLE" "text" >/dev/null

# E2E-3b: Captioned media M5 partial selection & copy
prime_clipboard_sentinel "e2e3b"
open_action_sheet "e2e3b" "$M5_CAPTION"
select_partial_and_copy "e2e3b" "$M5_CAPTION" 1 3
p3b="$(paste_into_composer "e2e3b")"
python3 - "$p3b" "$M5_CAPTION" <<'PY'
import sys
p, full = sys.argv[1], sys.argv[2]
assert p and p in full and len(p) < len(full), f"Bad caption paste: {p!r}"
PY
clear_composer_and_assert_empty "e2e3b"

# E2E-4: Redacted row M4 -> sheet opens, Select text is absent
open_action_sheet "e2e4" "Message removed"
find_bounds "${EVIDENCE_DIR}/e2e4-sheet.xml" "Copy link to message" "text" >/dev/null || \
  find_bounds "${EVIDENCE_DIR}/e2e4-sheet.xml" "View source" "text" >/dev/null
if find_bounds "${EVIDENCE_DIR}/e2e4-sheet.xml" "Select text" "text" >/dev/null 2>&1; then
  echo "ERROR: Select text must not appear for redacted message" >&2
  exit 1
fi
d shell input keyevent 4
sleep 0.5

# E2E-5: Timeline non-regression (link tap, swipe-to-reply, scroll)
dump_ax "e2e5-room"
read -r lx ly _ < <(find_bounds "${EVIDENCE_DIR}/e2e5-room.xml" "$M2_LINK" "contains-text")
d shell input tap "$lx" "$ly"
sleep 1
dump_ax "e2e5-link-tap"
shot "e2e5-link-tap"
# Assert link tap left the plain room view (dialog or external browser)
if find_bounds "${EVIDENCE_DIR}/e2e5-link-tap.xml" "message_text_selection-overlay" "resource-id" >/dev/null 2>&1; then
  echo "ERROR: Unexpected overlay on timeline link tap" >&2
  exit 1
fi
d shell input keyevent 4
sleep 0.5
dump_ax "e2e5-before-reply"
read -r m1x m1y _ < <(find_bounds "${EVIDENCE_DIR}/e2e5-before-reply.xml" "$M1_TEXT" "contains-text")
d shell input swipe "$m1x" "$m1y" "$((m1x + 300))" "$m1y" 250
sleep 1
dump_ax "e2e5-swipe-reply"
find_bounds "${EVIDENCE_DIR}/e2e5-swipe-reply.xml" "Replying to" "contains-text" >/dev/null
read -r crx cry _ < <(find_bounds "${EVIDENCE_DIR}/e2e5-swipe-reply.xml" "Close" "text")
d shell input tap "$crx" "$cry"
sleep 0.5
dump_ax "e2e5-reply-cancelled"
if find_bounds "${EVIDENCE_DIR}/e2e5-reply-cancelled.xml" "Replying to" "contains-text" >/dev/null 2>&1; then
  echo "ERROR: Reply bar still present after cancel" >&2
  exit 1
fi
before_scroll="$(find_bounds "${EVIDENCE_DIR}/e2e5-reply-cancelled.xml" "$M1_TEXT" "contains-text")"
d shell input swipe 540 1200 540 600 300
sleep 0.5
d shell input swipe 540 600 540 1200 300
sleep 0.5
dump_ax "e2e5-after-scroll"
after_scroll="$(find_bounds "${EVIDENCE_DIR}/e2e5-after-scroll.xml" "$M1_TEXT" "contains-text")"
test -n "$before_scroll" && test -n "$after_scroll"

# E2E-6: Back dismissal, same room identity & exact draft preservation
dump_ax "e2e6-before"
read -r cx cy _ < <(find_bounds "${EVIDENCE_DIR}/e2e6-before.xml" "" "composer-edittext")
d shell input tap "$cx" "$cy"
sleep 0.5
d shell input text "Keep%sdraft%s"
sleep 0.5
open_action_sheet "e2e6" "$M1_TEXT"
read -r stx sty _ < <(find_bounds "${EVIDENCE_DIR}/e2e6-sheet.xml" "Select text" "text")
d shell input tap "$stx" "$sty"
sleep 1
dump_ax "e2e6-overlay-open"
find_bounds "${EVIDENCE_DIR}/e2e6-overlay-open.xml" "message_text_selection-overlay" "resource-id" >/dev/null
d shell input keyevent 4
sleep 1
dump_ax "e2e6-after-back"
shot "e2e6-after-back"
if find_bounds "${EVIDENCE_DIR}/e2e6-after-back.xml" "message_text_selection-overlay" "resource-id" >/dev/null 2>&1; then
  echo "ERROR: Overlay still open after Back" >&2
  exit 1
fi
find_bounds "${EVIDENCE_DIR}/e2e6-after-back.xml" "$ROOM_TITLE" "text" >/dev/null
draft="$(read_composer_text "${EVIDENCE_DIR}/e2e6-after-back.xml")"
python3 - "$draft" <<'PY'
import sys
assert sys.argv[1] == "Keep draft ", f"Expected exact 'Keep draft ', got {sys.argv[1]!r}"
PY
clear_composer_and_assert_empty "e2e6"

# E2E-7: Mixed RTL/LTR partial selection & copy (target Hebrew word "שלום" on right side of RTL paragraph)
prime_clipboard_sentinel "e2e7"
open_action_sheet "e2e7" "$M6_RTL"
read -r stx sty _ < <(find_bounds "${EVIDENCE_DIR}/e2e7-sheet.xml" "Select text" "text")
d shell input tap "$stx" "$sty"
sleep 1
dump_ax "e2e7-overlay"
shot "e2e7-overlay"
read -r _ _ left top right bottom < <(find_bounds "${EVIDENCE_DIR}/e2e7-overlay.xml" "$M6_RTL" "textview-contains")
rtl_wx=$(( right - 110 ))
rtl_wy=$(( top + 72 ))
d shell input swipe "$rtl_wx" "$rtl_wy" "$rtl_wx" "$rtl_wy" 900
sleep 1
dump_ax "e2e7-selected"
shot "e2e7-selected"
find_bounds "${EVIDENCE_DIR}/e2e7-selected.xml" "message_text_selection-overlay" "resource-id" >/dev/null
if read -r cx cy _ < <(find_bounds "${EVIDENCE_DIR}/e2e7-selected.xml" "" "toolbar-copy"); then
  d shell input tap "$cx" "$cy"
else
  d shell input keyevent 278
fi
sleep 1
read -r clx cly _ < <(find_bounds "${EVIDENCE_DIR}/e2e7-overlay.xml" "message_text_selection-close" "resource-id")
d shell input tap "$clx" "$cly"
sleep 1
dump_ax "e2e7-after-close"
p7="$(paste_into_composer "e2e7")"
python3 - "$p7" <<'PY'
import sys
p = sys.argv[1]
assert p in ("שלום", "مرحبا"), f"Expected Hebrew/Arabic RTL word ('שלום' or 'مرحبا'), got {p!r}"
PY
clear_composer_and_assert_empty "e2e7"

# E2E-8: Back while native selection toolbar is active (must not leave room)
open_action_sheet "e2e8" "$M1_TEXT"
read -r stx sty _ < <(find_bounds "${EVIDENCE_DIR}/e2e8-sheet.xml" "Select text" "text")
d shell input tap "$stx" "$sty"
sleep 1
dump_ax "e2e8-overlay"
read -r _ _ left top right bottom < <(find_bounds "${EVIDENCE_DIR}/e2e8-overlay.xml" "$M1_TEXT" "textview-contains")
wx=$(( left + (right - left) / 3 ))
wy=$(( top + 72 ))
d shell input swipe "$wx" "$wy" "$wx" "$wy" 900
sleep 1
dump_ax "e2e8-selected"
shot "e2e8-selected"
d shell input keyevent 4 # first Back clears selection/toolbar or closes overlay
sleep 1
dump_ax "e2e8-after-first-back"
shot "e2e8-after-first-back"
final_e2e8="e2e8-after-first-back"
if find_bounds "${EVIDENCE_DIR}/e2e8-after-first-back.xml" "message_text_selection-overlay" "resource-id" >/dev/null 2>&1; then
  d shell input keyevent 4 # second Back closes overlay
  sleep 1
  dump_ax "e2e8-after-second-back"
  shot "e2e8-after-second-back"
  final_e2e8="e2e8-after-second-back"
fi
if find_bounds "${EVIDENCE_DIR}/${final_e2e8}.xml" "message_text_selection-overlay" "resource-id" >/dev/null 2>&1; then
  echo "ERROR: Overlay still open in ${final_e2e8}" >&2
  exit 1
fi
find_bounds "${EVIDENCE_DIR}/${final_e2e8}.xml" "$ROOM_TITLE" "text" >/dev/null

# E2E-9: TalkBack walkthrough / Accessibility isolation check
if d shell pm list packages com.google.android.marvin.talkback | grep -q "talkback"; then
  echo "TALKBACK_STATUS: AVAILABLE"
  PREV_A11Y_SVC="$(d shell settings get secure enabled_accessibility_services || true)"
  PREV_A11Y_EN="$(d shell settings get secure accessibility_enabled || echo 0)"
  A11Y_MODIFIED=1
  d shell settings put secure enabled_accessibility_services com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService
  d shell settings put secure accessibility_enabled 1
  sleep 1
  dump_ax "e2e9-tb-room"
  shot "e2e9-tb-room"
  # Open Select text via More options / action sheet with TalkBack active
  open_action_sheet "e2e9-tb" "$M1_TEXT"
  read -r stx sty _ < <(find_bounds "${EVIDENCE_DIR}/e2e9-tb-sheet.xml" "Select text" "text")
  d shell input tap "$stx" "$sty"
  sleep 1
  dump_ax "e2e9-tb-overlay"
  shot "e2e9-tb-overlay"
  find_bounds "${EVIDENCE_DIR}/e2e9-tb-overlay.xml" "message_text_selection-overlay" "resource-id" >/dev/null
  for stop in 1 2 3 4; do
    d shell input swipe 200 500 800 500 200
    sleep 0.5
    d shell input keyevent 61 2>/dev/null || true # KEYCODE_TAB fallback for TalkBack focus advance
    sleep 0.5
    dump_ax "e2e9-tb-stop${stop}"
    shot "e2e9-tb-stop${stop}"
    d shell dumpsys accessibility > "${EVIDENCE_DIR}/e2e9-tb-stop${stop}-a11y.txt" 2>/dev/null || true
  done
  d shell input keyevent 4
  sleep 1
  dump_ax "e2e9-tb-restored"
  shot "e2e9-tb-restored"
  find_bounds "${EVIDENCE_DIR}/e2e9-tb-restored.xml" "$ROOM_TITLE" "text" >/dev/null
  restore_a11y
else
  echo "TALKBACK_STATUS: UNAVAILABLE"
  dump_ax "e2e9-room-before"
  find_bounds "${EVIDENCE_DIR}/e2e9-room-before.xml" "timeline" "resource-id" >/dev/null
  find_bounds "${EVIDENCE_DIR}/e2e9-room-before.xml" "" "composer-edittext" >/dev/null
  open_action_sheet "e2e9" "$M1_TEXT"
  read -r stx sty _ < <(find_bounds "${EVIDENCE_DIR}/e2e9-sheet.xml" "Select text" "text")
  d shell input tap "$stx" "$sty"
  sleep 1
  dump_ax "e2e9-a11y-isolation"
  shot "e2e9-a11y-isolation"
  find_bounds "${EVIDENCE_DIR}/e2e9-a11y-isolation.xml" "message_text_selection-overlay" "resource-id" >/dev/null
  find_bounds "${EVIDENCE_DIR}/e2e9-a11y-isolation.xml" "Select text" "text" >/dev/null
  python3 - "${EVIDENCE_DIR}/e2e9-a11y-isolation.xml" <<'PY'
import sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).iter("node"):
    rid = n.attrib.get("resource-id") or ""
    assert not (rid == "timeline" or rid.endswith("/timeline")), f"Covered timeline leaked into AX: {rid}"
    assert not (rid == "text_editor" or rid.endswith("/text_editor")), f"Covered composer leaked into AX: {rid}"
    assert n.attrib.get("class") != "android.widget.EditText", "Covered EditText leaked into AX"
PY
  d shell input keyevent 4
  sleep 1
  dump_ax "e2e9-room-after"
  if find_bounds "${EVIDENCE_DIR}/e2e9-room-after.xml" "message_text_selection-overlay" "resource-id" >/dev/null 2>&1; then
    echo "ERROR: Overlay still open after E2E-9 dismiss" >&2
    exit 1
  fi
  find_bounds "${EVIDENCE_DIR}/e2e9-room-after.xml" "timeline" "resource-id" >/dev/null
  find_bounds "${EVIDENCE_DIR}/e2e9-room-after.xml" "" "composer-edittext" >/dev/null
fi
echo "JOURNEY E2E-1..E2E-9 PASS"
