# IRM-007 「滑不动 + 文字被截断」缺陷诊断报告

<!-- PROMPT META
Name: IRM-007 缺陷诊断报告（Compose 覆盖层吞触摸）
Version: 1.1
Author Role: 验证 Agent (feature-agent)
Model: WorkBuddy
Created: 2026-09-17
Updated: 2026-09-17
Target: 编排层 / IRM-007 修复轮
Scope: 诊断结论与修复方案，不含代码改动
-->

<!-- CHANGE LOG
v1.2 2026-09-19 | model=WorkBuddy | editor=feature-agent | note=**根因更正**：AB 减证实验证明元凶是 ModalNavigationDrawer，而 Box(Modifier.fillMaxSize()) 不是（v1.0/1.1 该判断错误）；补充修复实施与验收结果
v1.1 2026-09-17 | model=WorkBuddy | editor=feature-agent | note=补双方向对照（竖屏+横屏各自独立断言方向）；修正 v1.0 中"未断言方向"的缺陷；记录一处自身误判（截图方向）
v1.0 2026-09-17 | model=WorkBuddy | editor=feature-agent | note=首版：四条证据链 + 根因落点 + 三方案
-->

**性质**：诊断报告（只读产出）。**未改动任何生产代码**。
**触发**：用户真机复验——"把这个文字的一部分截断了，没有显示出来。然后是滑不动的"。
**设备**：小米平板5 `2dc04571` / M2105K81AC / MIUI `V816.0.2.0.TKYCNXM` / API 33。
**结论等级**：**根因已闭环，且已跨方向复核**（竖屏与横屏各自独立断言方向后重测，结论一致）。

> **v1.1 重要更正**：v1.0 的做法**没有在测量前断言屏幕方向**，导致把横屏截图与竖屏 CDP 读数
> 误认为同一状态。v1.1 引入 `cdp_orientprobe.py`，**每次测量前先断言 `cur=<W>x<H>`，
> 不符即拒绝出结论**，并在竖屏、横屏两个方向各做一轮完整复测。结论不变，但适用条件现已明确。

---

## 一、结论（先行）

**触摸到达 `ReaderActivity` 窗口后，被 Compose 覆盖层在其内部命中并消费；事件不再传递给兄弟节点
`FragmentContainerView`，导致 `R2WebView` 永远收不到任何触摸。**
**该结论在竖屏与横屏下均成立，与屏幕方向无关。**

因此：**横向翻页手势全部失效**，而 Readium 的横向分页排版**只能靠手势访问**——
这就是"滑不动"，也是"文字（最后一栏）看不到"的直接原因。

**"文字被截断"不是渲染缺陷，是同一布局缺陷的另一面**：
内容完整渲染在 DOM 里（语义树可见全章 19 段文本，**无丢失**），
但① 顶/底栏以 `align` 覆盖压在正文之上，② 末栏位于视口之外且无法通过手势到达。

---

## 二、证据链

### 证据 1｜下层（WebView）对所有手势无响应 —— **双方向独立复现**

| 观测项 | 竖屏 `cur=1600x2560` | 横屏 `cur=2560x1600` |
|---|---|---|
| 方向断言（测量前） | ✅ 一致 | ✅ 一致 |
| `innerW × innerH`（css px） | 711 × 1095 | 1138 × 668 |
| `column-count` | 1 | 2 |
| `docWidth` | 7822 | 12515 |
| 横滑 右→左 → WebView touch 计数 | **+0** | **+0** |
| 横滑 左→右 → WebView touch 计数 | **+0** | **+0** |
| 竖滑 下→上 → WebView touch 计数 | **+0** | **+0** |
| tap 左 1/3（上一页热区）→ `scrollX` Δ | **0** | **0** |
| tap 右 1/3（下一页热区）→ `scrollX` Δ | **0** | **0** |

**两个方向、两类手势族（swipe / tap）、共 10 次尝试，WebView 侧计数与 `scrollX` 全部为 0 / 无变化。**

### 证据 2｜上层（Compose）对同一手势正常响应 ★ 关键对照组

| 方向 | 操作（精确坐标） | 结果 |
|---|---|---|
| 竖屏 | tap 顶栏返回按钮 | **`ReaderActivity` → `MainActivity`（真的 finish）✅** |
| 横屏 | tap `content-desc="返回书架"` `bounds=[36,101][90,155]` → 中心 `(63,128)` | **`ReaderActivity` → `MainActivity` ✅** |
| 横屏 | tap 顶栏目录按钮 `bounds=[2470,101][2524,155]` | 抽屉可打开（语义树出现目录项）✅ |

⇒ **触摸 100% 到达并送入 Compose**；因此"没收到触摸"不是全局问题，**是分层命中问题**。

> **踩坑记录**：横屏首测误报"Compose 返回按钮未生效" —— 实为**我自己算错坐标**
> （按 `PW*0.025, PH*0.045` 得 `(64,72)`，落在状态栏；正确为 `(63,128)`）。
> **教训：点击类实验必须先用 `uiautomator dump` 取真实 `bounds`，不要按比例估算。**

### 证据 3｜WebView 内 JS 监听器全 0，且已过正控
在 chapter1 DOM 内注册 `touch` / `pointer` 两族监听器（document 捕获 + window 捕获 + body 冒泡）：

- **正控**：手工 `dispatchEvent(new TouchEvent(...))` → 计数递增（竖屏 `ts 1→2`，横屏 `ts 0→1`）
  ⇒ **监听器链路健康，观测手段有效**。
- **真手势**：3 类手势 × 2 方向 → **全部计数器 +0**。
  ⇒ 触摸**确实一个都没到** WebView。

> 正控是本次结论可信的前提：没有它，"读到 0"也可能只是监听器没生效。
> **通则：凡基于"未观测到 X"的断言，必须先给出"观测手段能看到 X"的正控证据。**

> 正控是本次结论可信的前提：没有它，"读到 0"也可能只是监听器没生效。

### 证据 4｜系统层确认已投递到 IRM 窗口
```
logcat MIUIInput:
  [MotionEvent] publisher action=0x0 (DOWN), channel 'bc3963a com.irm.irm.debug/...ReaderActivity (server)'
  [MotionEvent] publisher action=0x1 (UP),   channel 'bc3963a com.irm.irm.debug/...ReaderActivity (server)'
```
⇒ 排除两个替代解释：**不是 MIUI 手势层吃掉**、**不是没投递到 app**。

### 佐证｜对照实验证明 WebView 本身滚动能力完好
CDP `window.scrollTo(600/1200/3000)` → `scrollX` **精确响应**（600/1200/3000），
`documentElement.scrollLeft = 2000` → `scrollX = 2000`，`transform: none`、无 JS 重置回流。
⇒ WebView 未被锁定，**问题纯在触摸分发**。

---

## 三、根因落点（精确到行）

### 3.1 ★ 元凶（AB 减证实验确证）：`ReaderScreen.kt:67` `ModalNavigationDrawer`

> **v1.2 更正**：v1.0/1.1 曾把 `ReaderScreen.kt:83` 的 `Box(Modifier.fillMaxSize())` 列为"主因"。
> **该判断是错的**，已由 AB 减证实验推翻（见 §3.5）：实验版本**完整保留**了 `Box(fillMaxSize)`，
> 触摸照样穿透。真正元凶只有一个 —— `ModalNavigationDrawer`。

其 **scrim 在 closed 态仍是一个铺满且参与 Compose 命中测试的节点**（用于"点遮罩关抽屉"）。
`gesturesEnabled = false` 只禁用拖拽手势，**不关闭 scrim 的命中区域**。

**直接证据（变异检验反向佐证）**：在原版（含 `ModalNavigationDrawer`）下跑防回归测试，
断言"抽屉关着时组合树里不该有目录标题"失败并报出**实测 1 个**节点 ——
证明 closed 态确实把 drawerContent 留在了语义树里。

### 3.2 `Box(Modifier.fillMaxSize())` —— **不是元凶**（已排除）
```kotlin
Box(Modifier.fillMaxSize()) {   // 83 行：铺满，但裸 Box 不消费触摸
    when (state) { ... }
}
```
Compose 只有**声明了 `pointerInput`**（或其封装如 `clickable`）的节点才参与命中测试。
裸 `Box` 即便 `fillMaxSize()` 也不消费事件。AB 实验已实测排除（§3.5）。

> 教训：不要仅凭"它铺满了"就判定它吞触摸 —— 必须实测。
> （§3.1 的 v1.0 判断就是犯了这个错。）

### 3.3 ⚠️ 无效防护：`ReaderActivity.kt:64`
```kotlin
val overlay = ComposeView(this).apply {
    // 阅读态中间是空的：不声明可点击，触摸才能穿透到下面的 WebView。
    isClickable = false        // ★ 这行无效
    ...
}
```

**这行防护无效，注释所声称的机制不成立。** 原因：
- View 的 `clickable` 只影响**该 View 自身** `onTouchEvent` 的返回值；
- Compose 的命中测试走 `AndroidComposeView.dispatchTouchEvent → ComposeRootNode`，
  **完全绕过 View 的 `clickable` 标志**；
- **父 View 不会因为自身 `clickable=false` 就拦截子 View（`AndroidComposeView`）已消费的事件**。

### 3.5 ★ AB 减证实验（决定性，v1.2 新增）

只有"A 版能穿透、B 版不能"这种对照，才能把根因钉到具体组件上。**理论推断不足为凭。**

| 版本 | 改动 | 横滑左→右的 WebView `tm` 计数 | 结论 |
|---|---|---|---|
| **A（实验）** | 去掉 `ModalNavigationDrawer`，**保留** `Box(fillMaxSize)` | **+12 / +14 / +11**（3 次一致） | ✅ 穿透 |
| **B（原版对照）** | 恢复 `ModalNavigationDrawer` | **+0 / +0**（2 次一致） | ❌ 未穿透 |

- 判据选择：**只用"横滑左→右"**（= Readium 的"上一页"手势，当前在第 0 页无法翻页，
  ViewPager 不消费 → 手势必然传给 WebView）。"右→左"会翻页，翻页后 WebView 实例切换，
  旧页面的监听器自然读不到，属**观测假象**，不能作判据。
- 两个版本各跑 2~3 轮，结果 100% 稳定，无一次例外。
- **结论**：差异完全由 `ModalNavigationDrawer` 造成；`Box(fillMaxSize)` 被排除。

### 3.6 修复实施与验收（v1.2 新增）

**改动**：`ReaderScreen.kt` —— 抽屉改为「`TocOverlay` 按需叠加」：
- Ready 态只渲染顶/底两条 bar，外层是裸 `Box`（不消费触摸）；
- 抽屉**只在打开时**进入组合树（`AnimatedVisibility` + scrim `Box.clickable{关闭}` + `ModalDrawerSheet`）；
- 抽屉开着时 `BackHandler` 接管返回键（先关抽屉，不退出阅读器）。

**验收结果**：

| 验收项 | 方法 | 结果 |
|---|---|---|
| 触摸穿透恢复 | CDP 监听器 `tm` 计数 | **+14 / +13**（修复前恒 0）✅ |
| 抽屉能打开 | 点顶栏"目录"，目录项可见 | ✅ |
| 点遮罩关闭 | 点右侧空白后触摸恢复到达 | ✅（关闭后 `tm` +12） |
| 模态拦截正确 | 抽屉开着时触摸**不到达** | ✅（符合模态语义） |
| 返回键行为 | #1 只关抽屉留阅读器、#2 退出 | ✅ 两步均符合预期 |
| 顶栏返回按钮 | tap 后 Activity 退出 | ✅（未为修 A 坏 B） |

**门禁**：
- JVM 单测（debug 口径）：**190 用例 / 0 失败 / 0 错误 / 0 跳过**（与基线 `58f2523` 一致）
- 插桩 reader 包：**OK (10 tests)**（原 9 + 新增防回归 1）
- **变异检验**：还原为原版（`ModalNavigationDrawer`）后，新测试 **FAIL** 并吐真数据
  "实测 1 个" ⇒ 测试确能捕获回归，非假绿

**已知既有失败（与本次改动无关，已独立验证）**：
`VocabularyImportUiTest.happyPath_templateToDelete` 在 AVD 上失败。
用**原版 APK**（MD5 `f01ad6be…`、含 `ModalNavigationDrawer`、新鲜编译）单独跑，
**同样 FAILURES!!!**（同一句 `The component is not displayed!`）⇒ 属既有失败，非本次引入。

### 3.4 View 标志位反证（排除朴素解释）—— **跨方向同构**

**竖屏**（`cur=1600x2560`，内容区 `0,0-1600,2464`）：
```
FrameLayout{d901786} V.E...... 0,0-1600,2464
  FragmentContainerView{5290847} V.E......
    ConstraintLayout{e85874} V.E......
      R2ViewPager{f7909a9} V.ED.....
        CoordinatorLayout{b99319d} V.E...C..
          R2WebView{fa8b0c7} VFED..CL.          ← 自身 clickable 却收不到事件
  ComposeView{9c62612} V.E......                ← 无 C
    AndroidComposeView{58e41ab} VFED.....       ← 无 C
```

**横屏**（`cur=2560x1600`，内容区 `0,0-2560,1504`）：
```
FrameLayout{e63f54c} V.E...... 0,0-2560,1504
  FragmentContainerView{a14c995} V.E......
    ConstraintLayout{e836aaa} V.E......
      R2ViewPager{2ede107} V.ED.....
        CoordinatorLayout{1f0669b} V.E...C..
          R2WebView{8c7615} VFED..CL.           ← 同上
  ComposeView{9811a38} V.E......                ← 无 C
    AndroidComposeView{98a9cde} VFED.....       ← 无 C
```

**两个方向的层级与标志位完全同构**，仅尺寸不同 ⇒ **缺陷与方向无关，是稳定缺陷。**

**Compose 两层都无 `C`（clickable）标志**，所以"Compose 声明为 clickable 因而吞事件"这个
**朴素解释是错的**。真正的消费点在其**内部**（scrim / `Box(fillMaxSize)`）。
> 教训：判定 Compose 是否吞触摸，**不能看 View 的 `isClickable`，只能做往返对照实验**。

**语义树（横屏）补充观测**：
```
android.view.ViewGroup    [0,60][2560,1564]     ← 铺满
android.webkit.WebView    [0,60][2560,1564]     ← WebView 同尺寸
android.view.View         [9,74][117,182]       ← 返回按钮容器（在 WebView 之后，语义上叠在其上）
  content-desc="返回书架"  [36,101][90,155]
```

---

## 四、"文字被截断"的同源解释（**两个方向都成立**）

| 用户观察 | 真因 | 归属 |
|---|---|---|
| 标题上半截被切 | `ReaderTopBar` 以 `align(TopCenter)` 覆盖在 WebView 之上，h1 顶行被压 | 布局覆盖 |
| 右栏文字延到屏幕外 | 横屏 `docWidth=12515` / 竖屏 `docWidth=7822`，**均远大于视口宽**（1138 / 711），末栏在视口外，需横翻 | **同根因** |
| 底部正文被切 | `ReaderBottomBar` 以 `align(BottomCenter)` 覆盖 | 布局覆盖 |
| **滑不动** | Compose 覆盖层独占命中，手势到不了 WebView | **同根因** |

**内容层面无丢失**：`uiautomator dump` 显示全章 19 段文本完整。
⇒ 是**视觉遮挡 + 不可达**，不是**内容丢失**。
（注：`uiautomator dump` 含 ViewPager 预加载页，不能用来判断"当前显示页"，仅用于确认文本完整性。）

> **横屏表现更严重**：横屏 `docWidth=12515` 跨约 11 页（`winWidth=1138`），
> 竖屏 `docWidth=7822` 跨约 10 页（`winWidth=711`）——**两个方向都远超一屏，
> 而两个方向的手势都失效**，因此"内容看不全"在两个方向下都会发生。

---

## 五、修复方案（三选一，供拍板）

### 方案 A｜收敛 Compose 覆盖层的命中区域（**推荐**）
- **Ready 态下不该存在任何铺满且参与 Compose 命中测试的可组合节点** ——
  仅渲染两条 bar（`align` 到 Top/Bottom），中间**真的什么都不放**（即落实原注释的自述意图）。
- `ModalNavigationDrawer` 改为**条件包裹**：仅在需要展示抽屉（或 Loading/Empty/Error 态）时才使用；
  Ready 态不经过它。
- **优点**：直击根因，符合原设计意图（注释已写明"中间不放任何 composable"），改动面小（仅 `ReaderScreen.kt`）。
- **未定项（须在实现时验证）**：`ModalNavigationDrawer` 若从组合树中条件移除，`drawerState` 与
  开合动画会受影响，需要方案权衡（提升 `drawerState`、或让抽屉内容与主内容用不同容器承载）。
  **此项须由修复轮实测确认，报告不预判具体写法。**

### 方案 B｜交换两层叠放次序 / 让 overlay 不覆盖正文
- 保持 Compose 层结构不变，改为把 `overlay` 限制为**上下两条 bar 的两个独立小 `ComposeView`**。
- **优点**：从 View 层物理隔离，Compose 层完全碰不到正文区。
- **风险**：两个 `ComposeView` = 两套 Compose 组合树 + 两套 `collectAsState`，
  架构上更重；且与现有 `ReaderScreen` 单入口设计冲突。**不推荐。**

### 方案 C｜View 层自定义事件穿透（**不建议**）
- 在 `ReaderActivity` 覆写 `dispatchTouchEvent` 或给 overlay 设 `onInterceptTouchEvent`
  手动转发给 `FragmentContainerView`。
- **为什么不建议**：根因在 Compose 内部命中测试，View 层 hack 是**掩盖**而非修复，
  且会引入"什么条件下该转发"的隐式协议，未来极易再次踩坑。

**倾向**：**方案 A**。理由：直击根因、与代码自述意图一致、单文件改动、无架构副作用。
**但需注意**：本缺陷属 IRM-007 范围（registry `files` 含 `feature/reader`），
**但改动生产代码需编排层授权**，且按 `AGENTS.md` §四"只提交已验证的"，
改后须跑通 JVM 单测 + 插桩测试 + 变异检验方可提交（commit 由编排层统一做）。

---

## 六、复现步骤（供修复轮复验）

```bash
# 0. 前置：需自造长章节 EPUB（现有语料最大单章仅 150 词，不足一屏，无判定力）
#    构造物在 .workbuddy/run-logs/long-chapter.epub（6526 词单章）
#    横屏 docWidth=12515（约 11 页）／竖屏 docWidth=7822（约 10 页）
#    导入后书架显示 "Paging Probe"

# 1. ★ 先锁定方向并断言（v1.0 缺这步，导致结论适用条件不清）
adb -s 2dc04571 shell settings put system accelerometer_rotation 0
adb -s 2dc04571 shell settings put system user_rotation 0        # 0=竖屏 1=横屏
adb -s 2dc04571 shell dumpsys window displays | grep -oE "cur=[0-9]+x[0-9]+"
#   竖屏须为 cur=1600x2560；横屏须为 cur=2560x1600。不符则不得继续。

# 2. 打开阅读器（★ 坐标必须取自 uiautomator dump，不要按比例估算）
adb -s 2dc04571 shell am start -n com.irm.irm.debug/com.irm.irm.MainActivity
adb -s 2dc04571 shell uiautomator dump /sdcard/u.xml
# 取 Paging Probe 卡片 clickable 节点的 bounds 中心后 tap
#   竖屏实测 bounds=[36,222][398,765] → 中心 (217,493)
#   横屏实测 bounds=[36,222][369,722] → 中心 (202,472)

# 3. 建 CDP 通道（forward 每次探测前重建）
adb -s 2dc04571 shell cat /proc/net/unix | grep -o "webview_devtools_remote_[0-9]*"
adb -s 2dc04571 forward tcp:9222 localabstract:webview_devtools_remote_<pid>

# 4. 跑方向感知判决（脚本自带方向断言 + 正控）
python .workbuddy/run-logs/cdp_orientprobe.py portrait     # 或 landscape
```

**修复后应观察到（两个方向都要满足）**：
- `cdp_orientprobe.py`：真手势的 **`tm`（touchmove）计数 > 0**（当前恒为 0）；
- tap 左/右 1/3 与横滑 → **`scrollX` 产生非零变化**（当前恒为 0）；
- tap 顶栏返回 → **仍能退出**（不能为修 A 而坏 B）；
- 人工：手指横滑能翻页；顶/底栏不再压住正文首末行。

---

## 七、边界声明（本次未做 / 已知风险）

> **v1.2 状态更新**：本报告的"诊断"阶段已结束，**修复已实施并验收通过**（见 §3.6）。
> 当前 `ReaderScreen.kt` 已是修复版（MD5 `12b9560a…`），**已改动生产代码**。
> 备份在 `.workbuddy/backup/reader-2026-09-19/`（`.orig` 原版 / `.fixed` 修复版）。

- **Loading 瞬时态仍未覆盖**（无稳定捕获手段，**不写成"通过"**）。
- **S2 阅读偏好未开工**：卡 DataStore 未进 `gradle/libs.versions.toml`（编排层独占）。
- **待上报编排层**：
  ① `VocabularyImportUiTest.happyPath_templateToDelete` 在 AVD 上的**既有失败**
     （已用原版 APK 独立验证非本次引入，见 §3.6）；
  ② `scripts/device-prep.ps1` 末尾 `[5/5]` 建议与项目铁律冲突（DEV 不擅自改）。
- **commit 未做**：按 `AGENTS.md` §四，由编排层统一提交；
  body 需带 `Editor-Role: feature-agent` / `Editor-Model: WorkBuddy` / `Editor-WorkOrder: IRM-007`。
- **真机尚未复验**：本轮真机 `2dc04571` 不在线，验收在 AVD `emulator-5554`（API35）完成。
  IRM-007 不在"必须真机"清单（仅 001/005/025），**AVD 验收合规**，但建议补真机复验。
- **设备残留**：真机书架里 `Paging Probe` 一本尚未删除（产品数据，非系统残留）。
- **设备已恢复**：AVD 已装修复版、`forward --remove-all`、`svc power stayon false` 已执行。

### 本次排查过程中的两处自身失误（留档，供后续避免）

1. **v1.0 未在测量前断言屏幕方向** → 把横屏状态的截图与竖屏时的 CDP 读数混为同一状态，
   导致"结论在什么方向下成立"表述不清。**已由 `cdp_orientprobe.py` 的方向断言机制修正，
   并补了竖屏/横屏两轮独立复测。**
2. **横屏首测按屏幕比例估算点击坐标**（得 `(64,72)`，实为 `(63,128)`），
   误报"Compose 返回按钮在横屏下失效"。**实为坐标错误，非产品差异。**
   → **通则：点击类实验必须用 `uiautomator dump` 的真实 `bounds`，不得按比例估算。**

### 关于 `screencap` 方向的一点澄清
本机 `adb exec-out screencap -p` 输出的 PNG 尺寸**跟随当前逻辑方向**
（竖屏 `1600×2560`，横屏 `2560×1600`），**可用于粗判方向**；
但**权威判据是 `dumpsys window displays | grep cur=`**，
因为 `wm size`（`Physical size: 1600x2560`）报的是物理基准，**不随旋转变化**，容易误导。
