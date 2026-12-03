# 风风影影 (LanMediaBrowser)

局域网电脑原画视频与图片流式浏览器（Windows 电脑端 + Android 客户端）。在同一 Wi-Fi 下直接读取电脑文件夹中的视频与图片，对源目录只读，无需配置共享账号或文件夹权限。

[在线预览](https://boccp.github.io/LanMediaBrowser/) · [交互地图](https://boccp.github.io/LanMediaBrowser/ue-map.html) · [下载最新版](https://github.com/Boccp/LanMediaBrowser/releases/latest) · [架构说明](docs/architecture.md) · [性能基线](docs/perf-baseline.md)

---

## 快速开始

1. **运行电脑端**：下载并启动 [`LanMediaServer.exe`](https://github.com/Boccp/LanMediaBrowser/releases/latest/download/LanMediaServer.exe)（约 168 KB，单文件免安装；首次运行可在窗口内放行局域网防火墙，支持开机托盘常驻）。
2. **安装安卓端**：手机与电脑连接同一 Wi-Fi，扫描电脑端窗口二维码安装 [`LanMediaBrowser.apk`](https://github.com/Boccp/LanMediaBrowser/releases/latest/download/LanMediaBrowser.apk)（约 2.56 MB；后续版本支持应用内直接覆盖更新）。
3. **浏览媒体**：打开安卓端自动发现电脑，可直接浏览磁盘层级或将常用文件夹加入快捷路径。

---

## 功能概览

### 浏览与检索
- **五种视图**：
  - **双列画廊**（默认）：按素材真实宽高比分配左右列宽，`21:9` 等超宽画幅自动跨双列完整显示；支持调整主次列比例与左右互换。
  - **四列图墙**：`2dp` 窄缝拼铺缩略图，隐去文件名。
  - **单列画报**：通栏大图，文件名、规格与观看进度叠印在画幅底部。
  - **详情列表**：多行文件名、时长、分辨率、体积与观看进度同列展示。
  - **进度矩阵**：将文件映射为色块矩阵，底色深浅对应累计观看比例，中心点亮度对应上次停留位置。
- **原位预览**：在网格中长按视频卡片静音播放预览流，左右拖动可跨时间轴速览。
- **深度定位悬浮窗**：未展开时随文件夹滚动深度在屏幕右侧 `23%–77%` 区间移动并显示百分比；按住上下拉动按距离线性加速滚动；点按展开 6 列微缩图矩阵跳转。
- **搜索与筛选**：支持当前文件夹或递归子文件夹的精确匹配与中文拼音首字母/跳字模糊匹配；支持按视频/图片、观看状态、横竖屏、时长与高分辨率过滤。

### 播放与看图
- **原画流播**：基于 `HTTP 206` 分片直读与 Media3 硬解，默认播完暂停，可选单集循环或自动连播。
- **双层帧预览**：拖动进度条时先由内存百帧雪碧图即时响应，停顿时叠替 `640p` 精确帧；按住进度条上移手指可切换 `1.0x`、`0.25x`、`0.08x` 三档精细度。
- **外挂字幕与控制**：自动挂载同文件夹同名 `.srt / .ass / .ssa / .vtt` 字幕（自动转换 GBK / UTF-8），支持音轨切换、AB 区间循环、长按倍速、画中画与防误触锁屏。
- **断续观看记录**：按 `250 ms` 粒度合并真实播放过的区间，跳过的片段保留未看缺口；支持从历史面板或文件夹右下角回跳并高亮上次浏览项。
- **手势边界**：播放器与看图器左右边缘预留 `58dp` 系统返回区，避免全面屏侧滑返回误触快进或翻页。

### 外观与存储策略
- **九款外观风格**：内置 `大黑`（默认，AGSL 曲面折射液态玻璃）、`映白`、`红方`、`Schweizerische`、`淡淡`、`POPN PUP`、`黑方`、`抑灰`、`反思`，在「视图与外观」面板内切换并持久保存。
- **机械硬盘休眠友好**：电脑端通过 Win32 `IncursSeekPenalty` 区分固态盘与机械盘。机械盘不执行开机扫盘、不挂载目录监听句柄；缩略图统一保存在系统盘 `%LOCALAPPDATA%\LanMediaBrowser\`；未缓存机械盘视频限制单路串行截取文件头 `0.8s` 帧，滑出视口的请求直接取消。

---

## 实测基线

详细测试环境与方法见 [docs/perf-baseline.md](docs/perf-baseline.md)。

| 项目 | p50 | p95 | 实现方式 |
| :--- | :---: | :---: | :--- |
| `HTTP 206` 视频随机跳转首字节 | 0.05 ms | 0.08 ms | `TcpListener` Keep-Alive + `128 KB` 缓冲池分片 |
| 缓存缩略图 HTTP 响应 | 0.34 ms | 0.38 ms | 内存热缓存 + 系统盘持久化 |
| 千项文件夹列表与宽高解析 | 0.27 ms | 0.30 ms | 直接读取 JPEG / PNG / WebP / MP4 文件头二进制尺寸 |
| 拼音首字母与跳字模糊检索 | 1.19 ms | 1.19 ms | 内置 GBK 拼音映射与子序列打分 |

---

## 源码构建

Windows 电脑端直接使用系统内置 `.NET Framework 4.x csc.exe` 编译，无需安装 Visual Studio；Android 端使用 JDK 21 与 Android SDK 编译签名 Release 包：

```powershell
# 编译电脑端与安卓端，并运行双端自检与单元测试
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -Test

# 仅编译电脑端并运行基准测试
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1 -ServerOnly -Bench
```

### 目录结构

```text
LanMediaBrowser/
├── build.ps1        # 双端编译、测试与打包脚本
├── version.txt      # 版本号
├── server/          # Windows 单文件服务端 (C# / .NET 4.x)
├── android/         # Android 客户端 (Kotlin 2.0 / Compose / Media3 / AGSL)
└── docs/            # 在线预览页、UE 交互地图、架构与性能文档
```

## 许可证

[MIT License](LICENSE)
