# 华子提权 · Mate 40 Pro 临时 ROOT 控制端

> 面向 **华为 Mate 40 Pro 5G（NOH-AN01 / HarmonyOS 4.2.0.196 / 内核 5.10.43 aarch64）** 的临时 root 控制端 App。
> 仅用于**自有设备上的安全研究**，不含任何由本项目编写的漏洞利用代码。

## 这是什么

一个原生 Android 控制端（包名 `com.tas.rootcheck`，版本 `2.0-noh`）。它通过 [Shizuku](https://github.com/RikkaApps/Shizuku) 以 shell（uid=2000）身份执行操作，把 `assets/` 中自带的现成材料释放到 `/data/local/tmp` 后按流程调用，并实时回显命令输出。

核心 exploit 二进制（`nop43499-*`）、`su`、Magisk、KASLR 计算工具 `nohslide`、部署脚本 `live_setup_noh.sh` **均来自外部素材包，本项目原样打包，未改写其漏洞利用逻辑**。本项目只做两件事：

1. 控制端 UI（授权、按钮、日志回显）；
2. 设备侧流程编排 `onestep-noh.sh`（把 adb 侧流程改成设备 shell，用 `nohslide` 替代 python3 计算 KASLR，exploit 调用参数保持原样）。

## 功能按钮

| 按钮 | 行为 |
| --- | --- |
| ① 释放素材 | 将 assets 中 11 个文件写入 `/data/local/tmp` 并赋可执行权限 |
| ② 环境检测 | 读取 uid / SELinux 状态 / 机型 / 内核 / 素材完整性 / 现有 root |
| 安装 Magisk (live) | 调用 `live_setup_noh.sh all` |
| 一键ROOT | 执行 `onestep-noh.sh`：KASLR slide → 身份校验 → fops 重试 → stock-finish → su → Magisk |
| 软重启 zygote | `stop; start` 并回显状态 |

## 临时 ROOT 原理（简述）

1. **内核入口**：利用 misc 设备 `file_operations` 的 UAF 竞态（CVE-2026-43499），通过堆布局抢占释放区域、植入伪造 fops，获得任意内核地址读写原语。
2. **提权 + 绕过**：改写当前进程 `cred` 拿到 uid=0；同时伪造 SELinux `policydb`，将 `selinux_state.policy` 指向"放行一切"的策略，以绕过 MAC 限制——Android/HarmonyOS 在 Enforcing 下仅有 uid=0 仍会被拦截。
3. **稳定性核心**：伪造策略必须放在**利用程序自己持有、内核永不写入**的页（通过 skb fragment + keeper 进程 pin 住）。放在内核 `.bss` 临时页会在约 310 秒后被内核覆写，触发 `panic_on_oops` 崩溃；单纯把 `panic_on_oops` 置 0 则会导致锁死。
4. **临时性本质**：所有改动位于 tmpfs（`/debug_ramdisk`）与内核态，不写 boot/system、不解锁 bootloader，因此**整机重启即失效**；`stop; start` 软重启则保留。
5. **框架选型**：LSPosed 1.9.2 依赖 `system_server` 的 application binder，HarmonyOS 不提供；改用独立 daemon 架构的 Vector 2.2。

## 目录结构

```
.
├── app/
│   ├── build.gradle
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/tas/rootcheck/{MainActivity,Cmd}.java
│       ├── res/                      # 主题与图标
│       └── assets/                   # 外部素材包原始文件（原样打包）
├── releases/
│   └── huazi-root-NOH-v2.0.apk      # 已签名可安装成品
├── build.gradle / settings.gradle / gradle.properties
└── README.md
```

## 构建

环境：JDK 17、Gradle 8.9、Android SDK Platform 34 / Build Tools 34.0.0。

```bash
# 1. 配置 SDK 路径
echo "sdk.dir=/path/to/android-sdk" > local.properties

# 2. 构建未签名包
gradle assembleRelease

# 3. 生成keystore并签名（v1+v2+v3）
keytool -genkeypair -v -keystore huazi.jks -alias huazi \
  -keyalg RSA -keysize 2048 -validity 10000
apksigner sign --ks huazi.jks --ks-key-alias huazi \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out releases/app-release.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
```

> 出于安全考虑，本仓库**不包含签名私钥**。如需对同名应用进行覆盖升级，请使用你自己保管、且与原包一致的 keystore。

## 使用前提

1. 设备为上述型号/固件组合；其他机型需重新适配结构体偏移、`selinux_state` 布局与 ART 实现。
2. 设备已安装并启动 Shizuku，并在 App 内完成授权。
3. 先点「① 释放素材」，再执行后续操作。

## 免责声明

本项目仅用于安全研究与学习，作者不对任何设备损坏、数据丢失或违反厂商条款的行为负责。请勿在未经授权的设备上使用。你应当仅在你拥有合法权利的设备上进行测试，并遵守所在地区的法律法规。
