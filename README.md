# JiCalc

**All-in-One Calculator** — 任意精度、单位量纲校验、歧义容错与可追溯的 Android 科学计算工作台。

## 核心模块

- **主计算器**：`BigDecimal` / `Rational` 高精度混合内核，支持中文传统万进大数与小数、游戏后缀预设、物理单位量纲检查与歧义确认。
- **函数图像**：直角 / 极坐标 / 参数方程绘图、缩放平移、间断点识别、切线与定积分阴影。
- **数值列表**：多列数据表、列公式、`map`/`filter`/`reduce`、单位列校验与 CSV 导入导出。
- **拟合与插值**：线性 / 多项式 / 指数 / 对数 / 幂 / Huber 稳健拟合（含 R²、RMSE、残差分析）及三次样条插值。
- **科学求解**：方程求解、数值微积分、矩阵运算、概率分布与蒙特卡洛模拟、进制与素数。
- **领域与生活工具**：单位注册表与自定义单位包、物理常数、离线/在线汇率、贷款/IRR、农历与亲戚称呼推理。
- **技术与沙箱脚本**：中文金额大写、Hash/UUID/正则/JSON/二维码、IPv4 子网与 GPS 距离、纯数学沙箱批处理脚本（支持嵌套 `for` 循环与安全步数上限）。
- **可选 AI 转译官**：默认关闭，仅负责将自然语言或图片拆解为标准表达式/CSV，最终结果均由本地高精度内核验算。

## 云端构建（GitHub Actions）

项目已配置 [.github/workflows/android-ci.yml](.github/workflows/android-ci.yml)，在推送到 `main` 分支、发起 PR 或手动触发（支持选择是否先跑单元测试）时会自动执行：

1. 环境准备：JDK 21 + Android SDK Platform 37 + Gradle 缓存 + Robolectric 依赖缓存
2. 校验与构建：`./gradlew :app:testDebugUnitTest` 与 `:app:assembleDebug`
3. 正式打包（配置 Secrets 时自动启用）：开启 R8 混淆与资源裁剪，执行 `:app:assembleRelease :app:bundleRelease`
4. 产物上传：
   - Actions Artifacts：`JiCalc-debug-apk`、`JiCalc-unit-test-reports`（及配置签名后的 `JiCalc-release-apk`、`JiCalc-release-aab`）
   - 滚动预发布 Release：`ci-latest`（非 PR 事件下自动同步最新 APK/AAB）

### 签名说明

- **Debug 构建**：若根目录存在 `debug.keystore` 则使用自定义配置，否则自动回退到 AGP 默认 debug keystore，无需额外配置即可在云端构建。
- **Release 构建**：在仓库 `Settings -> Secrets and variables -> Actions` 添加以下 Secrets 即可自动构建正式签名 APK 与 AAB：
  - `UPLOAD_KEYSTORE_BASE64`（上传证书的 Base64 内容）
  - `STORE_PASSWORD`
  - `KEY_PASSWORD`
  - `KEY_ALIAS`（可选，默认 `upload`）

## 隐私与安全

- 用户在 AI 模块中填写的 API Key 存储在本地 DataStore（`datastore/axiom_presets.preferences_pb`），已通过 `backup_rules.xml` 与 `data_extraction_rules.xml` 排除在系统自动备份和设备迁移之外。
- 沙箱脚本仅允许纯数学运算，禁用网络、文件系统与系统调用，并受总步数上限（2000 步）保护。
