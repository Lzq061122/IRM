# IRM 复盘与教训台账

> 每完成一个 Phase 或一轮并行波次，由编排层追加一条。**只记"踩了什么坑 / 根因 / 下轮怎么避免"**，不记流水账。
> 目的：让下一个 Agent 不用重踩同一个坑。

---

## 2026-09-07 — 中文工程路径导致测试全挂

- **坑**：在 `E:\lzq的文件\IRM` 下，Gradle 测试 worker 报 `ClassNotFoundException`，7 个测试类全挂；主源码编译却正常。
- **根因**：工程路径含中文，Gradle 把测试 worker 的 classpath 转成 `file:///E:/lzq%E7%9A%84%E6%96%87%E4%BB%B6/...`，Java 加载不到类。`android.overridePathCheck=true` 只能绕过 AGP 的路径拒绝，**不解决该问题**。
- **避免**：工程必须放纯 ASCII 路径。已迁至 `E:\IRM`。

## 2026-09-07 — GRADLE_USER_HOME 指向 D 盘反复"拒绝访问"

- **坑**：Gradle 在 `D:\dev\gradle-home` 下写 `.tmp` 与 `build-cache-1` 的新文件时报"拒绝访问"，换回 C 盘默认目录后正常。
- **根因**：新建文件被拒，疑似实时防护/权限，非磁盘空间问题（D 盘 160G 可用）。
- **避免**：不设 `GRADLE_USER_HOME`，用默认 `C:\Users\Administrator\.gradle`。

## 2026-09-07 — 凭印象猜 API / 图标名会返工

- **坑**：假设 `Icons.Filled.Bookmark` 存在，编译直接失败。
- **根因**：material-icons-core 只有 49 个图标，没有"书"类。
- **避免**：不确定就先探针核实（列 aar 内容 / 查 registry），不猜。已引入 `material-icons-extended`。

## 2026-09-10 — 工程多副本导致验证无效

- **坑**：`E:\lzq的文件\IRM` 与 `E:\IRM_ascii` 源码完全一致，但工作区那份的 build 产物是从 ascii 拷贝的，lint 报告里写着 `E:\IRM_ascii`——**工作区的测试其实从未真正跑过**。
- **根因**：为绕过中文路径复制了工程，之后两边并行存在且未收敛。
- **避免**：单一真源。已合并到 `E:\IRM` 并删除其余副本；跨目录验证后不要拷回 build 产物。

## 2026-09-12 — "测试全绿"不等于"验收达标"：语料自指陷阱

- **坑**：子 Agent 报告 IRM-011 词形还原 `precision = 1.0 / recall = 1.0`（1393/1393），测试全绿。看起来完美达标。
- **根因**：核验语料构成——49.7% 是 `w==l` 原形（任何实现都对）、23.3% 直接命中 lemmatizer **自己的** `irregular_en.json`、20% 依赖自己的 `base_en.txt`，**仅 7% 需真实规则推理**。拿自己的查表结果当 gold，是自证预言。另有 58 条重复，且无一条难例（歧义词 `saw`、派生词 `unhappiness`、词表外词、专有名词、连字符）。recall 定义也偏弱：gold 出现在候选**任意位置**即算命中，保守还原器返回多候选时必然虚高。
- **避免**：
  1. 评估语料**不得来自被测实现自己的资源表**，必须独立标注。
  2. 语料必须**包含反例与难例**——只放"必然正确"的样本，指标没有判别力。
  3. recall 若按"候选集合包含 gold"计算，必须同时报告**候选平均数量**，否则多候选会虚高。
  4. 子 Agent 报"全绿"时，编排层**必须独立核验统计口径**，不能只看 BUILD SUCCESSFUL。

## 2026-09-10 — AGP 默认 build-tools 版本不受控

- **坑**：AGP 8.7.3 默认去拉 `build-tools;34.0.0` 并触发许可检查，而本机装的是 35.0.0。
- **避免**：在 `libs.versions.toml` 显式锁 `buildTools` 并在 app 模块 `buildToolsVersion` 引用，不让 AGP 猜。
