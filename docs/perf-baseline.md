# 风风影影 V1.0（LanMediaBrowser）性能基线与声学实测报告

测试环境：Windows 10/11（系统缓存盘 NVMe SSD + 媒体存储盘 6TB 7200RPM 企业级机械盘）+ `LanMediaServer.exe --bench` 自动化基准套件 + 三星 120Hz Android 客户端 Release 包。

## 1. 服务端核心链路实测延迟

| 指标项 (`Perf` Metric) | 样本数 | 平均耗时 (`avg`) | 中位数 (`p50`) | `p95` | 说明 |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **`Stream.FirstByte`** | 26 | **0.08 ms** | **0.05 ms** | **0.08 ms** | HTTP `206 Partial Content` 任意位置跳时间首字节响应 |
| **`Bench.HttpRangeSeek4KB`** | 25 | **0.41 ms** | **0.38 ms** | **0.41 ms** | Keep-Alive 完整 HTTP 往返随机 Range 跳转读取延迟 |
| **`Bench.HttpThumbHit`** | 25 | **0.35 ms** | **0.34 ms** | **0.38 ms** | 内存/NVMe 固态双级缓存缩略图 HTTP 交付延迟 |
| **`Thumb.MicroDerive`** | 25 | **0.32 ms** | **0.30 ms** | **0.45 ms** | 从 `560px` 母本内存即时派生 `160px` 悬浮窗密集微缩图 |
| **`Api.List`** | 26 | **0.92 ms** | **0.27 ms** | **0.30 ms** | 目录枚举 + 宽高时长元数据 + 断续观看进度拼装 |
| **`Api.Search`** | 1 | **1.19 ms** | **1.19 ms** | **1.19 ms** | 服务端拼音首字母 + 跳字模糊搜索打分排序 |
| **`MediaProbe.Fast`** | 3 | **2.95 ms** | **1.17 ms** | **1.17 ms** | 零外部进程二进制解析 JPEG/PNG/MP4 尺寸与时长 |
| **`Thumb.ImageGen`** | 1 | **17.39 ms** | **17.39 ms** | **17.39 ms** | 首次冷启动 WIC 原生 DCT 降采样缩略图生成 |
| **`Thumb.VideoGen`** | 1 | **124.66 ms** | **124.66 ms** | **124.66 ms** | 首次冷启动视频封面提取（二次访问 `0.34 ms` 直出） |
| **`Preview.ExactFrame`** | 7 | **85.56 ms** | **85.10 ms** | **90.09 ms** | 时间轴长按冷提取 `640p` 精确毫秒帧（叠加 `0 ms` 内存雪碧图） |
| **`Bench.UdpDiscovery`** | 1 | **12.37 ms** | **12.37 ms** | **12.37 ms** | 同 Wi-Fi UDP 自动发现信标往返握手耗时 |

## 2. 机械硬盘（HDD）声学与缓存表现

- **硬件识别耗时**：`DriveAcoustics` Win32 `IOCTL_STORAGE_QUERY_PROPERTY` 单盘首次探测 `0.02 ms`（内存常驻缓存）。
- **待机与已缓存浏览噪音**：**`0.0 dB`（`0` 次机械盘寻道）** —— 机械盘零开机扫盘、零 `FileSystemWatcher` 挂载，已缓存缩略图与宽高比 100% 由系统固态盘与内存提供。
- **未缓存机械盘视频按需加载**：严格单盘并发 `= 1` + `0.8s` 文件头浅寻道，滑离视口请求 `0 ms` 队列丢弃。

## 3. 构建产物体积

- **Windows 伴侣服务端 (`out\LanMediaServer.exe`)**：`120 KB`（纯单文件零外部 DLL 依赖，`csc.exe` 编译约 `0.2s–0.35s`）。
- **Samsung Android 客户端 (`out\LanMediaBrowser.apk`)**：`2.47 MB`（启用 R8 代码压缩与资源裁剪的签名 Release 原生安装包）。
