# test-fixtures/vocabulary（IRM-012 词表导入语料 · QA 独占区）

> 产出：QA 组。**DEV 不得修改本目录任何文件**——尤其 `expectations.json`。
> 依据与手算过程：`docs/qa/IRM-012/testplan.md`；期望汇总：`expectations.json`。
> 所有语料为**自制、无版权内容**（沿用 IRM-004 的自制 CC0 口径）。

## 文件

| 文件 | 用途 | 期望 |
|---|---|---|
| `basic.csv` | 对照组 / 幂等基准 | 5 行全合法 |
| `dup.csv` | 表内重复（含大小写变体） | valid 3 / duplicate 2 |
| `quoted.csv` | 引号内含逗号 / 换行 / 转义引号 | valid 1 / rejected 3 |
| `bad.csv` | 缺 lemma / 前后空格 / 列数异常 | valid 2 / rejected 2（行 1、3） |
| `sample.tsv` | 制表符分隔 + 分隔符嗅探 | valid 3 |
| `bom.csv` | UTF-8 BOM | hasBom=true，首 lemma = `kernel` |
| `crlf.csv` | Windows 换行 | 字段不残留 `\r` |
| `bad-utf8.bin` | 非法 UTF-8 字节 | encodingOk=false，整份拒绝 |
| `tools/gen_large_csv.py` | 生成超上限大表（默认 20001 行） | 超限须明确拒绝 |

## 行号口径（仲裁 A-001，2026-09-16 已应用）

- `totalLines` = **不含表头**的数据记录数；跨物理行的引号字段算 **1 条**记录。
- `RejectedRow.lineNumber` = **物理行号，表头为第 1 行**；跨物理行的记录取**起始行**。
- 实例：`quoted.csv` 的 3 条拒绝落在物理行 **3 / 4 / 6**（物理行 4-5 是同一条记录）；
  `bad.csv` 落在物理行 **2 / 4**。

## 已废弃的生成脚本（仲裁 A-003）

`make_vocab_fixtures.py` 曾是 QA agent 遗留的"fixture 生成器 + 期望 oracle"，
与本目录手写 fixture **口径冲突且 oracle 未实现**（它把 `dup` / `rejected` 恒算为 0）。

已移至 `docs/qa/IRM-012/legacy-make_vocab_fixtures.py` **仅作留档**，
**不得再作为生成源或期望来源**。二选一的完整裁决与实测证据见
`docs/qa/IRM-012/arbitration.md` §A-003。

## 为什么**没有**登记进 `../MANIFEST.json`

`MANIFEST.json` 是 IRM-004 的白名单清单，`FixtureIntegrityTest` 只遍历其中登记项；
因此不登记**不会**破坏既有门禁。QA 第二波在确认 `FixtureIntegrityTest` 对新 category
的处理方式后，再决定是否把本目录纳入 Hash 回归保护——在此之前不做可能让既有测试变红的改动
（`two-group-collaboration.md` §二：不许用半成品污染构建）。

## 版权

全部为 QA 组为本工程手写的短词表样例，无第三方内容。
