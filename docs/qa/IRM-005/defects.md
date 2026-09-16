# IRM-005 L1 缺陷与证据缺口台账

日期：2026-09-16。对应 [report.md](E:/IRM/docs/qa/IRM-005/report.md) 与冻结基准。本轮只做架构审计，未修改实现、未运行新用例；以下条目未因文档写成而关闭。状态仅属于本缺陷记录，不改变 workorders/registry.json。

| ID | 等级 | 模块 / 分类 | 复现或核查步骤 | 证据 | 期望 vs 实际 | 状态 |
|---|---|---|---|---|---|---|
| L1-005-001 / F01 | P1 | 005→014 / CONTRACT DEFECT | 对照 A1 如何选触摸点、如何定义 EXACT；检查重复上下文解析字段 | [A1](E:/IRM/app/src/androidTest/java/com/irm/irm/spike/Irm005AcceptanceTest.kt:162)、[locator](E:/IRM/app/src/debug/java/com/irm/irm/spike/Irm005Words.kt:72) | 期望认证正确正文 occurrence；实际只在被测装饰自身位置核同 ID。错位但同 ID 仍通过属于静态可构造盲区，未宣称已真机复现 | Open；V01 后复审 |
| L1-005-002 / F02 | P1 | 005 / CONTRACT DEFECT | 用 run1/2 的 high-risk per-book 重算，与派单既定门槛及 §8.4 比较 | [run1](E:/IRM/.workbuddy/run-logs/run1-report.txt:33)、[run2](E:/IRM/.workbuddy/run-logs/run2-report.txt:33)、[宽松解释](E:/IRM/docs/spikes/IRM-005.md:244) | 期望 N=32 的 ≥98%；实际两轮 93.75% 后采用宽松 GO，未见独立口径变更决策 | Open；明确支持域/门槛与验证后复审 |
| L1-005-003 / F02 子项 | P1 | 005 / CONTRACT DEFECT | 追踪 NOT_PROBED 到 accuracy 分母、反向控制 MISMATCH 到 correctRejections | [分母](E:/IRM/app/src/debug/java/com/irm/irm/spike/Irm005TapTally.kt:126)、[反向控制](E:/IRM/app/src/debug/java/com/irm/irm/spike/Irm005TapTally.kt:180) | 期望固定分母、明确拒绝；实际漏测排除、错目标可算拒绝。本次无漏测、控制全EXACT，未影响已报数字 | Open；计账口径回归后复审 |

上述 P1 指当前契约/验收不符合要求，不声称已发生真实学习数据 P0 污染。历史软连字符错 id 与跨块控制失败已在 F01/F02 引用；未经根因实验，不另造一个 Readium 内部实现缺陷编号。

## EVIDENCE GAP（不冒充已复现缺陷）

| ID | 范围 | 缺少事实 | 最小证据 | 状态 |
|---|---|---|---|---|
| EG-005-01 | 005/009/014 | 正确 occurrence 与重排稳定性 | V01，独立正文目标、歧义拒绝、重排前后对应 | Open |
| EG-005-02 | 014/016 | 连续可见性、资源/实例失效及可信输入消费 | V02；正式规格已安排此生产边界，不能据 spike 未实现而判当前生产错误 | Open |
| EG-005-03 | 005/014 | A5 链接、复制/自然阅读、内存与端到端成本 | V03；原有 A5/A7 开工前置继续有效 | Open |
| EG-005-04 | 005 验收 | 历史源码/APK hash 完整绑定、支持域变更授权 | 下轮同次版本材料；显式产品决定，保留历史失败 | Open |

跨审计问题及安全继续/暂停边界见 report.md §7、§9；本轮不关闭别组既有缺陷、不自动派修复单。
