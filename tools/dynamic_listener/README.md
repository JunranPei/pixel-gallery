# 通用动态监听

本体集成一次按需加载的 Frida Gadget，之后由电脑下发 JSON 任务或 JavaScript，选择新的类、方法、参数、返回值和字段。手机不另装监听 App。现有固定缩放诊断接口仍可使用。

## 准备和构建

在项目根目录执行：

```powershell
python tools/dynamic_listener/prepare.py --abis arm64-v8a x86_64
npm.cmd ci --prefix tools/dynamic_listener --ignore-scripts
python tools/dynamic_listener/build_agent.py
python -m pip install frida==17.26.3
```

`prepare.py` 下载固定版本，核对发布资产摘要、记录 SHA256，并用 SDK NDK 构建 JNI 加载器。使用 SDK 内的 NDK 28.2.13676358，SDK 路径可由 `ANDROID_HOME` 或 `--sdk` 指定。生成库位于 `build/dynamic-listener/jniLibs`。普通 arm64 发布只校验 arm64-v8a，官方多 ABI 发布由 CI 准备全部四种架构。开发构建可以直接运行，动态监听仅在当前架构的两份库均已打包时可用。JS 依赖版本及传递依赖由 package-lock.json 固定。

`build_agent.py` 在锁定的 Java bridge 7.0.13 上应用上游 PR #394 的 Android 16 CMC/符号查找修复，检查修改前、补丁及修改后的 SHA256，再生成脚本和 agent-manifest.json。补丁来源与提交固定为 759ab0c8ed404b2b71d9295e362991be5a01963f；它尚未合并入上游发布版本。此兼容层随电脑脚本分发。

正常构建本体后运行 `python tools/viewer_listener.py`，点击“通用动态监听”；或运行打包的 GalleryListener.exe。打包须包含 agent.bundle.js、两个 JSON 示例及 Python frida 扩展。

## 使用

1. 在 Pixel Gallery 的“设置 → Performance & Caching”中打开“允许外部监听”，电脑选择设备与包名。
2. 点击“通用动态监听”中的“连接引擎”。界面先保存现有现场，再加载引擎；结果显示快照目录及 PID。
3. 编辑配置并“查询对象”，或载入 zoom-task.json/window-task.json 后“安装任务”。“查看类成员”显示实际签名，参数类型必须与方法重载一致。
4. 正常使用手机，再“读取事件”，可保存结果。启用 `recordToFile` 的任务可在更换或撤除任务前点击“导出手机记录”，将手机上已写入和待写入的记录保存为 JSONL。导出结果会显示文件写入错误和丢弃条数，并保留内存中的待取事件。“撤除任务”同时卸载脚本并建立新的空白脚本环境；原生自定义探针也随脚本卸载。撤除结果保留尚未读取的事件。
5. “运行脚本”接受普通 JS，预置全局 Java，可调用 Frida API；表达式返回值直接显示，send() 消息通过“读取事件”取回。关闭引擎时卸载全部探针。

临时断线时会话保留最多 24 小时，手机上已安装的任务继续工作；保持电脑程序，重新连接后点击“恢复连接”。启用 recordToFile 的任务另在本体私有 files/dynamic-diagnostics 中保存有上限的 JSONL，可经 readlog 读取。接口关闭会异步关闭引擎并撤除会话。进程变化后原连接失败，需要重新开启接口并连接。

对象字段查询可能进行堆扫描。现场快照在该操作前保存；安装探针、扫描及采集均有实际运行开销，验收报告分别记录。JSON 的 fields 读取现存字段，任意字段写入监视需选择对应方法或用脚本采样。引擎不恢复启用前的历史事件。

## 命令行

```powershell
python tools/dynamic_listener/client.py --serial emulator-5562 --package com.pixel.gallery.listenerdynamic --task tools/dynamic_listener/zoom-task.json --seconds 20 --output D:/captures/result.json
```

CLI 在操作后撤除任务、关闭引擎。可用 --inspect 指定查询配置，或 --script 指定脚本。

## 接口和生命周期

保留协议 2，增加 `dynamic-open`、`dynamic-close`。status 的 dynamic 字段给出版本、加载状态、关闭状态和错误；open 另外返回本进程随机令牌及本机回环端口。库默认不加载；电脑通过已授权 ADB 的原有 DUMP 权限接收器请求启用，用临时端口转发连接。JNI 加载器使用 dlopen/dlclose，Gadget 使用 full 清理策略。停止探针、卸载引擎、GC 后的进程内存并非同一项指标，实际值见验收结果。

默认事件缓冲上限 1000，可配置至 10000；每任务至多 32 个精确方法，默认每个方法记录前 10000 次调用；事件缓冲丢弃报告为 dropped。文件写入由异步队列处理，队列上限 256，采用 4 MiB 的保守 UTF-8 预算；fileDropped、fileIncomplete、logError 单独报告文件记录的缺项。读取及停止前排空已接受的文件队列。参数字符串截断至 4096 字符，复杂对象默认返回类和身份，不自动调用业务对象的 toString。自定义脚本自行管理其额外输出规模。

Frida 原生 Java.backtrace 在本次 Android 16 x86_64 测试中触发 StackVisitor 崩溃；内置任务改用 Android Thread.getStackTrace，已加入真实回归。自定义脚本若使用 Frida 原生栈 API，其行为不受内置任务的替代实现控制。

上游文档：https://frida.re/docs/gadget/ 、https://frida.re/docs/javascript-api/ 。
