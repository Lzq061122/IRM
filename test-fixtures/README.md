# IRM 固定测试语料（IRM-004）

本模块为 IRM 提供**固定、可再分发、覆盖风险点**的测试资产，供 Reader / NLP / bridge
各派单做回归判定。所有内容均为自制原创，许可见 [NOTICE_TEST_DATA.md](NOTICE_TEST_DATA.md)
（CC0）。

## 目录结构

```
test-fixtures/
├── MANIFEST.json          # 每个 fixture 的相对路径 + SHA-256 + category + 预期行为（脚本生成）
├── epub/                  # EPUB 样本（见下表）
├── nlp/                   # NLP golden 标注（见下表）
├── tools/
│   ├── make_fixtures.py   # 生成 EPUB 样本 + MANIFEST.json（仅用 Python 标准库）
│   └── make_nlp_golden.py # 生成 NLP golden + 合并进 MANIFEST.json
├── src/test/kotlin/com/irm/fixtures/
│   ├── FixtureIntegrityTest.kt        # 完整性 / hash / 结构校验
│   └── NlpGoldenConsistencyTest.kt    # NLP golden 偏移自洽校验
└── NOTICE_TEST_DATA.md     # 许可清单
```

## EPUB 样本（epub/）

| 文件 | category | 预期行为 | 说明 |
|---|---|---|---|
| `epub3-reflowable.epub` | epub3 | READY | 合法 EPUB3 重排，2 章原创短篇，含 nav 文档 |
| `epub2-reflowable.epub` | epub2 | READY | 合法 EPUB2，1 章原创田野笔记，含 NCX |
| `fixed-layout.epub` | fixed-layout | **应被拒绝** | EPUB3 + `rendition:layout=pre-paginated`；IRM 仅支持重排书。测试断言预分页标记存在 |
| `complex-markup.epub` | epub3 | READY | 嵌套 span/em/strong、脚注（epub:type=footnote）、跨段落锚点 |
| `corrupt-mimetype-wrong.epub` | corrupt-mimetype-wrong | **应被拒绝** | mimetype 内容非 `application/epub+zip` |
| `corrupt-mimetype-not-first.epub` | corrupt-mimetype-not-first | **应被拒绝** | mimetype 存在但非压缩包首个文件 |
| `corrupt-missing-container.epub` | corrupt-missing-container | **应被拒绝** | 缺少 `META-INF/container.xml` |
| `corrupt-opf-broken.epub` | corrupt-opf-broken | **应被拒绝** | OPF 标签未闭合，XML 解析应失败 |
| `corrupt-spine-missing.epub` | corrupt-spine-missing | **应被拒绝** | spine 引用的 `chapter2.xhtml` 未出现在 zip 中 |

> EPUB 硬约束：`mimetype` 必须是压缩包内**第一个文件**且**不压缩**（ZIP_STORED）。
> 由 `make_fixtures.py` 用 `zipfile.ZIP_STORED` 保证；`FixtureIntegrityTest` 校验。

## NLP golden（nlp/）

每个文件字段：`id`、`description`、`text`（输入）、`sentences`（期望句子，含 start/end
偏移）、`tokens`（期望 token，含 surface/start/end/lemma/pos）。

| 文件 | 覆盖的边缘情况 |
|---|---|
| `apostrophes.json` | 直撇号 `'` 与弯撇号 `’`；contraction（it's、don't）；所有格（children's、James'） |
| `hyphens.json` | 行末断词（re­ported，U+00AD 软连字符应被去掉还原为 reported）；复合词（well-known 一个 token） |
| `abbreviations.json` | 句末缩写 Mr.、e.g. 不应错误断句（整段 3 句） |
| `unicode.json` | 非 ASCII 空格（U+00A0 不换行空格）；重音字母（café、naïve、résumé） |
| `long_sentence.json` | 超长单句（仅末尾一个句号），触发分词/断句 fallback；期望 1 句 |

偏移约定：原文中的软连字符 U+00AD 计入 span，但比较时忽略（`text.substring(start,end)`
去掉 U+00AD 后等于标注的 surface/text）。NBSP（U+00A0）如实计入偏移。

## 如何重新生成

```bash
python tools/make_fixtures.py      # 生成 EPUB + 写入 MANIFEST.json（epub 部分）
python tools/make_nlp_golden.py     # 生成 NLP golden + 合并进 MANIFEST.json
```

## 如何运行测试

```bash
./gradlew :test-fixtures:test
```

测试读取系统属性 `irm.fixtures.root`（由本模块 `build.gradle.kts` 注入）定位根目录，
校验：每个 fixture 存在且 SHA-256 与 MANIFEST 一致；按 category 校验结构；
NLP golden 偏移自洽。

## 后续派单引用方式

- IRM-005 / 009：用 `epub3-reflowable.epub` 等合法样本做打开/抽取基线；用 `fixed-layout.*`
  与 `corrupt-*` 验证拒绝路径。
- IRM-010（分词/断句）：直接以 `nlp/*.json` 的 `text` 为输入、`sentences`/`tokens` 偏移
  为期望输出。
- IRM-011（词形还原）：以 `nlp/*.json` 的 `tokens[].surface → lemma` 为标注基准。
