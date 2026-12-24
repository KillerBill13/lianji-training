![This repository does not have a banner.](./banner.png)

# 练迹

一款面向日常力量与间歇训练的中文离线 Android 原生应用，基于 Kotlin、Jetpack Compose 与 Material Design 3 构建。所有训练计划、记录与个人标定均存储在设备本地，无需注册账号即可使用。

## 主要功能

- **今日训练与快捷操作**：头图卡片展示当日课表名称、预计时长、动作数与组数；支持一键「开始训练」，以及「今日状态」「编辑今天」「快速补记」三联操作。
- **计时与后台控制器**：支持组间休息、动作计时与多轮间歇自动切换；通过前台通知控制器与可选精准提醒，息屏或切出应用时仍可掌握进度与操作组次。
- **动作库与起止示范图**：内置 887 项中文动作条目（支持按名称、肌群、器材和英文别名检索）与 24 枚主题联动极简人物矢量图标；动作详情弹窗与训练中主卡片支持点击或按钮切换起止两帧示范图。
- **周期计划与动态调整**：支持多阶段周期计划、轮模板、逐日覆写、临时插练与日期顺延/互换，并按实际记录给出后续预填参考。
- **历史回看与进步分析**：按周汇总完成度、追踪动作最佳单组与测试目标进度，并支持基于实测速度的速度标定曲线与相对负荷估算。
- **本机数据导入导出**：支持完整备份（`.json.gz`）、计划、个人速度标定、编排权重与复盘文本的导入导出，提供 6 套配色主题与深浅色模式。

## 环境要求

- Android Studio（或命令行 JDK 17+ / Android SDK）
- Android `minSdk 24`、`compileSdk 37`、`targetSdk 37`
- Python 3.10+（可选，用于运行静态检查与按需拉取动作示范图；仅依赖标准库）

## 动作示范图下载与管理（`tools/media.py`）

为保持 Git 仓库轻量，上游动作示范图目录 `app/src/main/assets/exercises/`（约 94 MB / 1,746 张原图 JPG）已加入 `.gitignore`，不随代码仓库提交；轻量索引 `app/src/main/assets/exercise_media_index.json` 与中文动作库 `app/src/main/assets/catalog.json` 正常受控跟踪。

### 构建时自动拉取（默认）

直接执行 Gradle 构建时，`fetchExerciseMedia` 任务会在打包资产前自动调用 `python3 tools/media.py --soft-fail`：

- 若本地图片已齐全，则直接跳过，不重复下载。
- 若存在缺失图片且网络可用，则按需下载并补齐缺失文件。
- 若处于断网、无 Python 环境或拉取失败，仅打印警告并继续编译，不会中断构建；运行应用时缺失图片的动作会自动显示「暂无示范图」占位。

如需在离线构建或 CI 中显式跳过自动拉图，可附加参数：

```bash
./gradlew :app:assembleDebug -PskipFetchExerciseMedia=true
```

### 克隆后手动管理

```bash
# 按需增量拉取缺失的动作示范图（齐全则自动跳过）
python3 tools/media.py

# 仅校验索引与本地图片完整性（不联网、不写入）
python3 tools/media.py --check

# 清空现有图片并强制重新拉取全量原图
python3 tools/media.py --force

# 从本地已解压的图片目录或 tar.gz 归档离线补齐
python3 tools/media.py --source /path/to/exercises_or_archive.tar.gz

# 自定义下载超时（秒，默认 45）
python3 tools/media.py --timeout 90
```

> 说明：`tools/media.py` 会先校验 `sources/exercises.json` 的 SHA-256 指纹（`sources/sha256.txt`），下载过程中使用临时目录并在结束后自动清理，不修改原始 JPG 编码。

## 构建与校验

```bash
# 静态结构、XML、示例引用与 168 天日历检查
python3 tools/check.py<img width="2172" height="724" alt="1000149108" src="https://github.com/user-attachments/assets/2c9dac3b-4c83-4a67-9b4e-fff29df91fc1" />
<img width="2172" height="724" alt="1000149108" src="https://github.com/user-attachments/assets/dbdd1e7c-1da1-4ff4-a8ab-830bf623fa59" />


# 运行本地单元与 Robolectric 测试
./gradlew :app:testDebugUnitTest

# 构建 Debug APK
./gradlew :app:assembleDebug
```

若修改了 `sources/zh.tsv` 中的中文译名或要点说明，可重新生成内置动作库索引：

```bash
python3 tools/catalog.py build
```

## 目录概览

- `app/`：Android 应用模块（Kotlin + Jetpack Compose UI、本地 SQLite 存储、后台计时服务与测试）
- `app/src/main/assets/`：轻量 JSON 数据（`catalog.json`、`example.json`、`initial_templates.json`、`exercise_media_index.json`）；`exercises/` 由脚本按需生成并被 `.gitignore` 忽略
- `sources/`：动作库原始快照 `exercises.json`、SHA-256 校验值 `sha256.txt` 与中文校对表 `zh.tsv`
- `tools/`：`catalog.py`（生成中文动作库）、`media.py`（拉取与校验示范图）、`plan.py`（生成 24 周精简版计划）、`check.py`（无 Android 依赖的静态校验）

## 离线与隐私说明

- 所有训练数据仅保存在设备本地 SQLite 数据库中，无云端账号体系，不包含广告或第三方跟踪 SDK。
- 示范图数据来源：`yuhonas/free-exercise-db`（Unlicense，固定提交 `583f22e`）。
- 克隆仓库后即使未拉取图片直接编译安装，应用仍可完整使用，示范图位置会平滑显示「暂无示范图」占位，不会卡在加载状态。
<div align="center">

<img width="1200" height="475" alt="GHBanner" src="https://github.com/user-attachments/assets/0aa67016-6eaf-458a-adb2-6e31a0763ed6" />

  <h1>Built with AI Studio</h2>

  <p>The fastest path from prompt to production with Gemini.</p>

  <a href="https://aistudio.google.com/apps">Start building</a>

</div>
