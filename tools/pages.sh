#!/bin/zsh
# Pictures of a page, screen by screen, side by side: tools/pages.sh OUT 'deutschklinik://g/5/grs-v' [SCREENS]
A="$HOME/Library/Android/sdk/platform-tools/adb -s ${DK_DEVICE:-emulator-5580}"; T=${0:A:h}; S=${DK_SHOTS:-/private/tmp/claude-501/s/634173524170/scratchpad/shots}; mkdir -p $S; N=${3:-5}; f=()
[[ -n $2 ]] && { $T/dev.sh link "$2" 2>/dev/null; sleep 3.5; }
for i in {1..$N}; do ${=A} exec-out screencap -p > $S/$1-$i.png; f+=$S/$1-$i.png; [[ $i == $N ]] || { $T/dev.sh swipe 360 1010 360 210 300 || exit 2; sleep .7; }; done
python3 -I $T/side.py $S/../$1.png $f
