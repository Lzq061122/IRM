# IRM-012 开发组（DEV）派单书

> 用途：**额度/会话恢复后可直接据此派发 DEV agent**，不必重建上下文。
> 协作规矩见 `_shared/two-group-collaboration.md`（首次派 DEV/QA 双组并行，2026-09-16 起生效）。
> 派单状态唯一权威：`workorders/registry.json`（**DEV 不得修改**）。

## 1. 派单信息

- **ID / 标题**：IRM-012 Versioned Vocabulary List Import（Phase 2）
- **为什么现在做**：IRM-013 的依赖是 009/010/011/**012**，前三者已 DONE，**012 是当前唯一真实前置**；012 完成即解锁 013 → 014 → 016。
- **规格原文**：`IRM Implementation Specification v0.1.md` 第 1013–1038 行。
- **Goal / Scope / Non-Scope / Acceptance / Tests / DoD / Risk**：见规格原文，**不要转述**。
- **冻结契约**（改签名即返工）：`core/domain/src/main/kotlin/com/irm/domain/ports/VocabularyListRepository.kt`
  （`previewImport` / `commitImport` / `setEnabled` / `delete` 四方法）。
- **结果类型**（已存在，直接用）：`ImportPreview`, `ImportSummary`, `RejectedRow`, `DeleteListResult`（`model/Results.kt`）、
  `VocabularyImportSource`（`model/Observations.kt`）、`LearningDataPolicy`, `VocabularyListSourceType`（`model/Enums.kt`）、
  `VocabularyEntry.create(...)`（`model/Vocabulary.kt`）。
- **QA 已产出**（**必读，你的实现要能被它验证**）：`docs/qa/IRM-012/testplan.md`、
  `docs/qa/IRM-012/contract-checklist.md`、`test-fixtures/vocabulary/**`（含 `expectations.json` 人工期望）。

## 2. 写入边界

**DEV 独占**：
- `app/src/main/java/com/irm/irm/data/vocabulary/**`
- `app/src/main/java/com/irm/irm/feature/vocabulary_import/**`
- `app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt` 中 **`VocabularyDao` 接口的新增方法**（仅此一处）

**禁止触碰**（违反即返工）：
- `app/build.gradle.kts`、`settings.gradle.kts`、`gradle/libs.versions.toml`、`gradle.properties`、`workorders/registry.json`（编排层独占）
- `core/domain/**`、`core/text-processing/**`（domain 纯度红线，`DomainPurityTest` 拦截）
- `data/local/db/IrmEntities.kt`、`IrmDatabase.kt`、`IrmDatabaseFactory.kt`、`app/schemas/**`
  → **不加 migration、不改 schema**：所需列全部已存在。真需要改 schema 就**停下来回报**。
- **QA 独占区**：`test-fixtures/vocabulary/**`、`docs/qa/IRM-012/**`、`app/src/{test,androidTest}/.../vocabulary/qa/**`
  → 尤其**不许改 `expectations.json` 来迁就实现**。

## 3. 硬约束（逐条必须落实）

| # | 约束 | 依据 |
|---|---|---|
| 1 | 只支持 **UTF-8**；BOM 剥掉并置 `hasBom=true` | 规格 Risk 段 |
| 2 | 非法 UTF-8 → `encodingOk=false`，处理见 testplan 裁定 T-4（**不许静默跳过**） | 规格 Acceptance① |
| 3 | `lemma` 必填；可选 `gloss_zh,pos,rank`；行级错误进 `RejectedRow(lineNumber, raw, reason)`，**行号需与源文件行号一致** | 规格 Implementation Notes |
| 4 | 同一文件内重复 lemma（规范化后）→ `duplicateCount`，合并为一条 | 规格 Scope「重复合并」 |
| 5 | **源 hash 幂等**：同 list 同 `sourceHash` 再导入 → `ImportSummary.idempotent=true`，**不新建 revision、不重复插 members**（revisions 有唯一索引 `(list_id, source_hash)`） | 规格 Implementation Notes / Acceptance② |
| 6 | **revision 不覆盖历史**：新建 revision（number = 该 list max+1）+ members + 更新 `active_revision_id`，旧数据一律不动 | 规格 Acceptance③ / E5 |
| 7 | **entry 共享**：落库前**先查再插**复用已有 entry（唯一索引 `(language, normalized_lemma, entry_type)`，不许靠 ABORT 兜）；删词表**不删 entry**（外键无 CASCADE） | IRM-003  schema 约束 |
| 8 | revision + members + active_revision_id **同事务**；失败不留半成品 | 规格 Tests「事务 rollback」 |
| 9 | 大表：明确上限（建议 2 万行，见裁定 T-15），超限拒绝并给可读原因，**不许 OOM / 静默截断** | 规格 Tests「大表」 |
| 10 | `delete(listId, policy)`：`KEEP_HISTORY` 保留学习数据、`DELETE_RELATED_LEARNING_DATA` 清除；两者都必须级联删 members/revisions 但保留 entry | `LearningDataPolicy` 语义 |
| 11 | 解析/编排层**不得依赖 Android**，否则 JVM 单测跑不了 | 同 `ImportPorts.kt` 风格 |

MVP 只支持 `VocabularyEntryType.SINGLE_WORD`（MWE 属 Non-Scope）。

## 4. 切片划分（按此交接，QA 才能中途介入）

| 切片 | 内容 | 交接物 |
|---|---|---|
| S1 | CSV/TSV 解析器（含引号、分隔符嗅探、BOM、编码判定、行号） | `.workbuddy/handoff/IRM-012-dev-S1.md` |
| S2 | 导入编排（预览统计、重复合并、rejected 收集、sourceHash） | `...-S2.md` |
| S3 | Room 落库（VocabularyDao 新方法、revision 事务、幂等、删除策略） | `...-S3.md` |
| S4 | UI（预览/提交/列表/启用禁用/删除）+ 导航与 AppContainer 装配 | `...-S4.md` |

**每片自检后才交接**，DEV 不要停等 QA；QA 测上一片。

## 5. DEV 自检命令（实测可用，Git Bash）

```bash
export PATH="/usr/bin:/bin:$PATH"                  # 必须，否则 coreutils 找不到
export JAVA_HOME="D:/dev/jdk17"; export ANDROID_HOME="D:/dev/Android/Sdk"
cd /e/IRM
./gradlew :app:testDebugUnitTest --rerun :app:lintDebug --console=plain
export ANDROID_SERIAL="emulator-5554"              # AVD 已在后台常驻
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain && bash scripts/run-instrumented-tests.sh
```

- 门禁只看：逐类 `app/build/test-results/**/TEST-*.xml` 的 `failures/errors=0` 且 **mtime 落在同一运行窗口**；设备门禁只认脚本末尾 `OK (N tests)`（`INSTRUMENTATION_CODE: -1` 不是成功标志）。
- 不要用裸 `test` / `check`（release 变体会编译失败，`HANDOFF.md` 坑 17）。

## 6. DEV 回报格式（≤400 字）

1. 文件清单（绝对路径）+ 每个 public 类型一句话接口说明（前置/后置/**错误行为**）
2. 逐切片自检数字（几类几例、variant、mtime 窗口、lint Exit code、设备门禁 `OK (N tests)` 原文）
3. **自行拍板的假设**（每条一行 + 理由）
4. **未验证 / 未实现**清单（不许含糊）
5. 与 QA 期望不符之处 → 列出，走仲裁，**不得自行修改 QA 的期望**

## 7. 提交

`feat(IRM-012): <主语> <做了什么>`，commit body 末尾三行：

```
Editor-Role: feature-agent
Editor-Model: <实际模型>
Editor-WorkOrder: IRM-012
```

一个 commit = 一个语义单元；未跑到全绿不进 commit。
