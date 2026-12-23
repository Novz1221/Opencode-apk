#!/system/bin/sh
# OpenCode APK — setup lewat Brevent (Android 12+)
# Satu perintah per baris; variabel P dipakai agar string Accessibility tidak terpotong.
P=com.novz1221.opencodeapk

echo "[1/4] Izin runtime & appops..."
pm grant "$P" android.permission.RECORD_AUDIO
pm grant "$P" android.permission.CAMERA
appops set "$P" MANAGE_EXTERNAL_STORAGE allow
appops set "$P" SYSTEM_ALERT_WINDOW allow
appops set "$P" REQUEST_INSTALL_PACKAGES allow
appops set "$P" GET_USAGE_STATS allow

echo "[2/4] Accessibility (gestur & baca layar)..."
settings put secure enabled_accessibility_services "$P/$P.OpenCodeAccessibilityService"
settings put secure accessibility_enabled 1

echo "[3/4] Shizuku start (bila script tersedia)..."
SH=/sdcard/Android/data/moe.shizuku.privileged.api/start.sh
if [ -f "$SH" ]; then
  sh "$SH"
else
  echo "start.sh belum ada — buka aplikasi Shizuku sekali lalu jalankan script ini lagi"
fi

echo "[4/4] Status:"
getprop ro.build.version.release
settings get secure enabled_accessibility_services
appops get "$P" MANAGE_EXTERNAL_STORAGE
appops get "$P" SYSTEM_ALERT_WINDOW
dumpsys package "$P" | grep RECORD_AUDIO
