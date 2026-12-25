# LinkGuard

[Download stable](https://github.com/zgat/LinkGuard/releases/latest) · [ColorOS optimizations](#coloros-optimizations) · [Other Android systems](#support-for-other-android-systems) · [All releases](https://github.com/zgat/LinkGuard/releases) · [Report an issue](https://github.com/zgat/LinkGuard/issues) · [简体中文](README.zh-CN.md)

LinkGuard lets you decide when one Android app can open another through a link or a direct launch. Ask every time, block by default, or set rules for specific apps. Rules, allowlists, and prompts stay on your device.

LinkGuard requires Android 13 or later on the primary profile. Standard mode uses [Shizuku](https://shizuku.rikka.app/guide/setup/) or [Shevery](https://github.com/HmnDev-Tech/Shevery) in ADB mode. Enhanced mode uses a separate root grant. Both use non-public Android interfaces, so compatibility varies by device. No extra module, default browser change or accessibility service is required.

## Installation and updates

### First launch

LinkGuard follows the Android language list by default. It supports English and Simplified Chinese and falls back to English. Choose **Settings → Language** to override the system or select **Follow system** to switch back.

1. Download [LinkGuard-1.1.1.apk](https://github.com/zgat/LinkGuard/releases/download/v1.1.1/LinkGuard-1.1.1.apk). Verify it against `SHA256SUMS` on the [1.1.1 release page](https://github.com/zgat/LinkGuard/releases/tag/v1.1.1) before installing.
2. For **standard mode**, leave **Enhanced mode (Root)** off. Start one ADB manager supporting Shizuku API 13 or later. Tap **Authorize Shizuku / Shevery** and then **Enable interception**. Use the ADB startup option even on a rooted device.
3. For **enhanced mode**, turn on **Enhanced mode (Root)** and tap **Authorize Root and enable**. Grant LinkGuard superuser access in [KernelSU](https://kernelsu.org/guide/app-profile.html) or your root manager. This grants broad privileges. No ADB connection is required. Switching modes pauses interception and keeps your rules. The switch alone never requests root.
4. Check for **Active**. With **Ask every time** selected, tap **Test Chrome blank page**. **Keep blocking** leaves you in LinkGuard. **Allow once** should open the blank page immediately if Chrome provides a matching entry.

After rebooting, restart the ADB service in standard mode or enable interception again in enhanced mode. The root service stops if the LinkGuard process exits. A denied root request leaves interception off. Switch back to standard mode if needed. Tap **Refresh** to check the current state. If another tool owns the launch controller, stop that tool before tapping **Reapply**.

### Check for updates

Install 1.1.1 (version code 13) over official versions 1.0.1 through 1.1.0 to keep your rules. This includes both 1.0.9 builds (version codes 10 and 11). Permissions are unchanged from 1.1.0. If you are upgrading from 1.0.5, standard mode now declares the Shizuku permission. Root access remains optional.

Version 1.1.1 fixes a cold start delay caused by repeated initialization of the authorization provider. Standard mode connects in the background, so the home screen may appear before interception is active. Enhanced mode skips this connection on startup.

Under **About and updates**, tap **Check for updates**. LinkGuard queries the [GitHub Releases API](https://docs.github.com/en/rest/releases/releases#get-the-latest-release) for the latest stable release, compares the three version components numerically, and checks for a matching APK. Tap **View new version** to open the release page. You control the download and installation.

The official application ID is `local.linkguard.app`. Install an update signed with the same certificate over the existing app to preserve rules. Open LinkGuard and tap **Refresh** to check for **Active**. A build signed with a different key cannot replace the official app. Use `apksigner verify --print-certs <apk>` to check the signing certificate.

```text
SHA-256  94594395a5015197e901a862a8422bccace9f3cced2cdeac0213ef4c04938e2a
```

## Rules and controls

### How LinkGuard decides

LinkGuard allows the launcher, exempt system components, actions within the same app, recognized notification taps and supported system shortcuts. For other managed launches, the first matching row wins.

| Priority | Setting | Behavior |
| --- | --- | --- |
| 1 | App rules | Ask every time, block, or always allow for the selected sources and destinations. |
| 2 | Source and destination allowlists | Allow a launch from a listed source or to a listed destination. You can edit each list separately. |
| 3 | Global default | Tap **Cross-app launches** to ask or block for the remaining links and direct app opens. |

App rules match in this order, regardless of when you saved them.

1. Specific source → specific destination
2. Specific source → all apps
3. All sources → specific destination
4. All sources → all apps

**All sources → all apps** takes priority over both allowlists. Use the global default if you want your allowlists to apply.

For example, to let your browser open other apps except a shopping app, add the browser to the source allowlist and block the browser → shopping app pair. To allow a specific sign-in flow, allow only the pair involved in that flow.

### Direct launches and notifications

- The global default covers links and requests that name a destination package or component without a URI or MIME type and use `MAIN`, `VIEW`, or no action. App rules also cover app-defined actions for such launches. To check these from Bilibili, choose **Bilibili → All apps → Ask every time**. A specific destination rule still takes priority.
- A single tap can issue several requests. While a prompt is open, LinkGuard blocks follow-up launches covered by the check without stacking prompts. After **Keep blocking**, a timeout or a direct block, it silently blocks matching linkless retries to the same destination for 3 seconds while the source stays in front. A fresh link can still prompt.
- **Settings → Allow system notification banners** is on by default. For example, if you tap a WeChat banner while watching a full-screen Bilibili video, LinkGuard allows the recognized banner launch. Links from Bilibili still follow your rules. Turn this off to apply ordinary rules to banners. The pull-down notification shade is unaffected.
- On supported systems, each shade opening or banner appearance allows at most one launch, including up to 350 ms after it closes. Without launch attribution, only a standard banner window qualifies, for at most 10 seconds. A background launch may use that opportunity. Custom banners and delayed launches may be missed.
- Tap **Refresh** to see separate counts for launches blocked without a link, launches allowed via the shade and launches allowed via banners. Counts describe requests, so one tap can count more than once.

### Select and edit apps

1. Tap **Add rule**, select one or more foreground apps, tap **Next**, and select the apps they can open. Search by app name or package name. Searches ignore case and accept multiple words separated by spaces. Changing the query keeps your selections.
2. To include future installations, choose **All sources** on the first screen, **All apps** on the second, or both. Each option replaces individual selections on that side.
3. For a fixed list, **Select all** and **Invert** affect only individual apps in the current results. Neither selects the dynamic option. Tap **Review** to check your choices.
4. Tap **Next**, review the scope, choose an action, and tap **Save**. Two sources and two destinations create up to four pairs in one group. LinkGuard skips pairs where an app opens itself. **Back to edit** lets you revise your choices. **Cancel** closes the picker without saving.
5. Tap a saved group to change its action, edit the apps, or confirm deletion. Adding a dynamic rule preserves more specific rules. At the same scope, new rules replace only overlapping pairs. You can save up to 256 groups. If you hit a size limit, LinkGuard asks you to narrow the selection and saves no partial changes.

To block one app from opening any other app, including future installations, select it as the source and choose **All apps → Next → Block → Save**. Existing lists created with **Select all** stay fixed after an upgrade. To convert one, tap the rule, choose **Edit apps**, keep the source, select **All apps** on the second screen, and save.

Both allowlists support search, bulk selection, and selection review. Uncheck an app and save to remove an exception. You can filter saved rules by source or destination name or package. All searches run locally.

### Prompts and pausing

Android requires an immediate decision. LinkGuard blocks the initial request and then displays a prompt. The **Keep blocking** button counts down from 10 seconds. Tap it to decline immediately. When the countdown ends, the prompt closes and the launch stays blocked.

**Allow once** tries to open a supported public link immediately. After approval, the regular app checks that the original destination and component still handle the link, then sends a new `VIEW` request there. It does not forward private extras, URI permissions or incoming flags. The privileged service never opens an external link.

A browser may need to pass the approved link to its own tab. Since 1.0.9, LinkGuard allows this internal handoff once without prompting again.

**In 1.1.0, Allow once includes one return.** Once LinkGuard lets the launch through, the destination app has 120 seconds to open the original app once without another prompt. For example, an authorization app can send a sign-in result back to the app where you started. LinkGuard lets Android deliver the original return request. This works for both direct launches and retries.

This applies to ordinary links too. LinkGuard checks the two apps and the direction of the launch. It cannot verify that a request is a sign-in result. If Android reports a different app as the source, the usual rules apply. A matching **Block** rule still takes priority. Returning, locking the screen, switching to a third app or receiving a new prompt ends the allowance. Returning does not grant another trip.

**Settings → Allow a retry within 10 seconds** is on by default in both modes. If nothing opens after you tap **Allow once**, repeat the action in the original app within 10 seconds. This window starts when you tap **Allow once** and applies only to the same destination app and entry point. A direct launch, an automatic retry and a manual retry all share one outbound approval. Switching foreground apps or locking the screen cancels an unused retry. With retries off, LinkGuard only tries to open the link directly. Launches it cannot recreate stay blocked.

Choose a scope under **Retry matching**.

- **Same domain (default)** works well for sign-in redirects and single-use QR codes. HTTP or HTTPS links must use the same scheme, exact host and effective port. Paths and parameters may change. A different subdomain prompts again. Other links must match exactly.
- **Same link** requires the entire link to match. A new sign-in code or QR link triggers another prompt.

WeChat mini programs, logins and payments may require the original caller or additional data. Android [removes private extras from the launch callback](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/wm/ActivityStarter.java#1330) in both modes. Different pages without a link can look identical to the controller. Root removes the ADB dependency and does not add access to those hidden parameters.

Before revoking access or uninstalling, tap **Pause interception** and wait for **Paused**. To revoke superuser access, use your root manager.

## ColorOS optimizations

Copy a link in WeChat, then tap **Open** on the ColorOS card to launch Chrome. LinkGuard checks for this system action even while WeChat remains in front. Tapping a link inside WeChat still follows your WeChat rules.

| Where you tap | What happens when LinkGuard recognizes the action |
| --- | --- |
| **Open** on the copied link card | Starting with 1.1.1, each card can allow one matching link launch for up to 10 seconds. LinkGuard does not read the clipboard. |
| Smart Sidebar, the panel that contains File Dock | Expand the sidebar and tap an app icon to open it directly. The edge handle alone grants no allowance. |
| Game Assistant | Expand the panel in a game and tap an app icon to skip the game’s launch rules. The floating handle alone grants no allowance. |
| Notification shade and full-screen banners | For example, tap a WeChat banner during full-screen playback in Bilibili to open WeChat. **Settings → Allow system notification banners** controls banners only. The notification shade and the three system tools above work independently of this switch. |

Both standard and enhanced modes support these checks. Tap **Refresh** to see separate counts for system tools, the notification shade and banners.

Smart Sidebar and Game Assistant each allow at most one icon launch per opening, including up to 350 ms after the panel closes. Without launch attribution, the copied link card must still be visible and there must be no pending prompt, one-time approval or recent refusal for that destination. A concurrent matching request could use the allowance. Ordinary rules apply if LinkGuard misses the system action, the launch arrives too late, or the app reports **Notification and system tool detection unavailable**.

### Tested on ColorOS 17

- On a OnePlus 15 running 1.1.1 in enhanced mode with Root, tapping **Open** on the system card after copying a link in WeChat opened Chrome without a second prompt.
- On a OnePlus Pad running 1.0.8 with Shizuku 13.5.4, Smart Sidebar opened Chrome and Game Assistant opened Bilibili. Both destinations were already running in the background.
- Across five cold starts per device with 1.1.1, the median time to the first frame was 122 ms on the OnePlus 15 (Root) and 181 ms on the OnePlus Pad (Shizuku 13.6.0). This measures the home screen and excludes the time to enable interception.

## Support for other Android systems

If your version of Android has similar system prompts, sidebars or gaming tools, you can [submit a pull request](https://github.com/zgat/LinkGuard/compare) or **provide a test device** to help add support. For a compatibility report, [open an issue](https://github.com/zgat/LinkGuard/issues/new) with the device model, OS version, LinkGuard version, authorization mode, what you tapped, what you expected to open and what actually happened.

If you can provide a device, just mention its availability in the issue. Keep debugging addresses, pairing codes, account details and sign-in links private.

## Compatibility and privacy

- On a OnePlus Pad running ColorOS 17, Shizuku 13.5.4 sometimes exited when a new process started. Interception stops if the authorization service exits. For this issue, use [Shizuku 13.6.0](https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0) or [Shevery](https://github.com/HmnDev-Tech/shevery/releases). Restart the service, return to LinkGuard and tap **Refresh** to check for **Active**.
- The rules UI and interception service in 1.0.2 were tested on the primary profile of a OnePlus 15 running ColorOS 17 and Shevery 15.0.r1152. Meeting the Android version requirement alone does not guarantee compatibility.
- The [Android launch callback](https://android.googlesource.com/platform/frameworks/base/+/793b7f8/core/java/android/app/IActivityController.aidl) provides the destination package and a limited request. LinkGuard infers the source from the foreground app. Split screen, background launches and fast switches can cause mistakes. Navigation within a page, standard file sharing, calls and texts are outside these checks. A mini program or SDK that opens content without an observable activity launch may bypass interception.
- The service checks window ownership, type and input flags on the main display. For compact banners, it also checks the position and size of the interactive region and requires the Binder work source UID to match System UI. For ColorOS panels, it verifies that the system app has a unique UID and checks the size of the interactive region. For copied links, it also checks the System UI card tag and the identity of the system link service. These signals cannot prove that a tap occurred. LinkGuard reads no clipboard contents, notification text or touch events and requires no notification access.
- Android has one system-wide launch controller. LinkGuard checks availability before starting and releases the controller only if it still owns it. Avoid running other launch monitors at the same time.
- Rules live in private app storage. Interception and allowlist checks run locally. The service temporarily holds links and launch parameters in memory for one-time allowances. It keeps no browsing history. Counters cover only the current service session.
- LinkGuard declares Shizuku, Shevery and internet permissions. Root is requested separately through `su` only when you explicitly enable the root service. Only a manual update check sends an anonymous HTTPS request to `api.github.com/repos/zgat/LinkGuard/releases/latest`. GitHub sees your IP address and the fixed `LinkGuard-Android` user agent. The request omits device IDs, installed version, app list, rules, links, and counters. Android handles opening the release page when you choose to view it.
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
- `api_source.py` verifies and caches the [Shevery API client](https://github.com/HmnDev-Tech/Shevery-API/tree/f70b3ff0a7e83b98fb10578a1dc7f50121a4ff07) and [libsu 6.0.0](https://github.com/topjohnwu/libsu/tree/8c3e80ffe466b89ff875471e542d77e6a1b480c5) sources in `.deps/`. You may point `SHEVERY_API` at a matching checkout. The build compiles the root service launcher from the verified sources and skips upstream Gradle scripts.
- Test APKs in `build/test/` use a temporary signature. Run `python3 -B tools/build.py` for a release build. The APK, checksums, and build manifest go to `dist/`. To use your own signing key, set `LG_KEYSTORE` and `LG_SIGNING_PASS` and use the alias `linkguard`. On macOS, `--init-signing` creates an encrypted keystore and stores its password in the login Keychain. Keep signing material out of version control.

## License

Copyright © 2026 zgat. The [LinkGuard license](LICENSE) permits noncommercial use, modification and distribution of the original code and documentation. **Commercial use requires prior written permission.** The No Claude clause excludes Anthropic, its affiliates and parties acting on their behalf. Independent users may choose their own tools for permitted uses.

When sharing a build, include the license, identify changes and provide its corresponding source and build scripts under the same terms. Earlier GPL-3.0-only versions keep their original license.

Open **About and updates → Licenses** to read the terms offline. The APK also includes the [Shevery API MIT license](third_party/Shevery-API-LICENSE.txt) and the [libsu Apache License 2.0](third_party/libsu-LICENSE.txt). The compile-time declarations in `stubs/` are excluded from the runtime code.
