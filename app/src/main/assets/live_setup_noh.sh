#!/system/bin/sh
# NOP-AN00 live Magisk setup for the packaged GhostLock chain.
# Existing /data/adb content is preserved. Existing module/stage scripts are
# intentionally not executed because they may reload the shallow SELinux clone.
set -eu

die() {
  echo "[-] $*" >&2
  exit 1
}

mode=${1:-all}
case "$mode" in
  all|prepare-only|activate|allow-shell|status) ;;
  *) die "usage: $0 [prepare-only|activate|allow-shell|status|all]" ;;
esac

MODEL=NOH-AN00
BUILD=104.2.0.196C00
CONFIG_SHA=6903ecdbaae2dfcb525ca1158313c0e8c55589420389f4b897349975a51bf0f5
APK_SHA=e0d32d2123532860f97123d927b1bb86c4e08e6fd8a48bfc6b5bee0afae9ebd5
BUSYBOX_SHA=4d60ab3f5a59ebb2ca863f2f514e6924401b581e9b64f602665c008177626651
MOUNT_HELPER_SHA=e250938301697387b75a57d2ff3d1ba75bb114e867ab37a7572a6f45e07944f9
MAGISK_SHA=2d8419018dda41f7d9aca94c0ca8f926f3b8447ca5cf7fb71faeb8d05e29694e

MAGISKTMP=/debug_ramdisk
MAGISKBIN=/data/adb/magisk
STAGE=/data/local/tmp/magisk-live-stage-nop
APK=/data/local/tmp/magisk.apk
MARKER="$MAGISKTMP/.magisk/nop-live-setup"
ACTIVE_MARKER="$MAGISKTMP/.magisk/nop-live-active"
SKIPPED_MARKER="$MAGISKTMP/.magisk/nop-live-stages-skipped"
BOOT_MARKER="$MAGISKTMP/.magisk/nop-live-boot-id"
export MAGISKTMP

sha256_file() {
  sha256sum "$1" 2>/dev/null | cut -d ' ' -f 1
}

check_target() {
  [ "$(id -u)" = 0 ] || die 'root required'
  [ "$(getprop ro.product.model)" = "$MODEL" ] || die "$MODEL required"
  [ "$(uname -r)" = 5.10.43 ] || die 'kernel 5.10.43 required'
  [ "$(getprop ro.build.version.incremental)" = "$BUILD" ] || die 'unsupported build'
  [ "$(sha256_file /proc/config.gz)" = "$CONFIG_SHA" ] || die 'kernel config mismatch'
  [ -d "$MAGISKTMP" ] || die "$MAGISKTMP missing"
  [ ! -e /sbin ] || die 'unexpected /sbin layout'
}

check_current_boot() {
  [ -f "$BOOT_MARKER" ] || die 'NOP live boot marker missing'
  [ "$(cat "$BOOT_MARKER")" = "$(cat /proc/sys/kernel/random/boot_id)" ] || die 'stale Magisk state from another boot'
}

has_existing_stage_files() {
  for dir in /data/adb/modules /data/adb/post-fs-data.d /data/adb/service.d; do
    if [ -d "$dir" ] && [ -n "$(find "$dir" -type f -print -quit 2>/dev/null)" ]; then
      return 0
    fi
  done
  return 1
}

prepare() {
  check_target
  [ -f "$APK" ] || die "$APK missing"
  [ "$(sha256_file "$APK")" = "$APK_SHA" ] || die 'Magisk APK hash mismatch'
  [ "$(sha256_file /data/local/tmp/busybox)" = "$BUSYBOX_SHA" ] || die 'busybox hash mismatch'
  [ "$(sha256_file /data/local/tmp/magisk-mount-private)" = "$MOUNT_HELPER_SHA" ] || die 'mount helper hash mismatch'

  if grep -q ' /debug_ramdisk ' /proc/mounts; then
    if [ -f "$MARKER" ] && [ -f "$BOOT_MARKER" ] &&
       [ "$(cat "$BOOT_MARKER")" = "$(cat /proc/sys/kernel/random/boot_id)" ] &&
       [ "$(sha256_file "$MAGISKTMP/magisk")" = "$MAGISK_SHA" ]; then
      "$MAGISKTMP/magisk" -v
      echo '[+] Magisk is already prepared for this boot'
      return
    fi
    die 'foreign /debug_ramdisk mount'
  fi

  mount -t tmpfs -o mode=0755 tmpfs "$MAGISKTMP" || die 'mount /debug_ramdisk failed'
  mkdir -p "$STAGE" "$MAGISKBIN" /data/adb/modules /data/adb/post-fs-data.d /data/adb/service.d
  unzip -p "$APK" lib/arm64-v8a/libmagisk.so > "$STAGE/magisk" || die 'extract magisk failed'
  unzip -p "$APK" lib/arm64-v8a/libmagiskpolicy.so > "$STAGE/magiskpolicy" || die 'extract magiskpolicy failed'
  unzip -p "$APK" lib/arm64-v8a/libmagiskinit.so > "$STAGE/magiskinit" || die 'extract magiskinit failed'
  unzip -p "$APK" lib/arm64-v8a/libmagiskboot.so > "$STAGE/magiskboot" || die 'extract magiskboot failed'
  unzip -p "$APK" assets/stub.apk > "$STAGE/stub.apk" || die 'extract stub failed'
  chmod 755 "$STAGE"/magisk "$STAGE"/magiskpolicy "$STAGE"/magiskinit "$STAGE"/magiskboot
  [ "$(sha256_file "$STAGE/magisk")" = "$MAGISK_SHA" ] || die 'extracted magisk hash mismatch'

  for file in magisk magiskpolicy stub.apk; do
    cp -f "$STAGE/$file" "$MAGISKTMP/$file" || die "copy $file to tmpfs failed"
    cp -f "$STAGE/$file" "$MAGISKBIN/$file" || die "copy $file to data failed"
  done
  for file in magiskinit magiskboot; do
    cp -f "$STAGE/$file" "$MAGISKBIN/$file" || die "copy $file failed"
  done
  cp -f /data/local/tmp/busybox "$MAGISKBIN/busybox" || die 'copy busybox failed'
  chmod 755 "$MAGISKTMP/magisk" "$MAGISKTMP/magiskpolicy" "$MAGISKBIN"/*
  unzip -oj "$APK" 'assets/*.sh' -d "$MAGISKBIN" >/dev/null || die 'extract scripts failed'

  ln -sf magisk "$MAGISKTMP/su"
  ln -sf magisk "$MAGISKTMP/resetprop"
  ln -sf magiskpolicy "$MAGISKTMP/supolicy"
  mkdir -p "$MAGISKTMP/.magisk/device" "$MAGISKTMP/.magisk/worker"
  mount -t tmpfs -o mode=0755 tmpfs "$MAGISKTMP/.magisk/worker" || die 'mount worker failed'
  /data/local/tmp/magisk-mount-private || die 'private worker mount failed'
  touch "$MAGISKTMP/.magisk/config" "$MARKER"
  cat /proc/sys/kernel/random/boot_id > "$BOOT_MARKER"

  # Never call setenforce, magiskpolicy --live, or global init stop/start.
  MAKEDEV=1 "$MAGISKTMP/magisk" --preinit-device >/dev/null 2>&1 || true
  # 12-07: App 已安装 30.7 时跳过 pm install（避免系统安装确认弹窗；拒绝后不再中断流程）
  if dumpsys package com.topjohnwu.magisk 2>/dev/null | grep -q 'versionCode=30700 '; then
    echo '[+] Magisk App 30.7 already installed; skip APK install'
  else
    install_result=$(pm install -r -g "$APK" 2>&1) || install_result="FAILED"
    case "$install_result" in
      *Success*) ;;
      *) echo "[!] APK install skipped/failed: $install_result" >&2 ;;
    esac
  fi
  if ! timeout 15 "$MAGISKTMP/magisk" --daemon; then
    echo '[!] magisk daemon startup failed; keeping root only (no reboot needed)' >&2
    return 0
  fi
  "$MAGISKTMP/magisk" -v || { echo '[!] magisk version check failed; root kept' >&2; return 0; }
  echo '[+] NOP Magisk daemon prepared without SELinux policy reload'
}

activate() {
  check_target
  check_current_boot
  "$MAGISKTMP/magisk" -v || die 'magisk daemon is unavailable'
  if [ -f "$ACTIVE_MARKER" ]; then
    echo '[+] Magisk is already active for this boot'
    return
  fi

  if [ ! -f "$MAGISKTMP/stub.apk" ] &&
     grep -q ' /vendor/bin/magisk ' /proc/mounts; then
    touch "$ACTIVE_MARKER"
    echo '[+] Existing live Magisk activation recognized'
    return
  fi

  if has_existing_stage_files; then
    touch "$SKIPPED_MARKER" "$ACTIVE_MARKER"
    echo '[!] Existing /data/adb modules or scripts detected'
    echo '[!] Preserved them and skipped post-fs-data/service/boot-complete for this live boot'
    return
  fi

  [ -f "$MAGISKTMP/stub.apk" ] || die 'stub.apk missing; refusing daemon trust reset'
  "$MAGISKTMP/magisk" --post-fs-data || die 'post-fs-data failed'
  [ ! -e "$MAGISKTMP/stub.apk" ] || die 'Magisk did not preserve stub certificate'
  "$MAGISKTMP/magisk" --service || die 'service failed'
  "$MAGISKTMP/magisk" --boot-complete || die 'boot-complete failed'
  "$MAGISKTMP/magisk" -v || die 'magisk daemon exited during startup stages'
  touch "$ACTIVE_MARKER"
  echo '[+] NOP Magisk stages completed without live policy reload'
}

allow_shell() {
  check_target
  check_current_boot
  "$MAGISKTMP/magisk" -v || die 'magisk daemon is unavailable'
  if ! dumpsys package io.github.huskydg.magisk >/dev/null 2>&1 &&
     ! dumpsys package com.topjohnwu.magisk 2>/dev/null | grep -q 'versionCode=30700 '; then
    die 'Magisk/DeltaMask Manager is not installed'
  fi
  "$MAGISKTMP/magisk" --sqlite 'insert or replace into policies(uid,policy,until,logging,notification) values(2000,2,0,1,1);' || die 'granting ADB shell failed'
  "$MAGISKTMP/magisk" --sqlite 'select uid,policy,until from policies where uid=2000;'
  echo '[+] MagiskSU allows ADB shell (UID 2000)'
}

status() {
  check_target
  check_current_boot
  "$MAGISKTMP/magisk" -v
  "$MAGISKTMP/magisk" -V
  dumpsys package com.topjohnwu.magisk 2>/dev/null | grep -m1 'versionCode=' || true
  "$MAGISKTMP/magisk" --sqlite 'select uid,policy,until from policies where uid=2000;' || true
  [ ! -f "$SKIPPED_MARKER" ] || echo '[!] Existing module/stage scripts were preserved and skipped'
  echo "[+] boot_id=$(cat "$BOOT_MARKER")"
}

case "$mode" in
  prepare-only) prepare ;;
  activate) activate ;;
  allow-shell) allow_shell ;;
  status) status ;;
  all)
    prepare
    if "$MAGISKTMP/magisk" -v >/dev/null 2>&1; then
      activate; allow_shell
    else
      echo '[!] Magisk 未就绪：本次仅保留 root（/data/local/tmp/su）' >&2
    fi
    ;;
esac
