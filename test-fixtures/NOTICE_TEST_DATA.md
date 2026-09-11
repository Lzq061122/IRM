# IRM 测试数据许可声明（NOTICE_TEST_DATA.md）

本文件说明 `test-fixtures/` 目录下全部测试资产的来源与许可状态。

## 总览

IRM-004（Fixed EPUB and NLP Test Corpus）的全部 fixture 均为 **IRM 项目自制**，
用于固定测试与回归判定，不包含任何第三方或商业版权内容。

| 类别 | 位置 | 来源 | 许可 |
|---|---|---|---|
| EPUB 样本（合法 / 损坏 / fixed-layout / 复杂 markup） | `test-fixtures/epub/*.epub` | IRM 项目原创编写 | CC0 1.0（公有领域奉献） |
| NLP golden 标注 | `test-fixtures/nlp/*.json` | IRM 项目原创编写 | CC0 1.0 |
| 生成脚本 | `test-fixtures/tools/*.py` | IRM 项目原创编写 | 与工程主许可一致（Apache-2.0） |
| 清单 | `test-fixtures/MANIFEST.json` | 由脚本生成 | CC0 1.0 |

## 许可状态

- **全部文本内容（EPUB 正文、NLP 例句）均为项目成员原创**，未复制任何受版权保护的
  书籍、文章或其他作品。例句为短小、互不相关的原创英文片段（如虚构短篇、田野笔记、
  语法示例），仅用于覆盖分词/断句/词形还原的边缘情况。
- 各 fixture 以 **CC0 1.0 Universal** 奉献至公有领域：任何人可自由使用、修改、再分发，
  无需署名或许可通知。如项目后续需要，亦可按主工程许可（Apache-2.0）使用。
- **无任何第三方版权内容**：未嵌入字体、图片、商业词典或受保护语料。fixed-layout
  样本中的 SVG 图形（太阳系示意）亦为程序生成的几何图形，无版权依赖。

## 再分发说明

这些 fixture 设计为「小而可读、可再分发」，以便后续派单（IRM-005/009/010/011 等）
直接引用同一固定对象做回归判定。修改任何 fixture 后必须重新运行
`tools/make_fixtures.py` 与 `tools/make_nlp_golden.py` 以更新 `MANIFEST.json` 中的
SHA-256，否则完整性测试会失败。

## 红线

严禁向本目录引入任何来源不明或受版权保护的内容。若必须新增真实书籍片段用于测试，
须先确认其许可（如公版 / 明确授权）并在本文件登记。
