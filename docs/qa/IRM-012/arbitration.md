# IRM-012 仲裁记录（arbitration）

> 规则：`_shared/two-group-collaboration.md` §六。只有编排层能裁决，DEV 与 QA 都不能自封裁判。

## A-001 — `totalLines` 与 `RejectedRow.lineNumber` 的口径冲突

**状态**：已裁决（缺明确规格口径，标注"待规格 confirm"）

**冲突来源**（两处并存，必须统一，否则同一份 expectations 会给出两套数）：

| 来源 | totalLines | lineNumber |
|---|---|---|
| QA 组（编排层代行，`testplan.md` §1 + `expectations.json`） | 不含表头的数据记录数 | **逻辑记录序号**（从 1 计数据记录） |
| QA agent 遗留脚本 `test-fixtures/vocabulary/make_vocab_fixtures.py` 文档串 | 1 表头 + N 逻辑行 | **物理行号**（表头为第 1 行） |

**双方论据**
- 逻辑记录序：记录才是导入单位；跨行引号字段按物理行号会指向字段中间。
- 物理行号：用户拿着报错要回到 Excel / 编辑器里去找，**那里显示的是物理行号**。

**裁决（依据 $\|六级判据优先级$ 前四项均无明文，按"用户可执行性"判）**

1. `totalLines` = **不含表头的数据记录数**（维持 QA 组原裁定）。
   依据：`ImportPreview` 同时给 `totalLines / validCount / rejected`，三者须自洽；
   预览页给用户看的"共 N 行"指的是**词条**数量，表头不是词条。
2. `RejectedRow.lineNumber` = **物理行号，表头为第 1 行**；对跨物理行的引号记录，
   取其**起始物理行**。
   依据：验收红线要求"行级错误**可见**"，可见 = 用户能照着数字在原文件里找到那一处；
   逻辑记录序在含多行字段的文件里与编辑器行号错位，用户找不到。
3. `ImportPreview` 若还需"第几条记录"，应另行加字段，**不得复用 lineNumber**。

**后续动作**（QA 第二波执行，编排层复核）
- [x] 按本裁决修订 `expectations.json` 的行号 —— **2026-09-16 已完成**（编排层）。
      实测物理行号（`cat -n` 核对）：`bad.csv` = 2 / 4（与预判一致）；
      `quoted.csv` = **3 / 4 / 6**（原预判"逐条重算"，实测第 3 条是跨物理行 4-5 的记录，取起始行 4，
      第 4 条落在物理行 6，非 5）。`dup.csv` / `bad.csv` 的 notes 同步改为物理行号。
      `totalLines` 未变（跨物理行字段仍算 1 条记录）。JSON 已校验合法。
- [x] 重写 `testplan.md` §1 的对应两行 —— **2026-09-16 已完成**（编排层）。
      改了 `lineNumber` 裁定行；同步修了用例矩阵里两处旧口径：
      QA-005 `quoted.csv` 行 2/3/4 → **物理行 3/4/6**；QA-006 `bad.csv` 行 1/3 → **物理行 2/4**。
      **顺带抓到一个真笔误**：QA-008 原写 `bom.csv` 首条 lemma = `abandon`（与 `basic.csv` 串了），
      实测 fixture 与 `expectations.json` 均为 **`kernel`** —— 已修正并留痕。
      该笔误若未被发现，会让 QA-008（P0）永远跑不通或被误判为实现 bug。
- [x] 处理遗留脚本 `make_vocab_fixtures.py` —— **已裁决，见 A-003**（结论：移出 QA 独占区留档，不保留）
- [ ] 在 registry 的 IRM-012 note 记一行"此口径待规格明文确认"

## A-002 — DEV 越界修改 `IrmDatabase.kt`

**状态**：已裁决，**P3**，DEV 第二波修复

- **事实**：DEV 修改了禁止区的 `app/src/main/java/com/irm/irm/data/local/db/IrmDatabase.kt`，
  diff 仅一处 —— 把 `inTransaction` 的 KDoc 从英文改成中文。无语法或结构变更。
- **依据**：`two-group-collaboration.md` §二「禁止触碰」+ `dev-workorder.md` §2。
- **裁决**：功能无影响、未动 schema/实体，**降级为 P3（不阻断）**；
  但"改了非授权文件"本身必须留痕。允许保留这个 KDoc 改动（中文 KDoc 与工程其余部分一致），
  由 DEV 在第二波的第一个 commit 里显式声明该文件改动。
- **纪律重申**：任何对 `IrmEntities.kt` / `IrmDatabase.kt` / `app/schemas/**` 的**结构性**修改
  （加列、加 migration、改 `@Database` 注解）一律退回重做，不留商量余地。

## A-003 — 遗留脚本 `make_vocab_fixtures.py` 与手写 fixture 二选一

**状态**：已裁决 —— **保留手写 fixture 为唯一真源；脚本移出 QA 独占区留档，不得再作为生成源**

**背景**：A-001 曾"推荐改造后保留"脚本（理由：保证 fixture 可复现）。本轮实测后**推翻该推荐**。

**实测证据**（2026-09-16，编排层在 `/tmp/vocab-before` 备份后原地执行脚本）

1. **脚本的 oracle 是坏的** —— 它把自己声明的裁决（去重、拒绝）算成了 0：

   | 脚本自报 | 脚本输出 | README / testplan 手算期望 | 结论 |
   |---|---|---|---|
   | `duplicates.csv` | `dup=0 rejected=0` | `dup.csv` 应为 dup=2 | ❌ 去重未实现 |
   | `missing_lemma.csv` | `rejected=0` | `bad.csv` 应为 rejected=2 | ❌ 拒绝未实现 |
   | `quoted.csv` | `valid=3 rejected=0` | 应为 valid=1 / rejected=3 | ❌ 全错 |

   一个 `rejected` 恒为 0 的 oracle，若被当作期望来源，会让**所有拒绝类用例退化成永绿**。

2. **它制造了第三套口径**：产出 16 个文件，命名（`tsv.tsv` / `illegal_utf8.csv` / `line_endings.csv` …）
   与 README 登记的 8 个（`bad.csv` / `bad-utf8.bin` / `crlf.csv` / `dup.csv` / `sample.tsv` …）**无一对应**。

3. **它污染了既有真源**：执行后覆盖了 `basic.csv` / `bom.csv` / `quoted.csv` 三个字节级 fixture，
   并**覆盖 `expectations.json`**（手算期望）。已从备份完整回滚并 `diff -rq` 验证 IDENTICAL。

**裁决**

- 唯一真源 = `test-fixtures/vocabulary/` 下**手写 fixture + 手算 `expectations.json`**（与 `testplan.md` 一一对齐，
  且 DEV 侧真 Room 用例已按其通过）。
- `make_vocab_fixtures.py` → 移至 `docs/qa/IRM-012/legacy-make_vocab_fixtures.py`（本目录），
  **仅作留档**：记录"曾存在过一个相反的口径"，供追溯。它不在 `test-fixtures/` 下，不参与任何门禁，不被任何测试引用。
- **不再走"改造后保留"路线**：修复它等于重写一个 oracle，成本高于收益——
  8 个小 fixture 的可复现性由**字节级 fixture + `.gitattributes`（`*.bin binary` / `*.csv -text`）+ git 版本控制**保证，
  不依赖生成脚本。

**教训（沉淀到 `_shared/lessons-log.md`）**

- **"脚本可复现"不等于"脚本可信"**：一个能跑通、注释写得像模像样的 oracle，
  可能核心逻辑根本没实现。**未与手算期望对拍过的 oracle，一律不得充当期望来源。**
- **在真源目录里原地跑未经验证的生成脚本 = 拿真源赌博**。正确姿势：先备份 → 输出到**隔离目录** → 对拍 → 再决定是否覆盖。
  本次因先做了备份才得以无损回滚。
