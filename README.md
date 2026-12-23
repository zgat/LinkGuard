# LinkGuard

[Download latest](https://github.com/zgat/LinkGuard/releases/latest) · [All releases](https://github.com/zgat/LinkGuard/releases) · [Report an issue](https://github.com/zgat/LinkGuard/issues) · [简体中文](README.zh-CN.md)

LinkGuard lets you decide when a link in a browser or app can open another Android app. Ask every time, block links by default, or set rules for specific apps. Rules, allowlists, and prompts stay on your device.

LinkGuard requires Android 13 or later and [Shevery](https://github.com/HmnDev-Tech/Shevery) running in ADB mode. It uses non-public Android interfaces, so compatibility varies by device and system version. You can keep your default browser. No extra module, device owner privileges, or accessibility service is required.

## Installation and updates

### First launch

The app uses Chinese labels. The steps below include the text to look for on screen.

1. Download `LinkGuard-<version>.apk` from [GitHub Releases](https://github.com/zgat/LinkGuard/releases/latest). Use the accompanying `SHA256SUMS` file to verify the download.
2. Start the ADB service in Shevery. Open LinkGuard and tap **Authorize Shevery** (授权 Shevery). This grants elevated access that may exceed the capabilities LinkGuard uses.
3. Tap **Enable interception** (开启拦截) and check that **Active** (正在拦截) appears. New installations default to **Ask every time** (每次询问).
4. Tap **Test Chrome blank page** (测试 Chrome 空白页). **Keep blocking** (保持拦截) leaves you in LinkGuard. To test **Allow once** (允许一次), tap the same test button again within 15 seconds.

After a reboot, reconnect Shevery’s ADB service, open LinkGuard, and tap **Refresh** (刷新). Interception can stop if the service stops, access is revoked, Android terminates the process, or another tool takes over the launch controller. If it stays off, check for competing tools and tap **Reapply** (重新应用).

### Check for updates

Under **About and updates** (关于与更新), tap **Check for updates** (检查更新). LinkGuard queries the [GitHub Releases API](https://docs.github.com/en/rest/releases/releases#get-the-latest-release) for the latest stable release, compares the three version components numerically, and checks for a matching APK. Tap **View new version** (查看新版) to open the release page. You control the download and installation.

The official application ID is `local.linkguard.app`. Versions 1.0.1, 1.0.2, and 1.0.3 signed with the same certificate can be updated in place while keeping your rules. A build signed with a different key cannot replace the official app. Use the Android SDK command `apksigner verify --print-certs <apk>` to check the signing certificate.

```text
SHA-256  94594395a5015197e901a862a8422bccace9f3cced2cdeac0213ef4c04938e2a
```

## Rules and controls

### How LinkGuard decides

LinkGuard allows the launcher, exempt system components, and links within the same app. For other recognized cross-app links, the first matching row wins.

| Priority | Setting | Behavior |
| --- | --- | --- |
| 1 | App rules (指定应用规则) | Ask every time (每次询问), block (直接拦截), or always allow (始终放行) for the selected sources and destinations. |
| 2 | Source and destination allowlists | Allow a link if it starts in a listed source or opens a listed destination. You can edit each list separately. |
| 3 | Global default (全局默认) | Tap **Cross-app links** (跨应用链接) to ask or block for all remaining links. |

App rules match in this order, regardless of when you saved them.

1. Specific source → specific destination
2. Specific source → all apps
3. All sources → specific destination
4. All sources → all apps

**All sources → all apps** takes priority over both allowlists. Use the global default if you want your allowlists to apply.

For example, to let your browser open other apps except a shopping app, add the browser to the source allowlist and block the browser → shopping app pair. To allow a specific sign-in flow, allow only the pair involved in that flow.

### Select and edit apps

1. Tap **Add rule** (添加规则), select one or more foreground apps, tap **Next** (下一步), and select the apps they can open. Search by app name or package name. Searches ignore case and accept multiple words separated by spaces. Changing the query keeps your selections.
2. To include future installations, choose **All sources** (所有来源) on the first screen, **All apps** (所有应用) on the second, or both. Each option replaces individual selections on that side.
3. For a fixed list, **Select all** (全选) and **Invert selection** (反选) affect only individual apps in the current results. Neither selects the dynamic option. Tap **Review selection** (查看已选) to check your choices.
4. Tap **Next**, review the scope, choose an action, and tap **Save** (保存). Two sources and two destinations create up to four pairs in one group. LinkGuard skips pairs where an app opens itself. **Back to edit** (返回调整) lets you revise your choices. **Cancel** (取消) closes the picker without saving.
5. Tap a saved group to change its action, edit the apps, or confirm deletion. Adding a dynamic rule preserves more specific rules. At the same scope, new rules replace only overlapping pairs. You can save up to 256 groups. If you hit a size limit, LinkGuard asks you to narrow the selection and saves no partial changes.

To block one app from opening any other app, including future installations, select it as the source and choose **All apps → Next → Block → Save**. Existing lists created with **Select all** stay fixed after an upgrade. To convert one, tap the rule, choose **Edit apps** (调整应用), keep the source, select **All apps** on the second screen, and save.

Both allowlists support search, bulk selection, and selection review. Uncheck an app and save to remove an exception. You can filter saved rules by source or destination name or package. All searches run locally.

### Prompts and pausing

Android requires an immediate decision. LinkGuard blocks the initial request and then displays a prompt. The request stays blocked if you do nothing for 20 seconds.

**Allow once** applies to the next matching request with the same foreground app, destination, link, and launch parameters. An automatic retry can use the allowance. It expires after 15 seconds, when the foreground app changes, or when the screen locks. If a page generates a different link each time, consider a specific app rule. LinkGuard never replays external links as the ADB user.

Before revoking Shevery access or uninstalling, tap **Pause interception** (暂停拦截) and wait for **Paused** (已暂停).

## Compatibility and privacy

- The rules UI and interception service in 1.0.2 were tested on the primary profile of a OnePlus 15 running ColorOS 17 and Shevery 15.0.r1152. Meeting the Android version requirement alone does not guarantee compatibility.
- The [Android launch callback](https://android.googlesource.com/platform/frameworks/base/+/793b7f8/core/java/android/app/IActivityController.aidl) provides the destination package and a limited launch request. LinkGuard infers the source from the foreground app. Split screen, background launches, notifications, launcher transitions, and rapid redirects can lead to missed or misattributed requests. Direct launches without a recognizable link, navigation within a page, file sharing, calls, and texts are outside the default checks.
- Android has one system-wide launch controller. LinkGuard checks availability before starting and releases the controller only if it still owns it. Avoid running other launch monitors at the same time.
- Rules live in private app storage. Interception and allowlist checks run locally. The service temporarily holds links and launch parameters in memory for one-time allowances. It keeps no browsing history. Counters cover only the current service session.
- LinkGuard requests Shevery API access and internet access. Only a manual update check sends an anonymous HTTPS request to `api.github.com/repos/zgat/LinkGuard/releases/latest`. GitHub sees your IP address and the fixed `LinkGuard-Android` user agent. The request omits device IDs, installed version, app list, rules, links, and counters. Android handles opening the release page when you choose to view it.
- Blocking links may interrupt payments, sign-in, navigation, or sharing. LinkGuard leaves browser settings and Android link associations unchanged.

## Build from source

On macOS or Linux, install Python 3.10 or later, Git, JDK 21, Android SDK Platform 36, and Build Tools 37.0.0. Set `JAVA_HOME` and `ANDROID_HOME` to the installation directories and put `java`, `javac`, and `git` on your PATH.

```sh
git clone https://github.com/zgat/LinkGuard.git
cd LinkGuard
python3 -B tools/build.py --tests
python3 -B tools/api_source.py
python3 -B tools/test_updates.py --prepare
python3 -B tools/build.py --test-apk
```

- Rule tests need only Python and the JDK. For update tests, `--prepare` uses curl to download and verify a host-only Android JSON library. Run `python3 -B tools/test_updates.py` offline afterward. Add `--live` to query GitHub.
- `api_source.py` extracts the client code and license from a [pinned Shevery API revision](https://github.com/HmnDev-Tech/Shevery-API/tree/f70b3ff0a7e83b98fb10578a1dc7f50121a4ff07), verifies the digest, and caches the files in `.deps/`. Alternatively, set `SHEVERY_API` to a checkout of that revision. The build skips upstream Gradle scripts.
- Test APKs in `build/test/` use a temporary signature. Run `python3 -B tools/build.py` for a release build. The APK, checksums, and build manifest go to `dist/`. To use your own signing key, set `LG_KEYSTORE` and `LG_SIGNING_PASS` and use the alias `linkguard`. On macOS, `--init-signing` creates an encrypted keystore and stores its password in the login Keychain. Keep signing material out of version control.

## License

Copyright © 2026 zgat. LinkGuard is licensed under the [GNU General Public License, version 3 only](LICENSE) (`GPL-3.0-only`). Read it offline under **About and updates → Open-source license** (关于与更新 → 开源许可). The [Shevery API](https://github.com/HmnDev-Tech/Shevery-API) uses the [MIT License](third_party/Shevery-API-LICENSE.txt). The APK includes both licenses. The compile-time declarations in `stubs/` are excluded from the runtime code.
