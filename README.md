# 停车场月卡与临停计费系统

纯 Java 桌面应用（**JavaFX 21 + SQLite + 进程内 ONNX Runtime**），实现双路道闸车牌识别（HyperLPR3 ONNX）、月卡/临停阶梯计费、车位智能分配、通行台账、营收统计与审计日志。零 Python 依赖，总体积约 **44 MB**。

## 核心特性

- **双路道闸值守（默认主页）**：
  - `入口` 默认启动本地摄像头常驻流（`ffmpeg` MJPEG + 帧差门控 + 同车锁定），`出口` 有 ≥ 2 路设备时默认本地摄、否则默认手动。
  - 内置 **`演示流`** 模式（按需切换），基于 `resources/real_plates/` 中 8 张真实道路/车库照片供答辩演示。
  - 支持 **`自动入场`** 开关：默认手动确认（弹出车牌特写、车型/月卡/车位/应收金额，选择 **准入/准出放行** 或 **驱逐**）。
- **纯 Java 进程内车牌识别**：通过 `lib/onnxruntime-1.20.0.jar`（精简保留 `linux-x64` 与 `win-x64`）加载 `resources/models/` 下 3 个 HyperLPR3 ONNX 模型（15.2 MB），纯 Java 实现 YOLOv5 检测 + NMS、四点透视矫正、77 字符 CTC 解码与颜色分类，8 张实拍图 **8/8 (100%) 检出**，单帧 63–144 ms。
- **完整面向对象架构**：`Vehicle` 继承体系、`Billable`/`BillingStrategy` 策略模式、`LicensePlateRecognizer` 接口、`ParkingException` 异常体系、DAO 分层与 SQLite WAL 持久化。

## 快速开始

环境要求：JDK 21（含 JavaFX 模块，如 Zulu FX 21）。可选：Linux 下安装 `ffmpeg` / `v4l2-ctl` 以启用本地摄像头。

```bash
# 编译
./scripts/build.sh

# 运行桌面程序（若 JDK 路径不同请设置 JAVA_HOME）
./scripts/run.sh

# 运行 27 项自动化测试（含 8 张真实照片 ONNX 检出测试）
./scripts/test.sh
```

> 首次启动会在 `data/parking.db` 自动创建数据库并初始化 48 个空闲车位、3 套默认计费规则与 4 项基础设置。

## 文档

详细架构、类图、数据库表结构、算法细节与测试记录见 [程序说明文档.md](./程序说明文档.md)。
