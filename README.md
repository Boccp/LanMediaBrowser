<div align="center">

<img src="docs/assets/hero-banner.jpg" alt="LanMediaBrowser Optical Liquid Glass Hero" width="100%" />

<br />

<img src="docs/assets/logo.png" alt="风风影影 Logo" width="96" height="96" />

# 风风影影 V1.0 · LanMediaBrowser

**面向三星 120Hz AMOLED 的局域网电脑原画视频 / 图片流媒体浏览器**  
*超薄镜面折射液态玻璃 · 5 种空间视图 · 9 款美术风格 · 机械盘待机静默*

[![Release](https://img.shields.io/github/v/release/Boccp/LanMediaBrowser?style=flat-square&label=Release&color=111319&labelColor=06070A)](https://github.com/Boccp/LanMediaBrowser/releases/latest)
[![Live Showcase](https://img.shields.io/badge/Showcase-GitHub_Pages-FF3B5C?style=flat-square&labelColor=06070A)](https://boccp.github.io/LanMediaBrowser/)
[![UE Map](https://img.shields.io/badge/UE_Map-Interactive_Flow-67C6F5?style=flat-square&labelColor=06070A)](https://boccp.github.io/LanMediaBrowser/ue-map.html)
[![Android](https://img.shields.io/badge/Android-Kotlin_2.0_·_Compose_·_AGSL-F8FAFC?style=flat-square&labelColor=06070A)](#)
[![PC Companion](https://img.shields.io/badge/Windows_Server-120_KB_Zero--Dep-E2E8F0?style=flat-square&labelColor=06070A)](#)
[![License](https://img.shields.io/badge/License-MIT-94A3B8?style=flat-square&labelColor=06070A)](LICENSE)

<p>
  <a href="https://boccp.github.io/LanMediaBrowser/"><strong>🌐 官方展示主页</strong></a> ·
  <a href="https://boccp.github.io/LanMediaBrowser/ue-map.html"><strong>🗺 UE 交互流程地图</strong></a> ·
  <a href="https://github.com/Boccp/LanMediaBrowser/releases/latest/download/LanMediaServer.exe"><strong>⬇ 下载电脑端 (120 KB)</strong></a> ·
  <a href="https://github.com/Boccp/LanMediaBrowser/releases/latest/download/LanMediaBrowser.apk"><strong>📱 下载安卓端 APK (2.5 MB)</strong></a> ·
  <a href="docs/architecture.md"><strong>📐 架构设计</strong></a> ·
  <a href="docs/perf-baseline.md"><strong>⚡ 性能基线</strong></a>
</p>

</div>

---

## 为什么构建 LanMediaBrowser？

传统的「手机访问电脑大体积视频与图库」方案（Windows SMB 共享、WebDAV、DLNA 或重型媒体中心）长期受困于五大痛点：
1. **部署与鉴权繁琐**：Windows 共享权限、本地账户密码、防火墙端口与 SMB 协议握手慢；
2. **缩略图排队卡死**：数千个视频的大文件夹按顺序 FIFO 排队生成缩略图，滑到目录后段半天白板；
3. **机械硬盘狂响**：后台多线程随机扫盘抽帧导致大容量企业级机械盘（HDD）磁头剧烈跳动噪音；
4. **浏览与手势割裂**：无视视频真实横竖比例（如 `21:9` 宽银幕被挤压）、安卓全面屏侧滑返回与播放器快进手势频繁打架；
5. **虚假观看进度**：点开片尾看 5 秒即被标记为「99% 已看完」，无法表达跳看留白。

**风风影影 V1.0（LanMediaBrowser）** 以 **「`148 KB` 零依赖 Windows 单文件伴侣端 + `2.5 MB` R8 编译优化原生 Android 客户端」** 彻底重塑这一体验：零账号配置、零敏感权限申请、对原素材目录 **100% 只读零污染**，带来媲美本机相册的 120Hz 丝滑流媒体质感。

---

## 30 秒零门槛部署

| 步骤 | 操作说明 |
| :---: | :--- |
| **01** | **启动电脑端**：双击运行 [`LanMediaServer.exe`](https://github.com/Boccp/LanMediaBrowser/releases/latest/download/LanMediaServer.exe)（首次建议点击窗口内「一键放行局域网防火墙」，支持开机静默托盘自启）。 |
| **02** | **安装手机端**：手机与电脑处于同一 Wi-Fi，用手机扫描电脑端窗口二维码下载安装 [`LanMediaBrowser.apk`](https://github.com/Boccp/LanMediaBrowser/releases/latest/download/LanMediaBrowser.apk)（首次安装后，**后续所有版本均支持在 App 内一键直接升级**，无需再开浏览器或扫码）。 |
| **03** | **打开即秒连**：手机端 **0 权限弹窗、免输账号密码**，通过 UDP 多网卡信标 + `/24` 网段 48 协程竞速探针在 `< 50 ms` 内自动直连电脑，手机端可直接展开电脑全盘目录树添加快捷路径。 |

---

## 核心工程与交互特性

### 1. 超薄镜面折射液态玻璃与 9 款可切换美术风格
- 基于 Compose `GraphicsLayer` 零拷贝帧同步捕获与自定义 **AGSL `RuntimeShader`**：
  - **真实斯涅尔曲面透镜折射（`n = 1.42`）+ R/G/B 边缘色散 + `26dp` 越界采样缓冲**，根除高速滚动跨越玻璃边界时的 `TileMode.CLAMP` 频闪；
  - **去厚重白雾、超薄镜面水光**：边缘菲涅尔收敛在 `< 2.7dp` 唇边，叠加 `~1.1dp` 针尖级 `-48° / +132°` 镜面高光与 `0.68dp` 对角细框，顶栏、`全部 / 仅视频 / 仅图片` 筛选胶囊、搜索岛与悬浮导航窗均保持高通透光学质感。
- **9 款内置美术风格（设置内实时切换、持久保存）**：
  - **大黑（默认）**：`#06070A` 黑曜底色 + 薄透液态玻璃 + `#FF3B5C` 绯红进度语义色；
  - **映白**：日间高透白瓷画廊（`#F4F6FA` / `#FFFFFF`），深墨排版与浅色系统状态栏自动适配；
  - **红方**：温润建筑洞石漫反射底（`#F3EFEA`）、`0dp` 直角矿物朱砂方构与深炭墨字；
  - **Schweizerische**：Müller-Brockmann 模数网格、`0dp` 直角几何与 `#E62E25` 瑞士信号红；
  - **淡淡**：低蓝光暖调竹纸（`#E5E2D5`）、松烟墨字色与青瓷绿柔和强调；
  - **POPN PUP**：`#000000` 纯黑舞台配 `#FF9900` 亮橙实心胶囊与纯黑粗体字；
  - **黑方**：暗碳正交直角方构（`#131210`）、羊皮纸高反差与等宽工程字体；
  - **抑灰**：暗房审片低反差中性石板灰（`#1B1D20`），零纯黑纯白眩光干扰；
  - **反思**：深水银镜水线波纹（`#070A10`）、冷调冰青光标与静谧衬线排版。

### 2. 五种高区分度空间视图架构 + 全视图完成度微块

| 视图架构 | 空间排布与适用场景 | 核心特征 |
| :--- | :--- | :--- |
| **智能横竖双窗格**<br>`ASYMMETRIC_TWO_PANE` | 横向不等宽双列瀑布流（支持 `54%–72%` 主次比无极调节与一键左右互换） | `>= 2.05:1`（如 `21:9` 电影宽银幕）**自动跨双栏全宽通栏原比例展示**；横竖混排按真实宽高比 $a_L : a_R$ 动态分配列宽，彻底告别竖框压扁 |
| **无界紧凑图墙**<br>`SEAMLESS_WALL` | 4 列 `2dp` 极窄缝纯画幅拼贴 | 隐去全部文字底栏，单屏高密度同屏呈现 20–28 个视觉素材 |
| **巨幕沉浸画报**<br>`IMMERSIVE_FEED` | 单列通栏影院级画报流 | 标题、分辨率规格与可断续分段进度条内嵌悬浮于画幅底端 |
| **档案详情列表**<br>`DETAILED_INSPECTOR` | 结构化横向档案行 | 完整展示多行文件名、精确分辨率、文件体积与分段观看轨迹 |
| **极简色块矩阵**<br>`MINIMAL_COLOR_BLOCKS` | 8–10 列高密纯色块矩阵（顶栏一键秒切） | 方块底色按**真实累计观看比例线性变红**，中心圆点按**最后停留进度越近片尾越亮**；同款微缩指示块（`WatchCompletionGlyph`）以 `0` 布局节点 `drawWithCache` 同步赋能其余全部视图 |

### 3. 深度联动悬浮方位窗 & 拖拽距离线性加速引擎
- **真实文件夹深度联动**：未展开时，右侧液态玻璃定位胶囊随当前文件夹滚动深度实时映射在屏幕 **`23% ~ 77%` 黄金安全带**（目录开头停在中上舒适区，浏览至目录末尾自然落在较靠下位置，绝不顶撞顶栏或底栏按钮），实时显示 **`0.0% ~ 100.0%` 详细浏览深度**与精确项序。
- **拖拽线性加速滚动**：按住悬浮胶囊上下拉动即可驱动视图连续滚动，速度随拉拽距离呈**线性加速**（短拉逐行精调，深拉每秒横跨十余屏瞬间穿透数千文件；手指回放平滑减速不倒退，松手弹性归零绝不脱节）。
- **点开即见高密微缩雷达**：一键展开 6 列 `160px` 超轻微缩图矩阵 + `首 / 中 / 尾` 秒跳 + 右侧连续滑轨，指哪跳哪。

### 4. 机械盘声学静音护盘 + 双层固态预热缩略图引擎
- **Win32 硬件级盘体识别（`DriveAcoustics`）**：通过底层 `IOCTL_STORAGE_QUERY_PROPERTY (IncursSeekPenalty)` 免管理员权限精准区分 NVMe/SATA 固态盘与机械盘（HDD）：
  - **机械盘待机 `0.0 dB` 完全静默**：机械盘跳过开机自动扫盘，且不挂载 `FileSystemWatcher` 目录句柄，允许硬盘休眠停转；
  - **双层零冗余缩略图缓存（`C:` 盘固态直出）**：全部缓存统一存放于系统盘 `%LOCALAPPDATA%\LanMediaBrowser\`，`560px` 高清主图落盘一次，`160px` 导航微缩图通过 WIC 内存 `0.3 ms` 即时派生（零双份冗余文件），已缓存目录打开瞬间从固态预热入内存（`0.04 ms` 命中），完全不碰机械盘磁头；
  - **未缓存新视频单磁头串行浅寻道**：遇到机械盘未缓存视频时，严格限制单盘并发 `= 1` + 文件头 `0.8s` 同柱面浅寻道，滑过视口请求 `0 ms` 直接丢弃，彻底杜绝多线程抢磁头「炒豆子」异响。

### 5. 原生级硬解播放器、双层时间轴预览与侧滑零冲突手势
- **Media3 硬解 + 零拷贝 `HTTP 206`**：PC 端 `RangeStreamer` 随机跳转首字节响应 **`p50 = 0.05 ms`**，默认**播完暂停（不自动跳下集）**。
- **双层时间轴目标帧预览**：拖动瞬间由内存百帧雪碧图 **`0.00 ms` 零延迟跟手**，驻留/慢滑自动叠替 **`640p HD` 精确毫秒帧**；长按时间轴上移手指无感切换 **`1.0x 全片速览` → `0.25x 精细微调` → `0.08x 逐秒帧级精调`**。
- **真实可断续观看进度条（`DiscontinuousProgressBar`）**：按 `250 ms` 采集真实自然播放区间，跳过的片段保留暗色留白缺口，历史列表与目录右下角支持**一键精准定位并呼吸高亮目标卡片**。
- **安卓侧滑返回零冲突隔离**：全端拒绝 `ACTION_CANCEL` 误触发，播放器与看图器让出两侧 `58dp` 曲面屏/保护壳侧滑净空区，系统侧滑返回一次必中，绝不误触快进快退。

---

## 实测性能基线

> 完整压测报告详见 [docs/perf-baseline.md](docs/perf-baseline.md)，架构细节详见 [docs/architecture.md](docs/architecture.md)。

| 核心链路指标 | 实测中位数 (`p50`) | `p95` | 技术实现 |
| :--- | :---: | :---: | :--- |
| **`HTTP 206` 视频随机跳时间首字节** | **0.05 ms** | 0.08 ms | 原生 `TcpListener` Keep-Alive + `128 KB` 缓冲池零拷贝切片 |
| **双级缓存缩略图 HTTP 交付** | **0.34 ms** | 0.38 ms | 内存热缓存 + 系统固态盘持久化 + 稳定键值防重拉 |
| **千项媒体目录列表 + 尺寸拼装** | **0.27 ms** | 0.30 ms | 纯二进制解析 JPEG/PNG/WebP/MP4 `tkhd/pasp` 头（零外部进程） |
| **拼音首字母 + 跳字模糊检索** | **1.19 ms** | 1.19 ms | 双端内置 GBK 拼音映射 + 子序列容错打分器 |
| **机械硬盘待机背景寻道噪音** | **0.0 dB** | 0.0 dB | `IncursSeekPenalty` 自动识别 + 零后台扫盘 + 单磁头串行锁 |

---

## 从源码一键构建

无需安装 Visual Studio，Windows 服务端直接使用系统内置 `.NET Framework 4.x` `csc.exe` 约 `0.2s` 编译完成；Android 客户端自动校验命令行 SDK 并构建 R8 优化签名包：

```powershell
# 一键编译 PC 服务端 + Android 签名 Release APK + 执行双端完整单元测试与自检
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -Test

# 仅极速编译 PC 服务端并运行性能压测（~0.2s）
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -ServerOnly -Bench
```

### 仓库目录结构

```text
LanMediaBrowser/
├── build.ps1                  # 双端一键自动化构建、单元测试与签名脚本
├── version.txt                # 当前版本号 (1.0)
├── LICENSE                    # MIT 开源许可证
├── server/                    # Windows 零依赖单文件伴侣服务端 (C# / .NET 4.x)
│   └── src/
│       ├── Core/              # 配置、日志、DriveAcoustics 机械盘/固态盘硬件声学识别
│       ├── Media/             # 二进制头解析、双层缩略图/雪碧图引擎、静音预热调度器
│       ├── Net/               # 高并发 Keep-Alive HTTP 服务、206 零拷贝流、UDP 自动发现信标
│       ├── Storage/           # 快捷路径注册表、可断续观看区间账本、中文拼音模糊搜索
│       └── Ui/                # 托盘常驻、二维码引导、一键防火墙放行、手动空闲预热开关
├── android/                   # 三星 Android 120Hz 原生客户端 (Kotlin 2.0 + Compose + Media3)
│   └── app/src/main/java/com/lanmediabrowser/
│       ├── data/              # 双保险自动发现、视口纪元抢占式带宽调度器、持久化偏好
│       ├── ui/glass/          # 超薄高光泽 AGSL 液态玻璃着色器 & 前沿黑曜空间组件库
│       ├── ui/components/     # 5 维虚拟化网格、深度联动线性加速悬浮导航窗、原位 60fps 预览
│       ├── ui/screens/        # 首页遥测面板、媒体浏览器、双层预览硬解播放器、高清看图器
│       └── util/              # 应用内直接更新 (AppUpdater)、分段进度追踪、拼音跳字匹配
└── docs/
    ├── index.html             # GitHub Pages 官方交互式产品展示主页
    ├── architecture.md        # 双端核心架构设计说明书
    └── perf-baseline.md       # 自动化基准测试实测报告
```

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
