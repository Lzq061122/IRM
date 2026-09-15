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
- [ ] 按本裁决修订 `expectations.json` 的行号（`bad.csv` 应为物理行 2 / 4；`quoted.csv` 逐条重算）
- [ ] 重写 `testplan.md` §1 的对应两行
- [ ] 处理遗留脚本 `make_vocab_fixtures.py`：要么按本裁决改造后保留（推荐，它能保证 fixture 可复现），
      要么删除——**不得保留口径相反的第二个实现**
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
