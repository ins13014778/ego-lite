# 轨迹 Orbit for Android

一个面向中文用户的独立 Android 网页自动化浏览器。可以直接浏览，也可以让配对的 AI 客户端在自己的标签页工作。基于 Android System WebView 编写，参考了 ego lite 的任务空间和页面引用工作流。项目与 CitroLabs 无隶属关系，未包含其闭源浏览器、品牌素材或安装包。

**0.1.0 预览版** · Android 10 至 17 · 目标 API 37 · 不要求 Root、无障碍权限或电脑常驻。手机端调用模型需要自己的 API 账户和网络。仅用本地演示不需要 API。

## 安装后先试这两步

1. 在起始页点「试用自动填写」，再点「运行本地演示」。浏览器应填入郑州、选择两天，显示「已生成 · 郑州 · 两天行程」。这条路径调用与 MCP 相同的页面操作引擎，完全在本机运行。
2. 点左上角的「日常」切换到「工作」或「探索」。三个空间用独立进程和 WebView 数据目录。用右上角数字管理标签。每个空间最多 8 页。网页可同时加载，每个空间同时接受一个自动化动作。点右下角「接管」会暂停当前空间，只有手机端可以恢复。

## 在手机上连接模型

打开网页，点「助手」→「模型设置」，选择 OpenAI、Claude、Gemini 或自定义 Chat Completions 接口。填写服务商提供的模型 ID 和 API 密钥。自定义地址需要含路径的完整 HTTPS 地址。API 计费和网页会员订阅由各服务商分别管理。

输入任务，例如“总结当前页面的三条要点”。确认后，助手发送任务、同站页面的可见文字和控件描述到指定模型，最多执行 8 轮。跨站后请重新发起任务。密钥仅保留在本空间的进程内，重启后需要重填。只对可信服务和适合分享的页面启用。停止操作无法撤回已发送的数据。

## 连接桌面智能体

在手机点「MCP」→「开启本机服务」，复制令牌到自己可信的客户端。默认端点为 `http://127.0.0.1:17890/mcp`。服务只绑定本机，使用 Bearer 令牌，支持 Streamable HTTP JSON 响应，协议协商支持 2025-03-26、2025-06-18、2025-11-25。没有独立 SSE 订阅。通过 USB 连接你信任的电脑，仅在需要时开启并授权 USB 调试。

有 Python 3.9+ 和 Android Platform Tools 时，可从本目录运行 `python connect.py`。它会临时建立 ADB 转发，隐藏输入令牌，检查 MCP 并可试跑演示，然后删除这次转发。不会修改已有的端口转发。

需要持续连接时，在可信电脑运行以下命令。手机里改了端口时，两端端口必须一致，并设置 `ORBIT_PORT`。

```sh
adb devices
adb forward tcp:17890 tcp:17890
```

将令牌通过客户端的密钥管理功能或本地会话环境变量 `ORBIT_TOKEN` 提供。不要向聊天、截图、仓库或代码传递令牌。支持 HTTP 的客户端可配置上述端点和 `Authorization: Bearer <令牌>`。远程云端会话无法直接访问手机或电脑的回环地址。

在 Windows PowerShell 中可以这样为当前会话安全输入令牌。粘贴后按回车。

```powershell
$secret = Read-Host "Orbit token" -AsSecureString
$env:ORBIT_TOKEN = [System.Net.NetworkCredential]::new("", $secret).Password
python ../skills/orbit-browser/scripts/orbit.py doctor
python ../skills/orbit-browser/scripts/orbit.py demo --space 2
```

在 Bash 中可用以下方式。

```bash
read -rs -p 'Orbit token ' ORBIT_TOKEN
export ORBIT_TOKEN
python3 ../skills/orbit-browser/scripts/orbit.py doctor
python3 ../skills/orbit-browser/scripts/orbit.py demo --space 2
```

### Skill 与 MCP 客户端

将 [orbit-browser](../skills/orbit-browser) 整个目录放在本机智能体支持的 Skills 目录，保留脚本和子目录。让客户端继承 `ORBIT_TOKEN`，在支持工具调用的会话中输入“使用 $orbit-browser 在工作空间打开新标签，读取我指定的网页”。令牌不会写入 Skill。若用支持 stdio 的 MCP 客户端，可将下面示例中的路径替换成解压后的绝对路径，Windows 的命令可换为 `python`。

```json
{
  "mcpServers": {
    "orbit": {
      "command": "python3",
      "args": ["/absolute/path/orbit-browser/scripts/orbit.py", "stdio"]
    }
  }
}
```

测试结束后，点通知中的「停止服务」，执行 `adb forward --remove tcp:17890`，清除会话中的令牌，并按需关闭 USB 调试。重置令牌后旧令牌不能发起新调用。

### 用 JavaScript 编排多步任务

[orbit.mjs](orbit.mjs) 需要 Node.js 22+。把下面的代码保存在同目录的 .mjs 文件，按上述步骤连接后用 Node 运行。脚本在可信电脑运行，不允许网页调用本机 API。

```js
import { connect, useTaskSpace } from './orbit.mjs'
await connect()
const task = useTaskSpace(2)
const page = await task.newPage('https://orbit.invalid/demo')
try {
  await page.waitForSelector('#name')
  await page.fill('#name', '郑州')
  await page.selectOption('#days', '2')
  await page.click('#make')
  await page.waitForText('郑州 · 两天行程')
  console.log((await page.text()).text)
} finally {
  await page.close()
}
```

### 兼容常用的桌面脚本写法

从本目录运行 `node --import ./preload.mjs tests/preload.mjs`。也可将以下内容保存为本地脚本，并以同样的 `--import` 方式执行。只运行自己审阅过的脚本，它们具有本机 Node.js 进程的权限。

```js
const task = await createTaskSpace('周末计划', { profileId: 2 })
try {
  const page = task.page('p1')
  await page.goto('https://orbit.invalid/demo')
  await page.waitForSelector('#name')
  cliLog(await page.snapshot())
} finally {
  await task.finish()
}
```

这层适配器在所选的固定空间中新建标签页，默认使用「工作」。同一空间的任务共享登录，任务名称和 p1、p2 等标签仅在当前脚本内有效。需要跨进程续接时，使用 `useTaskSpace(2).tabs()` 和实际数字标签 ID。此处的 `task.finish()` 只收起本次脚本新建的页面。直接调用 MCP 的 `finish` 则会关闭本空间所有智能体页面。需要保留结果时，可通过 `task.finish({keep: ['p1']})` 指定。

## 工具一览

使用 `python3 ../skills/orbit-browser/scripts/orbit.py tools` 查看完整参数。工具参数中的 `space` 是 1 至 3，默认 1。操作时指定 `tab`，省略则使用该空间当前页。页面引用形如 `@123-4`，导航或文档更新后请重新获取快照。

|用途|工具|
|---|---|
|空间管理|status、events、handoff、finish|
|标签管理|tabs、info、new_tab、activate、close|
|导航|navigate、back、forward、reload、wait|
|观察|snapshot、text、screenshot|
|元素交互|click、double_click、hover、focus、fill、type、select、press、tap、drag、scroll|

外部站点上的点击、输入、截图等操作需要该标签在前台，并在手机逐次确认。浏览器拒绝自动填写密码等私密字段。登录、验证码、支付、发消息、上传及删除等操作由人核对并手动进行。检测规则无法识别所有危险按钮。网页内容可能诱导模型做错事，不要批准不理解的操作。所有持有同一令牌的客户端共享未暂停的空间权限，空间隔离不等于按客户端分别授权。

## 与 macOS 版的差异

|功能|当前 Android 实现|
|---|---|
|多任务与登录|3 个持久化空间，同一空间共享登录。跨空间分开登录。和手机 Chrome 的数据不互通。部分网站拒绝内置浏览器登录。|
|标签恢复|重启时按需恢复 HTTPS 地址，不保存查询参数和片段，无法恢复临时表单、POST 或全部页面历史。|
|网页快照|基于 DOM，支持同源 iframe 和开放的 Shadow DOM，最多 180 个控件。跨域 iframe、封闭组件和 Canvas 不保证可见。截图限当前视口。|
|操作|支持普通 HTML 表单和合成事件，部分网页要求真实触摸。下载交给系统，需登录态的下载可能失败。文件从系统选择器手动选择。|
|浏览器底层|未包含原版定制 Chromium、Chrome 扩展、桌面配置迁移、任意脚本执行、原始 CDP 和网络拦截。JS 接口为功能子集，无法直接运行全部原版脚本。|
|后台|MCP 为用户主动开启的前台服务，锁屏或息屏暂停网页操作，系统可回收后台进程。小米系统若限制连接，测试期间可将应用省电策略调整为允许后台运行。|

## 编译与测试

需要 JDK 21、Android SDK Platform 37、Build Tools 37.0.0、Bash 和 zip。检测不到平台包时，用 `ANDROID_JAR` 和 `BUILD_TOOLS` 指向实际位置。

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_JAR="$ANDROID_HOME/platforms/android-37/android.jar"
export BUILD_TOOLS="$ANDROID_HOME/build-tools/37.0.0"
bash build.sh
node --test tests/driver.test.mjs
python3 tests/connect_test.py
```

产物位于 `out/Orbit.apk`。未提供签名时自动创建本地开发证书，仅供测试。发布时通过环境变量提供 `ORBIT_KEYSTORE`、`ORBIT_PASSWORD`，别名为 `orbit`。公开源码不包含发布私钥，自行编译的包需使用相同证书才能覆盖安装。

手机配对后可运行 `node tests/demo.mjs`，以及安装 Python mcp 1.x 和 httpx 后运行 `python3 tests/mcp_client.py`。两套测试仅使用内置演示网页，并关闭自己创建的标签页。测试前确保手机处于解锁状态，工作空间已恢复。
