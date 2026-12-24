#!/bin/zsh
# Development helpers for the running emulator. Usage: tools/dev.sh run|lab|shot NAME|log PATTERN|uitest [CLASS[#TEST]]|wait PATTERN [SECONDS]|tap X Y|tapt TEXT [N]|text T|back
A="$HOME/Library/Android/sdk/platform-tools/adb"; D=${DK_DEVICE:-emulator-5580}; P=com.deutschklinik.app
S=${DK_SHOTS:-/private/tmp/claude-501/s/634173524170/scratchpad/shots}; mkdir -p $S
a() { $A -s $D "$@"; }
# Touches, keys and text only go to our own app: the emulator is the owner's and has other apps.
# (A drop-down of ours is called "Pop-Up Window"; the app behind it must then be ours.)
ours() { a shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" | awk -v p="$P" '/mCurrentFocus/{f=$0} /mFocusedApp/{g=$0} END{exit !(index(f,p) || (index(f,"Pop-Up Window") && index(g,p)))}' || { echo "STOP: $P is not in front, nothing sent"; exit 2; }; }
case $1 in tap|tapt|swipe|text|back|key) ours;; esac
case $1 in
  run|lab) a install -r ${0:A:h}/../app/build/outputs/apk/debug/app-debug.apk | tail -1; a logcat -c; a shell am force-stop $P
    if [[ $1 == run ]]; then a shell am start -W -n $P/.MainActivity | grep TotalTime; else a shell am start -n $P/.lab.LabActivity >/dev/null; fi;;
  uitest) a install -r ${0:A:h}/../app/build/outputs/apk/debug/app-debug.apk | tail -1; a install -r -t ${0:A:h}/../app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tail -1
    a shell rm -rf /sdcard/Android/data/$P/files/shots; a shell am instrument -w ${2:+-e class $P.$2} $P.test/androidx.test.runner.AndroidJUnitRunner | grep -vE '^\s+at (androidx|java|android|kotlin|org.junit|com.android)' | cut -c1-400 | head -${3:-60}
    rm -rf $S/ui; a pull /sdcard/Android/data/$P/files/shots $S/ui 2>/dev/null | tail -1;;
  shot) a exec-out screencap -p > $S/$2.png; echo $S/$2.png;;
  log) a logcat -d | grep -E "$2" | cut -c1-300 | tail -${3:-30};;
  wait) for i in {1..$(( ${3:-20} * 2 ))}; do a logcat -d | grep -qE "$2" && break; a logcat -d | grep -q "FATAL EXCEPTION" && break; sleep 0.5; done; a logcat -d | grep -E "$2|FATAL EXCEPTION|Caused by" | cut -c1-300 | tail -8;;
  tap) a shell input tap $2 $3;; swipe) a shell input swipe $2 $3 $4 $5 ${6:-250};; text) a shell input text "$2";; back) a shell input keyevent 4;; key) a shell input keyevent $2;;
  tapt) read X Y <<< "$($0 ui | grep -E -- "$2" | sed -n "${3:-1}p" | awk '{print $1,$2}')"; [[ -n $X ]] && a shell input tap $X $Y && echo "tap $2 at $X $Y" || { echo "not on screen: $2"; exit 1; };;
  link) a shell "am start -a android.intent.action.VIEW -d '$2' $P" >/dev/null;;
  ui) a exec-out uiautomator dump /dev/tty 2>/dev/null | python3 -I -c "
import re,sys
for m in re.finditer(r'<node [^>]*>',sys.stdin.read()):
    n=dict(re.findall(r'([\w-]+)=\"([^\"]*)\"',m.group(0))); t=n.get('text') or n.get('content-desc')
    if t: b=list(map(int,re.findall(r'\d+',n['bounds']))); print((b[0]+b[2])//2,(b[1]+b[3])//2,'*' if n.get('clickable')=='true' else ' ',t[:90])";;
esac
