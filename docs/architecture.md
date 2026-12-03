# 风风影影 V1.0（LanMediaBrowser）架构设计说明书

## 1. 总体双端协同架构

为同时满足 **「零门槛部署、免复杂权限配置、机械硬盘零噪音」** 与 **「120Hz 原生级浏览、超薄高光液态玻璃、长按高帧预览、时间轴超清预览」** 核心诉求，本项目采用轻量高性能双端架构：

1. **PC 伴侣服务端 (`server/` -> `LanMediaServer.exe`)**：
   - 使用 Windows 系统内置 `.NET Framework 4.x` `csc.exe` 零外部依赖编译，单文件仅 `120 KB`。
   - 摒弃需要管理员 `urlacl` 授权的 `HttpListener`，采用原生 `TcpListener` 实现高并发 **HTTP/1.1 Keep-Alive 持久连接服务器** + `UdpClient` 多网卡广播/子网定向信标服务。
   - 独立数据目录 `%LOCALAPPDATA%\LanMediaBrowser\`（含双轨 `thumbs\`、`sprites\`、`quick_paths.json`、`watch_ledger.json`、`meta_cache.json`），对电脑上的原视频和图片文件夹 **100% 只读零污染**。
2. **Samsung Android 原生客户端 (`android/` -> `LanMediaBrowser.apk`)**：
   - 采用 Kotlin 2.0 + Jetpack Compose + 自定义 AGSL 光学折射着色器 + AndroidX Media3 (`ExoPlayer`) + OkHttp 双池调度 + Coil 稳定键缓存管线。
   - 主动枚举并锁定屏幕最高物理刷新率模式（120Hz），构建类型为开启 R8 编译期压缩的签名 Release 包（仅 `2.47 MB`），并内置 `FileProvider` **应用内一键直接更新（`AppUpdater`）**。

---

## 2. 八大关键工程与体验设计

### 2.1 双保险同 Wi-Fi 自动发现（`LanBeacon` + `WifiAutoDiscoveryManager`）
- **热缓存秒连**：冷启动优先并发探活上次成功连接的电脑端点，同 IP 下 `< 50 ms` 即刻就绪。
- **UDP 广播 + `/24` 网段 48 协程竞速扫描**：同时发送局域网广播包并对当前手机 Wi-Fi 网段执行快速 HTTP 探针，即便路由器开启 AP 多播隔离或电脑装有虚拟网卡（WSL / Hyper-V / TUN），也能在 `< 400 ms` 内自动过滤虚拟网段并直连真实局域网 IP。

### 2.2 硬件级机械盘声学静音护盘与双轨缩略图引擎（`DriveAcoustics` + `ThumbnailService` + `ThumbPrewarmer`）
- **免管理员 SSD / HDD 硬件声学识别**：通过 Win32 `CreateFileW(@"\\.\X:", 0, ...)` + `DeviceIoControl(IOCTL_STORAGE_QUERY_PROPERTY, StorageDeviceSeekPenaltyProperty)` 毫秒级检测磁盘物理寻道惩罚（`IncursSeekPenalty`）。
- **机械盘待机 `0.0 dB` 零扫盘零监听**：固态盘路径自动静默预热；机械盘彻底跳过开机自动扫盘且不挂载 `FileSystemWatcher` 句柄，允许机械盘休眠停转。
- **双轨零冗余缩略图派生**：每个媒体文件仅在系统盘固态缓存区生成唯一一张 `560px` 高质量母本；悬浮导航窗所需的 `160px` 密集微缩图直接由内存/固态母本通过 WIC `0.3 ms` 即时缩放派生，不产生双份冗余大缓存。
- **单磁头串行锁与同柱面浅寻道**：当手机滑到机械盘尚未缓存的新视频时，按盘符加锁 `SemaphoreSlim(1, 1)` 强制单流串行读取，并采用紧贴文件头的 `0.8s` 浅关键帧寻道替代深层百分比跳转，已滑离视口的请求在锁等待阶段 `0 ms` 立即丢弃。

### 2.3 零进程二进制媒体头解析 + 5 维虚拟化空间网格（`MediaProbe` + `AsymmetricTwoPaneGrid`）
- `MediaProbe.cs` 纯二进制直接解析 PNG / GIF / BMP / WebP / JPEG `SOF` 段及 MP4 / MOV `moov -> mvhd / tkhd / pasp` 原子头（含旋转矩阵与像素宽高比补偿），`0` 进程开销即可在 `/api/list` 中返回真实显示比例（`0.38..2.85`）。
- `VirtualizedMediaGrid` 支持 5 种高区分度空间架构：其中 `ASYMMETRIC_TWO_PANE` 对 `>= 2.05:1`（如 `21:9` 宽银幕）自动跨双栏通栏原比例排布，对横竖混排卡片按真实宽高比动态分配列宽并交替主次列，彻底消除 `21:9` 挤压变形。

### 2.4 深度联动悬浮方位导航与拖拽线性加速滚动（`FloatingMinimapNavigator`）
- **无遮挡真实视口与连续深度**：`AsymmetricGridState` 实时追踪 `layoutVersion` 与连续像素深度 `folderScrollDepth = scrollOffsetPx / maxScrollPx`，折叠态胶囊在屏幕 `23% ~ 77%` 安全舒适带内实时跟随目录深度，并以等宽数字显示 `0.0% ~ 100.0%` 详细深度。
- **父坐标锁定线性加速物理引擎**：在父容器坐标系锁定初始触点消除动态位移反馈震荡；拖拽偏离死区后启动 120Hz `withFrameNanos` 连续滚动会话，速度随拖拽距离 $|d|$ 呈线性加速（$v(d) = \operatorname{sign}(d)(15.5|d| + 0.40d^2)\text{ dp/s}$），回放拇指平滑减速无倒退抖动，松手瞬间弹性形变归零。

### 2.5 超薄高光泽光学液态玻璃与前沿空间组件库（`LiquidGlass` + `SpatialDesignKit`）
- **AGSL 超薄镜面着色器**：保留斯涅尔定律曲面折射（`n = 1.42`）、R/G/B 色散与 `26dp` 越界采样缓冲；将边缘菲涅尔收敛至 `< 2.7dp` 极窄唇边，叠加 `~1.1dp` `-48°/+132°` 针尖级镜面水光高光，并为 `30dp` 级紧凑筛选胶囊（`全部 / 仅视频 / 仅图片` 等）自动按比例缩放透镜曲率。
- **统一黑曜空间组件库**：以 `SpatialModalSheet`、`SpatialSegmentedControl`、`SpatialChoicePill`、`SpatialTextField`、`SpatialToggleSwitch` 全面替代原生 Material3 控件。

### 2.6 单实例预热 60fps 原位预览（`InlinePreviewController`）
- 全局复用唯一低缓冲硬件 `ExoPlayer` 与带 `Matrix` 真实比例校正的 `TextureView`，长按卡片待首帧渲染完成再无缝显影（0 黑屏闪烁），按住左右滑动实时跨时间轴跳览。

### 2.7 真实区间归并「可断续观看进度条」（`WatchLedger` + `DiscontinuousProgressBar`）
- 仅在自然连续播放时按 `250 ms` 采集推进区间，以 `0.8%` 阈值有序归并，精确保留跳看未看缺口，并通过零布局节点 `WatchCompletionGlyph` 微块同步至全端视图。

### 2.8 零拷贝 HTTP 206 流、双层时间轴预览与侧滑返回零冲突隔离（`VideoPlayerScreen`）
- `RangeStreamer` 首字节响应 `p50 = 0.05 ms`；时间轴拖动结合百帧内存雪碧图（`0.00 ms` 跟手）与 `/api/frame` `640p` 精确帧（Tier-2 超清定格），上移手指三档变速精调；左右两侧留出 `58dp` 系统侧滑返回净空带并移除底部手势屏蔽，实现系统侧滑返回一次必中且绝不误触快进快退。
