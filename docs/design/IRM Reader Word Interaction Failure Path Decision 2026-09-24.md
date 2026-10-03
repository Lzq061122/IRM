# Reader Word Interaction 失败路径裁决（2026-09-24）

范围：开发组交接 `docs/handoff/2026-09-24-RWI-thin-slice-dev-failure-paths.md` 的 Q1、Q2。本裁决只处理当前主动词点击薄片的失败语义，不改变 `workorders/registry.json` 的派单状态，也不代表整个词点击薄片通过。

## Q1：已取得 raw tap，但会话或事件保存失败

**裁决：本轮保持 `RecordResult.Rejected` 和面板“未保存”的现状；不增加 `factSnapshot`，不建旁路事实表。** F7/F8/F9 不生成 `LOOKUP_OPENED`，也不填造 `sessionId`、`bookId` 或 occurrence。开发组的失败显示自测可用于收口本轮失败路径检查；“点击事实已持久保留”仍是**未达成**的能力，不能据此关闭整个词点击薄片。

理由：调用方在收到 `Rejected` 时已经持有 `RawWordInteraction`；把同一对象再放进返回值不能使它在进程结束后保留。事件数据库写入失败时，依赖同一数据库的旁路表也不能保证成功。另建存储及重投递机制会引入保留期限、隐私删除、会话归属和幂等问题，超出这轮薄片的最小范围。当前至少能如实显示未保存，且没有伪造成功事件，符合 Reader PRD 的失败不得伪装为成功要求。

**后续归属：IRM-024 的失败恢复。** 其设计需分别处理：F7/F8 身份缺失时不创建无法归属的事件；F9 瞬时数据库故障时按规格采用有限内存队列重试；同一次点击重试必须复用 interaction ID / dedupe key；队列耗尽、进程退出及隐私删除的边界必须明确。规格 F2 已要求数据库写失败时有限重试，不能把本轮延期解释成取消该要求。开始投影前只消费确已持久化的事件，不把未保存点击推断成用户未求助。

## Q2：bridge 拒绝调用而无诊断

**裁决：采纳最小本地诊断，列为下一次相关生产改动的非阻塞项。** 对进入 `RawWordTapBridge.onWordTap()` 后被校验或解析拒绝的调用，记录可区分的原因码与一次调用的短标识；限制频率，不记录原始 JSON、surface、上下文、nonce 或整章文字。不得把这条诊断写成学习事件。

诊断只能证明“bridge 收到并拒绝了一次调用”，**不能证明用户真实点击**：EPUB 脚本也可能调用 bridge，而且 F1–F4 在进入 bridge 前就已返回。因此不以诊断计数代替 `isTrusted` 点击或 QA 的独立屏幕目标。单次无效调用不等于整章 bridge 故障；安装或运行层面的 bridge 故障降级、轻提示与本地诊断仍属 IRM-024 的完整验收范围。

## 本轮状态

- Q1 按上述边界裁决后，开发组本轮失败路径检查可收口；已验证的是“失败不显示为已保存、不写假事件”，不是失败事实的持久恢复。
- Q2 不阻塞本轮收口；实施后由 QA 核对原因码、限流和无原文泄漏。
- QA 尚未关闭的词点击用例继续保持未完成；不得启动 `UserWordState` 投影。

依据：`IRM Implementation Specification v0.1.md` F2（JS bridge 失败诊断、数据库有限重试）与 IRM-024 范围；`docs/product/IRM Phase I Reader PRD v0.1.md` §4–§7（失败可诊断且不伪装成功）；`docs/adr/ADR-0006-contract-style.md`（typed failure）；现有 `Results.kt`、`ReaderLookupStore.kt`、`RawWordInteraction.kt` 的实际契约和调用链。
