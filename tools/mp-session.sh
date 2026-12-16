#!/usr/bin/env bash
set -u
H="${BL_HOST:-127.0.0.1:16384}"
C="${BL_CLIENT:-127.0.0.1:16416}"
adb connect "$H" >/dev/null
adb connect "$C" >/dev/null
launch() {
    local d=$1
    adb -s $d shell am force-stop com.bunnyloader
    adb -s $d logcat -c
    adb -s $d shell monkey -p com.bunnyloader -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
    for i in $(seq 1 40); do
        sleep 1
        adb -s $d logcat -d | grep -q "Displayed com.bunnyloader/dev.bunnyloader.LauncherActivity" && break
    done
    sleep 2
    adb -s $d shell input tap 800 805
}
launch $H
launch $C
sleep 38
adb -s $H shell input tap 808 410; sleep 3
adb -s $H shell input tap 997 327; sleep 3
adb -s $H shell input tap 932 210; sleep 3
adb -s $H shell input tap 996 398; sleep 3
adb -s $H shell input tap 1010 695
adb -s $C shell input tap 808 410; sleep 3
adb -s $C shell input tap 997 327
sleep 26
adb -s $H forward tcp:7777 tcp:7777 >/dev/null
adb -s $H shell input tap 194 500; sleep 2
for i in 1 2; do adb -s $H shell input tap 570 680; sleep 0.8; done
sleep 1.5
for i in 1 2; do adb -s $H shell input tap 570 680; sleep 0.8; done
adb -s $H shell input tap 866 250; sleep 0.8
adb -s $H shell input tap 144 164; sleep 1
adb -s $H shell input tap 1540 56
adb -s $C shell input tap 700 516; sleep 2
adb -s $C shell input tap 996 598
sleep 25
adb -s $C shell input tap 590 517
echo pronto
