#!/system/bin/sh
# Installed in /data/adb/service.d; run once after boot to verify module effectiveness.
export PATH=/system/bin:/system/xbin
MODDIR=/data/adb/modules/taplus_modules
[ -f "$MODDIR/module.prop" ] || exit 0
[ ! -e "$MODDIR/disable" ] || exit 0
[ ! -e "$MODDIR/remove" ] || exit 0
exec /system/bin/sh "$MODDIR/service.sh" --status
