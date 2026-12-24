#!/usr/bin/env bash
set -uo pipefail

OUT=gauntlet
APK=gauntlet-apk/alias.apk
PKG=com.ace.alias

adb() { timeout "${ADB_TIMEOUT:-45}" adb "$@"; }

mkdir -p "$OUT"
ADB_TIMEOUT=90 adb wait-for-device
adb shell input keyevent 82 || true
adb shell settings put global hide_error_dialogs 1 || true
adb shell wm size 1080x2340 > "$OUT/wmsize.txt" 2>&1 || true
sleep 2
ADB_TIMEOUT=300 adb install -r "$APK" > "$OUT/install.txt" 2>&1 || { cat "$OUT/install.txt"; exit 1; }
adb shell pm clear "$PKG" > "$OUT/clear.txt" 2>&1 || true
adb logcat -c || true
sleep 3

SIZE=$(adb shell wm size | tr -d '\r' | grep -o '[0-9]*x[0-9]*' | tail -1)
W=${SIZE%x*}
H=${SIZE#*x}
echo "screen ${W}x${H}" > "$OUT/screen.txt"
: > "$OUT/checks.txt"
: > "$OUT/taps.txt"

check() {
  local name="$1" needle="$2" file="$3"
  if grep -qF -- "$needle" "$file" 2>/dev/null; then
    echo "$name: YES" >> "$OUT/checks.txt"
  else
    echo "$name: NO" >> "$OUT/checks.txt"
  fi
}

check_any() {
  local name="$1" needle="$2"; shift 2
  if grep -qF -- "$needle" "$@" 2>/dev/null; then
    echo "$name: YES" >> "$OUT/checks.txt"
  else
    echo "$name: NO" >> "$OUT/checks.txt"
  fi
}

launch() {
  adb shell am force-stop "$PKG" || true
  sleep 1
  adb shell am start -W -n "$PKG/.MainActivity" "$@" > "$OUT/last_start.txt" 2>&1 || true
}

shot() {
  sleep "$2"
  adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true
  if [ ! -s "$OUT/$1.png" ]; then
    rm -f "$OUT/$1.png"
    # Secure windows block screencap; the emulator's own framebuffer capture still works
    timeout 20 adb emu screenrecord screenshot "$(pwd)/$OUT/$1.png" >/dev/null 2>&1 || true
  fi
  if [ ! -s "$OUT/$1.png" ]; then
    sleep 2
    adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true
  fi
  echo "shot $1"
}

dump_ui() {
  rm -f "$OUT/$1.xml"
  adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1 || true
  for _i in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    adb pull /sdcard/ui.xml "$OUT/$1.xml" >/dev/null 2>&1 || true
    if [ -s "$OUT/$1.xml" ]; then return 0; fi
    sleep 2
  done
}

kb_shown() {
  if adb shell dumpsys input_method 2>/dev/null | tr -d '\r' | grep -q 'mInputShown=true'; then echo yes; else echo no; fi
}

kb_off() {
  sleep 1
}

scroll_down() {
  adb shell input swipe $((W / 2)) $((H * 45 / 100)) $((W / 2)) $((H * 15 / 100)) 320 || true
  sleep 2
}

scroll_top() {
  for _i in 1 2 3; do
    adb shell input swipe $((W / 2)) $((H * 35 / 100)) $((W / 2)) $((H * 86 / 100)) 250 || true
  done
  sleep 2
}

tap_text() {
  local want="$1"
  local mode="${2:-exact}"
  dump_ui last
  local coords
  coords=$(python3 - "$OUT/last.xml" "$want" "$mode" "$H" "$W" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, want, mode, H, W = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5])
try:
    root = ET.parse(path).getroot()
except Exception:
    print(''); sys.exit(0)
parent = {c: p for p in root.iter() for c in p}

def own_bounds(n):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
    if not m:
        return None
    x1, y1, x2, y2 = (int(m.group(i)) for i in (1, 2, 3, 4))
    if x2 > x1 and y2 > y1:
        return (x1, y1, x2, y2)
    return None

def bounds(n):
    cur = n
    for _ in range(6):
        if cur is None:
            return None
        b = own_bounds(cur)
        if b is not None:
            return b
        cur = parent.get(cur)
    return None

best_exact = None
best_any = None
for n in root.iter('node'):
    txt = (n.get('text') or '').strip()
    desc = (n.get('content-desc') or '').strip()
    b = bounds(n)
    if b is None:
        continue
    x1, y1, x2, y2 = b
    cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    if not (10 <= cx < W - 10 and 10 <= cy < H - 10):
        continue
    area = (x2 - x1) * (y2 - y1)
    for cand in (txt, desc):
        if not cand:
            continue
        if cand == want:
            if best_exact is None or area > best_exact[0]:
                best_exact = (area, cx, cy)
        if mode != 'exact' and want.lower() in cand.lower():
            if best_any is None or area > best_any[0]:
                best_any = (area, cx, cy)
best = best_exact if best_exact is not None else (best_any if mode != 'exact' else None)
if best is not None:
    print(f"{best[1]} {best[2]}")
PY
)
  coords=$(echo "$coords" | tr -d '\r' | tail -1)
  if [ -n "$coords" ]; then
    adb shell input tap $coords
    sleep 1
    echo "tapped [$want] at $coords" | tee -a "$OUT/taps.txt"
    return 0
  else
    echo "NOT FOUND: [$want]" | tee -a "$OUT/taps.txt"
    return 1
  fi
}

tap_scroll() {
  local want="$1" tries="${2:-4}"
  for _j in $(seq 1 "$tries"); do
    if tap_text "$want" exact; then return 0; fi
    scroll_down
  done
  return 1
}

tap_scroll_any() {
  local want="$1" tries="${2:-4}"
  for _j in $(seq 1 "$tries"); do
    if tap_text "$want" any; then return 0; fi
    scroll_down
  done
  return 1
}

text_y() {
  local want="$1"
  dump_ui texty
  python3 - "$OUT/texty.xml" "$want" <<'PY2'
import sys, re, xml.etree.ElementTree as ET
path, want = sys.argv[1], sys.argv[2]
try:
    root = ET.parse(path).getroot()
except Exception:
    print(''); sys.exit(0)
for n in root.iter('node'):
    t = (n.get('text') or '').strip()
    if t == want:
        m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
        if m:
            y1, y2 = int(m.group(2)), int(m.group(4))
            if y2 > y1:
                print((y1 + y2) // 2); sys.exit(0)
print('')
PY2
}

long_press_text() {
  local want="$1"
  dump_ui last
  local coords
  coords=$(python3 - "$OUT/last.xml" "$want" "$H" "$W" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, want, H, W = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
try:
    root = ET.parse(path).getroot()
except Exception:
    print(''); sys.exit(0)
parent = {c: p for p in root.iter() for c in p}
def own_bounds(n):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
    if not m: return None
    x1, y1, x2, y2 = (int(m.group(i)) for i in (1, 2, 3, 4))
    if x2 > x1 and y2 > y1: return (x1, y1, x2, y2)
    return None
def bounds(n):
    cur = n
    for _ in range(6):
        if cur is None: return None
        b = own_bounds(cur)
        if b is not None: return b
        cur = parent.get(cur)
    return None
best = None
for n in root.iter('node'):
    cands = [(n.get('text') or '').strip(), (n.get('content-desc') or '').strip()]
    b = bounds(n)
    if b is None: continue
    x1, y1, x2, y2 = b
    cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    if not (10 <= cx < W - 10 and 10 <= cy < H - 10): continue
    area = (x2 - x1) * (y2 - y1)
    for cand in cands:
        if cand and (cand == want or want.lower() in cand.lower()):
            if best is None or area > best[0]: best = (area, cx, cy)
if best is not None:
    print(f"{best[1]} {best[2]}")
PY
)
  coords=$(echo "$coords" | tr -d '\r' | tail -1)
  if [ -n "$coords" ]; then
    set -- $coords
    adb shell input swipe "$1" "$2" "$1" "$2" 950
    sleep 1
    echo "long-pressed [$want] at $coords" | tee -a "$OUT/taps.txt"
    return 0
  else
    echo "NOT FOUND (long): [$want]" | tee -a "$OUT/taps.txt"
    return 1
  fi
}

row_y() {
  dump_ui row_tmp
  local y
  y=$(python3 - "$OUT/row_tmp.xml" "SORT:" "DATE:" "★ FAV" "MERGE" "SHARE" "MOVE" "PINNED" "RECENT" "CODES" "IMAGES" "TEXT" "NUMBERS" "CONTACTS" "LINKS" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path = sys.argv[1]
anchors = sys.argv[2:]
try:
    root = ET.parse(path).getroot()
except Exception:
    print(''); sys.exit(0)
parent = {c: p for p in root.iter() for c in p}
def own(n):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
    if not m: return None
    x1, y1, x2, y2 = (int(m.group(i)) for i in (1, 2, 3, 4))
    return (x1, y1, x2, y2) if x2 > x1 and y2 > y1 else None
def bounds(n):
    cur = n
    for _ in range(6):
        if cur is None: return None
        b = own(cur)
        if b is not None: return b
        cur = parent.get(cur)
    return None
found_exact = {}
found_loose = {}
for n in root.iter('node'):
    t = (n.get('text') or '').strip()
    b = bounds(n)
    if not b: continue
    y = (b[1] + b[3]) // 2
    for a in anchors:
        if t == a:
            if a not in found_exact: found_exact[a] = y
        elif t.startswith(a) or a in t:
            if a not in found_loose: found_loose[a] = y
printed = False
for a in anchors:
    if a in found_exact:
        print(found_exact[a]); printed = True; break
if not printed:
    for a in anchors:
        if a in found_loose:
            print(found_loose[a]); break
PY
)
  echo "$y" | tr -d '\r' | tail -1
}

row_swipe() {
  local anchor="${1:-SORT:}" dir="${2:-left}"
  local y
  y=$(row_y)
  y=$(echo "$y" | tr -d '\r' | tail -1)
  if [ -z "$y" ]; then return 1; fi
  if [ "$dir" = "left" ]; then
    adb shell input swipe $((W * 86 / 100)) "$y" $((W * 14 / 100)) "$y" 300 || true
  else
    adb shell input swipe $((W * 14 / 100)) "$y" $((W * 86 / 100)) "$y" 300 || true
  fi
  sleep 1
}

row_visible() {
  local want="$1"
  dump_ui rowvis
  python3 - "$OUT/rowvis.xml" "$want" "$W" "$H" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, want, W, H = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
try:
    root = ET.parse(path).getroot()
except Exception:
    print('no'); sys.exit(0)
for n in root.iter('node'):
    t = (n.get('text') or '')
    if want.lower() in t.lower():
        m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
            if 5 <= cx < W - 5 and 5 <= cy < H - 5:
                print('yes'); sys.exit(0)
print('no')
PY
}

row_swipe_to() {
  local want="$1" dir="${2:-left}" tries="${3:-6}"
  for _k in $(seq 1 "$tries"); do
    if [ "$(row_visible "$want" | tr -d '\r' | tail -1)" = "yes" ]; then return 0; fi
    row_swipe "SORT:" "$dir"
  done
  return 1
}

chips_swipe() {
  local dir="${1:-left}"
  row_swipe "SORT:" "$dir"
}

type_pin() {
  local digits="$1"
  dump_ui pinpad
  local coords
  coords=$(python3 - "$OUT/pinpad.xml" "$digits" "$H" "$W" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, digits, H, W = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
try:
    root = ET.parse(path).getroot()
except Exception:
    print(''); sys.exit(0)
parent = {c: p for p in root.iter() for c in p}
def own_bounds(n):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
    if not m: return None
    x1,y1,x2,y2 = (int(m.group(i)) for i in (1,2,3,4))
    return (x1,y1,x2,y2) if x2 > x1 and y2 > y1 else None
def bounds(n):
    cur = n
    for _ in range(6):
        if cur is None: return None
        b = own_bounds(cur)
        if b is not None: return b
        cur = parent.get(cur)
    return None
centers = {}
for n in root.iter('node'):
    txt = (n.get('text') or '').strip()
    if len(txt) == 1 and txt in '0123456789':
        b = bounds(n)
        if b:
            x1,y1,x2,y2 = b
            cx, cy = (x1+x2)//2, (y1+y2)//2
            if 10 <= cx < W-10 and 10 <= cy < H-10:
                centers[txt] = (cx, cy)
out = []
for ch in digits:
    if ch in centers:
        out.append(f"{centers[ch][0]} {centers[ch][1]}")
print(';'.join(out))
PY
)
  if [ -z "$coords" ]; then
    for ((i=0; i<${#digits}; i++)); do tap_text "${digits:$i:1}" exact || true; sleep 0.4; done
  else
    IFS=';' read -ra taps <<< "$coords"
    for t in "${taps[@]}"; do
      if [ -n "$t" ]; then adb shell input tap $t || true; sleep 0.35; fi
    done
  fi
  sleep 1
}

type_in_field() {
  local desc="$1" text="$2" tries="${3:-4}"
  kb_off
  if ! tap_text "$desc" exact; then
    scroll_down
    if ! tap_text "$desc" exact; then
      tap_scroll "$desc" "$tries" || true
    fi
  fi
  sleep 1
  adb shell input text "$text" || true
  sleep 1
  kb_off
  sleep 1
}

unlock_if_locked() {
  dump_ui lockchk
  if grep -qF "ENTER YOUR PIN" "$OUT/lockchk.xml" 2>/dev/null; then
    type_pin "123456"
    sleep 3
  fi
}

check_not() {
  local name="$1" needle="$2" file="$3"
  if grep -qF -- "$needle" "$file" 2>/dev/null; then
    echo "$name: NO" >> "$OUT/checks.txt"
  else
    echo "$name: YES" >> "$OUT/checks.txt"
  fi
}

wait_dump() {
  local name="$1" needle="$2" tries="${3:-6}"
  for _k in $(seq 1 "$tries"); do
    dump_ui "$name"
    if grep -qF -- "$needle" "$OUT/$name.xml" 2>/dev/null; then return 0; fi
    sleep 1
  done
  return 1
}


kb_shown() {
  if adb shell dumpsys input_method 2>/dev/null | tr -d '\r' | grep -q 'mInputShown=true'; then echo yes; else echo no; fi
}

kb_hide() {
  local n=0
  while [ "$(kb_shown)" = "yes" ] && [ $n -lt 3 ]; do
    adb shell input keyevent 4 || true
    sleep 1
    n=$((n+1))
  done
  sleep 1
}

tap_desc_scroll() {
  local want="$1" tries="${2:-5}"
  for _j in $(seq 1 "$tries"); do
    if tap_text "$want" exact; then return 0; fi
    scroll_down
  done
  return 1
}

# ---------- 1. sign up ----------
launch
sleep 5
shot 01-signup 0
dump_ui 01-signup
check "signup boot line" "ALIAS SECURE TERMINAL v1.1" "$OUT/01-signup.xml"
check "boot skip hint" "TAP TO SKIP" "$OUT/01-signup.xml"
tap_text "TAP TO SKIP" exact || true
sleep 1
dump_ui 01b-signup
check "signup title" "PRIVATE CHANNEL TERMINAL" "$OUT/01b-signup.xml"
check "signup identity label" "IDENTITY" "$OUT/01b-signup.xml"
check "signup code label" "ENTRY CODE · 4 DIGITS" "$OUT/01b-signup.xml"
check "signup create button" "> CREATE ACCOUNT" "$OUT/01b-signup.xml"
tap_desc_scroll "Name field" 4 || true
sleep 1
adb shell input text "Gauntlet%sQA" || true
sleep 1
kb_hide
tap_desc_scroll "Entry code field" 4 || true
sleep 1
adb shell input text "1234" || true
sleep 1
kb_hide
tap_scroll "> CREATE ACCOUNT" 4 || true
wait_dump 02-chats "PALLY" 15
shot 02-chats 1
dump_ui 02-chats
check "chats header" "ALIAS // GAUNTLET QA" "$OUT/02-chats.xml"
check "pinned pally thread" "PALLY" "$OUT/02-chats.xml"
check "pinned tag" "PINNED" "$OUT/02-chats.xml"
check "new chat button" "+ NEW CHAT" "$OUT/02-chats.xml"
check "friends button" "FRIENDS" "$OUT/02-chats.xml"
check "settings button" "SETTINGS" "$OUT/02-chats.xml"
check "pally subtitle" "PX CHANNEL" "$OUT/02-chats.xml"
check "chat search field" "SEARCH CHATS" "$OUT/02-chats.xml"

# ---------- 2. new chat + whatsapp autocomplete ----------
tap_text "+ NEW CHAT" exact || true
wait_dump 03-newchat "OPEN CHANNEL" 6
dump_ui 03-newchat
check "new chat title" "NEW CHAT" "$OUT/03-newchat.xml"
check "new chat prompt" "WHO DO YOU WANT TO PUT ON?" "$OUT/03-newchat.xml"
check "new chat open button" "OPEN CHANNEL" "$OUT/03-newchat.xml"
tap_desc_scroll "Name field" 3 || true
sleep 1
adb shell input text "yumna" || true
sleep 2
kb_hide
sleep 1
dump_ui 03b-autocomplete
check "autocomplete header" "FROM YOUR WHATSAPP" "$OUT/03b-autocomplete.xml"
check "autocomplete suggestion" "▸ yumna" "$OUT/03b-autocomplete.xml"
tap_text "▸ yumna" exact || true
sleep 1
dump_ui 03c-picked
check "autocomplete fills name" "yumna" "$OUT/03c-picked.xml"
tap_text "back" exact || true
wait_dump 03d-list "PALLY" 8
tap_text "+ NEW CHAT" exact || true
wait_dump 03e-newchat "OPEN CHANNEL" 6
tap_desc_scroll "Name field" 3 || true
sleep 1
adb shell input text "Test" || true
sleep 1
kb_hide
tap_scroll "OPEN CHANNEL" 4 || true
wait_dump 04-chat "MODE: ?" 12
shot 04-chat 1
dump_ui 04-chat
check "chat shows nickname" "Test" "$OUT/04-chat.xml"
check "chat resolving line" "RESOLVING ON ACE'S WHATSAPP..." "$OUT/04-chat.xml"
check "chat mode button" "MODE: ?" "$OUT/04-chat.xml"
check "chat menu button" "MENU" "$OUT/04-chat.xml"

# ---------- 3. send a message ----------
tap_desc_scroll "Message field" 3 || true
sleep 1
adb shell input text "[gauntlet]%shello" || true
sleep 1
kb_hide
tap_text "SEND" exact || true
sleep 3
dump_ui 05-sent
shot 05-sent 1
check "sent bubble" "[gauntlet] hello" "$OUT/05-sent.xml"
check "thinking indicator" "PALLY IS TYPING..." "$OUT/05-sent.xml"
check "hourly check note" "PALLY CHECKS AT THE TOP OF THE HOUR" "$OUT/05-sent.xml"
if grep -Eq '[0-2][0-9]:[0-5][0-9]' "$OUT/05-sent.xml" 2>/dev/null; then
  echo "message timestamp: YES" >> "$OUT/checks.txt"
else
  echo "message timestamp: NO" >> "$OUT/checks.txt"
fi
long_press_text "[gauntlet] hello" || true
wait_dump 05b-msgmenu "MESSAGE ACTIONS" 5
dump_ui 05b-msgmenu
check "message menu title" "MESSAGE ACTIONS" "$OUT/05b-msgmenu.xml"
check "message menu copy" "COPY" "$OUT/05b-msgmenu.xml"
check "message menu delete" "DELETE MESSAGE" "$OUT/05b-msgmenu.xml"
check "message menu react" "❤️" "$OUT/05b-msgmenu.xml"
tap_text "CANCEL" exact || true
sleep 1

# ---------- 4. back to list ----------
tap_text "back" exact || true
wait_dump 06-list "PALLY" 8
shot 06-list 1
dump_ui 06-list
check "list has test thread" "TEST" "$OUT/06-list.xml"
check "list shows choose mode" "CHOOSE A MODE" "$OUT/06-list.xml"

# ---------- 5. friends ----------
tap_text "FRIENDS" exact || true
wait_dump 07-friends "GAUNTLET QA" 12
shot 07-friends 1
dump_ui 07-friends
check "friends title" "FRIENDS" "$OUT/07-friends.xml"
check "friends self listed" "GAUNTLET QA" "$OUT/07-friends.xml"
check "friends online dot" "● ONLINE" "$OUT/07-friends.xml"
check "friends avatar doodle" "avatar" "$OUT/07-friends.xml"
tap_text "back" exact || true
wait_dump 07b-back "PALLY" 8

# ---------- 6. settings: change code, lock, unlock ----------
tap_text "SETTINGS" exact || true
wait_dump 08-settings "CHANGE ENTRY CODE" 8
shot 08-settings 1
dump_ui 08-settings
check "settings title" "SETTINGS" "$OUT/08-settings.xml"
check "settings account" "USER: GAUNTLET QA" "$OUT/08-settings.xml"
check "settings lock now" "LOCK NOW" "$OUT/08-settings.xml"
check "settings sound switch" "SOUND: ON" "$OUT/08-settings.xml"
check "settings change code label" "CHANGE ENTRY CODE" "$OUT/08-settings.xml"
check "settings delete all" "DELETE ALL CHATS" "$OUT/08-settings.xml"
check "settings version" "ALIAS v1.1" "$OUT/08-settings.xml"
tap_desc_scroll "Current code field" 4 || true
sleep 1
adb shell input text "1234" || true
sleep 1
kb_hide
tap_desc_scroll "New code field" 4 || true
sleep 1
adb shell input text "5678" || true
sleep 1
kb_hide
tap_scroll "SAVE CODE" 4 || true
wait_dump 09-code "ENTRY CODE CHANGED" 5
shot 09-code 1
check "code changed banner" "ENTRY CODE CHANGED" "$OUT/09-code.xml"
scroll_top
tap_scroll "LOCK NOW" 5 || true
wait_dump 10-lock "ENTER ENTRY CODE" 6
dump_ui 10-lock
shot 10-lock 1
check "lock title" "TERMINAL LOCKED" "$OUT/10-lock.xml"
check "lock prompt" "ENTER ENTRY CODE" "$OUT/10-lock.xml"
tap_text "1" exact || true; sleep 1
tap_text "1" exact || true; sleep 1
tap_text "1" exact || true; sleep 1
tap_text "1" exact || true
sleep 1
dump_ui 11-lock-wrong
check "wrong code message" "WRONG CODE" "$OUT/11-lock-wrong.xml"
tap_text "5" exact || true; sleep 1
tap_text "6" exact || true; sleep 1
tap_text "7" exact || true; sleep 1
tap_text "8" exact || true
wait_dump 12-unlocked "SETTINGS" 8
dump_ui 12-unlocked
check "unlocked with new code" "USER: GAUNTLET QA" "$OUT/12-unlocked.xml"
tap_text "back" exact || true
wait_dump 12b-chats "ALIAS // GAUNTLET QA" 8
check "back to chat list" "ALIAS // GAUNTLET QA" "$OUT/12b-chats.xml"

# ---------- 7. auto-lock when leaving the app ----------
adb shell input keyevent 3 || true
sleep 2
adb shell am start -W -n "$PKG/.MainActivity" > "$OUT/relaunch.txt" 2>&1 || true
wait_dump 13-relocked "ENTER ENTRY CODE" 8
shot 13-relocked 1
check "auto-lock on leaving app" "TERMINAL LOCKED" "$OUT/13-relocked.xml"
tap_text "5" exact || true; sleep 1
tap_text "6" exact || true; sleep 1
tap_text "7" exact || true; sleep 1
tap_text "8" exact || true
wait_dump 13b-unlocked "ALIAS // GAUNTLET QA" 8

# ---------- 8. chat settings: profile, export, pin, delete chat ----------
tap_text "TEST" exact || true
wait_dump 14-test-chat "MENU" 10
tap_text "MENU" exact || true
wait_dump 14b-menu "CHAT SETTINGS" 5
dump_ui 14b-menu
check "chat settings title" "CHAT SETTINGS" "$OUT/14b-menu.xml"
check "menu profile button" "PROFILE" "$OUT/14b-menu.xml"
check "menu pin button" "PIN CHAT" "$OUT/14b-menu.xml"
check "menu export button" "EXPORT CHAT" "$OUT/14b-menu.xml"
tap_text "PROFILE" exact || true
wait_dump 14a-profile "TOTAL MESSAGES" 8
shot 14a-profile 1
dump_ui 14a-profile
check "profile title" "PROFILE" "$OUT/14a-profile.xml"
check "profile nickname" "TEST" "$OUT/14a-profile.xml"
check "profile stats" "TOTAL MESSAGES" "$OUT/14a-profile.xml"
check "profile replies stat" "REPLIES" "$OUT/14a-profile.xml"
tap_text "back" exact || true
wait_dump 14a2-chat "MENU" 8
tap_text "MENU" exact || true
wait_dump 14a3-menu "CHAT SETTINGS" 5
tap_text "EXPORT CHAT" exact || true
wait_dump 14a4-export "EXPORTED:" 6
dump_ui 14a4-export
check "export banner" "EXPORTED:" "$OUT/14a4-export.xml"
if adb shell run-as "$PKG" ls files 2>/dev/null | grep -q 'alias-'; then
  echo "export file written: YES" >> "$OUT/checks.txt"
else
  echo "export file written: NO" >> "$OUT/checks.txt"
fi
tap_text "MENU" exact || true
wait_dump 14b2-menu "CHAT SETTINGS" 5
tap_text "PIN CHAT" exact || true
sleep 1
dump_ui 14b3-pinned-chat
check "pin banner" "CHAT PINNED" "$OUT/14b3-pinned-chat.xml"
tap_text "back" exact || true
wait_dump 14b4-list "PALLY" 10
dump_ui 14b4-list
PINCOUNT=$(grep -o 'PINNED' "$OUT/14b4-list.xml" 2>/dev/null | wc -l | tr -d ' ')
if [ "${PINCOUNT:-0}" -ge 2 ]; then
  echo "pinned tag on test thread: YES" >> "$OUT/checks.txt"
else
  echo "pinned tag on test thread: NO" >> "$OUT/checks.txt"
fi
tap_text "TEST" exact || true
wait_dump 14c-test-chat "MENU" 10
tap_text "MENU" exact || true
wait_dump 14c-menu2 "CHAT SETTINGS" 5
tap_text "DELETE CHAT" exact || true
wait_dump 14c-confirm "DELETE THIS CHAT?" 5
tap_text "DELETE" exact || true
wait_dump 15-after-delete "PALLY" 10
dump_ui 15-after-delete
check_not "chat deleted from list" "CHOOSE A MODE" "$OUT/15-after-delete.xml"
check "pally still pinned after delete" "PALLY" "$OUT/15-after-delete.xml"

# ---------- 9. pally chat ----------
tap_text "PALLY" exact || true
wait_dump 16-pally "PALLY" 8
shot 16-pally 1
dump_ui 16-pally
check "pally chat header" "PALLY" "$OUT/16-pally.xml"
check "pally chat menu" "MENU" "$OUT/16-pally.xml"
check "pally quick actions" "ASK SOMEONE" "$OUT/16-pally.xml"
check "pally quick actions switch" "SWITCH PERSON" "$OUT/16-pally.xml"
check "pally quick actions send" "SEND MESSAGE" "$OUT/16-pally.xml"
check "pally hourly note" "PALLY CHECKS AT THE TOP OF THE HOUR" "$OUT/16-pally.xml"
tap_text "back" exact || true
wait_dump 16b-list "PALLY" 8

# ---------- 10. delete all chats ----------
tap_text "SETTINGS" exact || true
wait_dump 17-settings "DELETE ALL CHATS" 8
tap_scroll "DELETE ALL CHATS" 4 || true
wait_dump 17b-confirm "DELETE ALL CHATS?" 5
tap_text "DELETE" exact || true
wait_dump 17c-wiped "ALL CHATS DELETED" 8
shot 17c-wiped 1
check "all chats wiped banner" "ALL CHATS DELETED" "$OUT/17c-wiped.xml"
tap_text "back" exact || true
wait_dump 18-final-list "PALLY" 10
dump_ui 18-final-list
shot 18-final-list 1
check "pally survives wipe" "PALLY" "$OUT/18-final-list.xml"
check_not "test chat gone after wipe" "CHOOSE A MODE" "$OUT/18-final-list.xml"
tap_desc_scroll "Chat search field" 3 || true
sleep 1
adb shell input text "zzz" || true
sleep 1
kb_hide
sleep 1
dump_ui 18b-search
check "chat search no matches" "NO MATCHES" "$OUT/18b-search.xml"

# ---------- 11. crash and alive ----------
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" 2>/dev/null; then
  echo "crash: YES" >> "$OUT/checks.txt"
  grep -A 12 "FATAL EXCEPTION" "$OUT/logcat.txt" > "$OUT/crash.txt" || true
else
  echo "crash: NO" >> "$OUT/checks.txt"
  : > "$OUT/crash.txt"
fi
PID=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')
if [ -n "$PID" ]; then
  echo "app alive: YES" >> "$OUT/checks.txt"
else
  echo "app alive: NO" >> "$OUT/checks.txt"
fi
echo "done"
