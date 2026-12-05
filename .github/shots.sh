#!/usr/bin/env bash
# Ambil screenshot aplikasi di emulator. Dipanggil oleh workflow Screenshots.
set -x
PKG=id.lokal.videoplayer
mkdir -p shots

adb shell svc power stayon true
# Sembunyikan dialog "isn't responding" & petunjuk layar penuh bawaan emulator
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
sleep 40
adb shell input keyevent 82
adb shell settings put system screen_off_timeout 1800000

# Jam status bar dibuat tetap (mode demo)
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0806
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 91 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false

# Video contoh ke beberapa folder
adb shell mkdir -p /sdcard/Movies/Liburan /sdcard/Movies/Kantor /sdcard/DCIM/Camera
adb push samples/Liburan_Pantai_2026.mp4 /sdcard/Movies/Liburan/
adb push samples/Video_Keluarga.mp4 /sdcard/Movies/Liburan/
adb push samples/Rapat_Koordinasi_KEK.mp4 /sdcard/Movies/Kantor/
adb push samples/Story_Vertikal.mp4 /sdcard/DCIM/Camera/
for f in /sdcard/Movies/Liburan/Liburan_Pantai_2026.mp4 /sdcard/Movies/Liburan/Video_Keluarga.mp4 \
         /sdcard/Movies/Kantor/Rapat_Koordinasi_KEK.mp4 /sdcard/DCIM/Camera/Story_Vertikal.mp4; do
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$f"
done
sleep 8
adb shell content query --uri content://media/external/video/media --projection _id:_display_name

adb install -r -g app/build/outputs/apk/release/app-release.apk

shot() { sleep "$2"; adb exec-out screencap -p > "shots/$1.png"; }
start_main() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity "$@"; }

start_main;                      shot 1-videos 10
adb shell uiautomator dump /sdcard/ui1.xml >/dev/null; adb shell cat /sdcard/ui1.xml > shots/debug-ui-videos.txt
start_main --ei tab 1;           shot 2-folders 4
start_main --ei tab 2;           shot 3-playlists 4
start_main --ez me true;         shot 4-me 4

# Mode pilih (tombol pensil): ketuk via koordinat dari uiautomator
start_main; sleep 4
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
B=$(adb shell cat /sdcard/ui.xml | grep -o 'resource-id="'$PKG':id/btnEdit"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]')
if [ -n "$B" ]; then
  read X1 Y1 X2 Y2 <<<"$(echo "$B" | tr -c '0-9' ' ')"
  adb shell input tap $(( (X1+X2)/2 )) $(( (Y1+Y2)/2 ))
  sleep 2
  adb shell input tap 540 520
  shot 5-pilih 2
fi

# Tes swipe: jepret saat jari masih di tengah geseran (halaman harus terlihat ikut bergerak)
start_main; sleep 5
adb shell input swipe 900 1300 250 1310 3000 &
sleep 1.8; adb exec-out screencap -p > shots/7a-swipe-tengah.png
wait; sleep 1
adb shell input swipe 950 1300 100 1310 250
shot 7-swipe-ke-folders 2
adb shell input swipe 950 1300 100 1310 250
shot 7b-swipe-ke-playlists 2
adb shell input swipe 100 1300 950 1290 250
adb shell input swipe 100 1300 950 1290 250
shot 8-swipe-balik-ke-videos 2

# Pemutar
adb shell am force-stop $PKG
adb shell am start -W -a android.intent.action.VIEW -t video/mp4 \
  -d file:///sdcard/Movies/Liburan/Liburan_Pantai_2026.mp4 -n $PKG/.PlayerActivity
sleep 9
adb shell input tap 540 300   # tampilkan kontrol
shot 6-player 1

adb logcat -d | grep -iE "videoplayer|lokal|AndroidRuntime|FATAL" | tail -200 > shots/debug-logcat.txt || true
exit 0
