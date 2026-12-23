# 1 跳转管家 LinkGuard

[下载最新版](https://github.com/zgat/LinkGuard/releases/latest) · [查看发布记录](https://github.com/zgat/LinkGuard/releases) · [反馈问题](https://github.com/zgat/LinkGuard/issues)

跳转管家让你决定浏览器或应用里的链接能否打开另一个应用。可以全局询问、直接拦截，也可以按来源和目标单独设置。规则、白名单和确认窗口都由本机应用管理。

安装需要 Android 13 及以上版本，拦截依赖 [Shevery](https://github.com/HmnDev-Tech/Shevery) 的 ADB 模式。应用使用 Android 非公开接口，实际兼容性取决于系统版本和厂商实现。无需安装额外模块、更换默认浏览器、授予设备所有者或开启无障碍服务。

## 1.1 安装、启用与更新

### 1.1.1 第一次使用

1. 在 [GitHub Releases](https://github.com/zgat/LinkGuard/releases/latest) 下载 `LinkGuard-版本号.apk`。同一发布页的 `SHA256SUMS` 可用于校验文件。
2. 在 Shevery 中启动 ADB 服务。打开跳转管家，点「授权 Shevery」。这是高权限授权，管理器授予的能力可能超出用户服务的使用范围。
3. 点「开启拦截」，确认显示「正在拦截」。初次安装的全局默认为「每次询问」。
4. 点「测试 Chrome 空白页」验证拦截。选择「保持拦截」会停留在原应用。选择「允许一次」后，在 15 秒内再点一次同一按钮即可测试放行。

重启后先让 Shevery 的 ADB 服务连接，再打开跳转管家，点「刷新」检查状态。停止服务、撤销授权、系统清理进程或其他工具占用启动检查接口都可能中断保护。若未恢复，确认没有其他工具使用该接口，再点「重新应用」。

### 1.1.2 检查更新

打开「关于与更新」，点「检查更新」。应用从 [GitHub Releases API](https://docs.github.com/en/rest/releases/releases#get-the-latest-release) 查询最新正式版，按数字比较三段版本号，并检查发布中是否有对应的 APK。发现新版本后点「查看新版」，从发布页下载并确认安装。不会自动下载或安装。

正式包的应用 ID 为 `local.linkguard.app`。同签名的 1.0.1、1.0.2 可直接覆盖升级，保留原有规则。签名不同的自编译包不能直接覆盖。可通过 Android SDK 的 `apksigner verify --print-certs` 核对发布签名证书。

```text
SHA-256  94594395a5015197e901a862a8422bccace9f3cced2cdeac0213ef4c04938e2a
```

## 1.2 规则和操作

### 1.2.1 处理顺序

桌面、系统例外和应用内链接直接放行。对其他可识别的跨应用链接，按下表从上往下匹配，命中后即停止。

| 优先级 | 设置 | 效果 |
| --- | --- | --- |
| 1 | 指定应用规则 | 对选中的来源和目标使用「每次询问」「直接拦截」或「始终放行」。指定具体来源优先于「所有来源」。 |
| 2 | 来源白名单、目标白名单 | 从来源白名单中的应用跳出，或打开目标白名单中的应用时直接放行。两个方向分别设置。 |
| 3 | 全局默认 | 其余应用统一使用「每次询问」或「直接拦截」。点「跨应用链接」选择后保存。 |

例如，想让浏览器里的链接照常打开其他应用，但仍拦住浏览器跳购物应用，可以把浏览器加入来源白名单，再为它和对应的购物应用添加「直接拦截」规则。若只想放行特定的登录流程，可以只为发起登录的应用和登录目标设置组合，避免扩大放行范围。

### 1.2.2 批量选择和调整

1. 点「添加规则」，勾选一个或多个前台应用，点「下一步」再勾选一个或多个要打开的应用。可按名称或包名搜索，英文不区分大小写，多个关键词用空格分隔。切换搜索词会保留选择。
2. 「全选」勾选当前列表的应用。「反选」翻转当前结果里的勾选状态。搜索条件外的应用保持原样。点「查看已选」核对选择。来源页单独的「所有来源」包括今后新安装的应用，与逐个选择互斥。
3. 点「下一步」，核对新增和更新的组合数，选择处理方式后点「保存」。两个来源和两个目标最多产生四个组合，自动跳过应用打开自身的情况。整批只显示为一组。点「返回调整」或「取消」不会写入规则。
4. 点已保存的规则可更改处理方式、调整应用或确认删除。新规则只覆盖与已有规则重叠的组合，其他组合继续生效。最多保存 256 组，达到配置容量上限时会提示缩小范围，不会部分写入。

两种白名单也支持搜索、全选、反选和查看已选。取消勾选后点「保存」即可移除例外。已有指定规则时，可在列表上方按任一来源或目标的名称、包名筛选。搜索仅在本机进行。

### 1.2.3 询问和暂停

系统要求立即作出启动决定。收到受管链接时，服务先拒绝本次请求，再显示确认窗口。20 秒不操作按拒绝处理。「允许一次」只对同一前台应用、目标、链接和匹配的启动参数生效。下一次匹配请求会消耗许可，包括应用自己的自动重试。来源切换、锁屏或超过 15 秒会使许可失效。页面每次生成不同链接时，可能需要改用指定规则。不会以 ADB 身份重放外部链接。

停用或卸载前，请先点「暂停拦截」，确认显示「已暂停」后再撤销 Shevery 授权或卸载。

## 1.3 适用范围和隐私

- 1.0.2 的规则界面和拦截服务已在一加 15、ColorOS 17、Shevery 15.0.r1152 的主用户上测试。Android 版本满足安装条件并不保证设备兼容。
- [Android 启动回调](https://android.googlesource.com/platform/frameworks/base/+/793b7f8/core/java/android/app/IActivityController.aidl)给出目标包名和精简的启动请求。来源由前台应用推断。分屏、后台唤起、通知、桌面切换或快速连续跳转时可能误判或漏过。没有可识别链接的显式启动、网页内部跳转、文件分享、电话短信等不在默认检查范围内。
- 启动控制器是系统级单一接口。服务启动前检查是否被占用，停止时仅在控制器标识仍匹配时解除。请避免同时启用其他启动监视工具。
- 拦截、搜索和白名单在本机处理。规则保存在应用私有目录。服务会在内存中暂存待匹配的链接和启动参数用于一次性放行，不保存浏览历史。页面计数只统计本次服务会话。
- 应用声明 Shevery 原生 API 权限和联网权限。只有点「检查更新」时，应用才向 `api.github.com/repos/zgat/LinkGuard/releases/latest` 发出匿名 HTTPS 请求。GitHub 能看到来源 IP 和固定的 `LinkGuard-Android` 用户代理。请求不附带设备标识、当前版本、应用列表、规则、跳转地址或统计数据。主动打开发布页时会交给系统选择的应用处理。
- 直接拦截可能打断需要跳转的支付、授权登录、地图导航或分享。应用不修改浏览器配置和系统默认链接关联。

## 1.4 从源码构建

在 macOS 或 Linux 上准备 Python 3.10 及以上版本、Git、JDK 21、Android SDK Platform 36 和 Build Tools 37.0.0。将 `JAVA_HOME`、`ANDROID_HOME` 指向对应安装目录，并让 `java`、`javac` 和 `git` 位于 PATH 中。

```sh
git clone https://github.com/zgat/LinkGuard.git
cd LinkGuard
python3 -B tools/build.py --tests
python3 -B tools/api_source.py
python3 -B tools/test_updates.py --prepare
python3 -B tools/build.py --test-apk
```

- 规则测试只需要 JDK 和 Python。更新测试首次使用 `--prepare` 通过 curl 下载并校验仅供主机测试使用的 Android JSON 库。之后用 `python3 -B tools/test_updates.py` 可离线复测。加 `--live` 会实际请求公开的 GitHub 版本接口。
- `api_source.py` 只提取[固定提交的 Shevery API](https://github.com/HmnDev-Tech/Shevery-API/tree/f70b3ff0a7e83b98fb10578a1dc7f50121a4ff07) 的客户端源码和许可证，核对摘要后存到 `.deps/`。也可将 `SHEVERY_API` 指向同一提交的源码目录。构建不运行上游 Gradle 脚本。
- 测试包位于 `build/test/`，使用临时签名。正式构建使用 `python3 -B tools/build.py`，产物、校验文件与构建清单位于 `dist/`。可通过 `LG_KEYSTORE` 和 `LG_SIGNING_PASS` 指定自己的签名，别名为 `linkguard`。macOS 也可使用 `--init-signing` 生成加密密钥库并用登录钥匙串管理口令。不要提交签名材料。

## 1.5 开源许可

本项目版权归属 © 2026 zgat，使用 [GNU GPL 第 3 版](LICENSE)（仅限该版本，`GPL-3.0-only`）。可在应用的「关于与更新 → 开源许可」中离线查看许可原文。[Shevery API](https://github.com/HmnDev-Tech/Shevery-API) 遵循其 [MIT 许可证](third_party/Shevery-API-LICENSE.txt)。两份许可均随 APK 分发。编译用接口声明位于 `stubs/`，不会打包为运行时代码。
