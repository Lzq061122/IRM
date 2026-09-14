# ADR-0008 导入原子性与去重

- 状态：Accepted（2026-09-14）
- 关联：规格 F2 / G2、IRM-003（schema v1）、IRM-006
- 相关：`app/src/main/java/com/irm/irm/data/publication/BookImporter.kt`

## 背景

IRM-006 的验收项里最容易被"看着对"糊过去的是三条：合法书 READY、重复导入不复制、
损坏书给具体错误。真机上点一遍导入，UI 显示成功，但这三件事都没有被证明：

- 临时文件到底删没删，看不出来；
- 第二次导入到底有没有再复制一份，磁盘上有两个文件也可能被当成"缓存"；
- 落库成功但文件晋升失败（或反过来）时，会留下打不开也删不掉的半本书。

因此本 ADR 把导入流程的每一步顺序固定下来，并规定这些行为必须能被 JVM 单测断言，
而不是留给真机手测。

## 决策

### 1. 一次读完成"复制 + 哈希"

`contentHash` 是**文件字节**的 SHA-256。复制时用 `DigestInputStream` 包住来源流，
读一次同时得到文件与哈希，不读第二遍（EPUB 可能上百 MB，读两遍是实打实的双倍耗时）。

不选"先哈希再复制"：要么缓存整个流（内存风险，规格 F2 明确要求全程流式），要么读两遍。

### 2. 去重查在落库之前

顺序固定为：`复制+哈希 → 按 contentHash 查 → 命中即删临时文件并返回 Duplicate`。
命中时**不**产生第二份正式文件。

contentHash 唯一索引（IRM-003）是这条不变量的最终防线：并发导入同一本书时，
后到者的 INSERT 会被 ABORT，此时再查一次哈希——查得到就是 `Duplicate`（并发抢先），
查不到才是真的失败。绝不把一个唯一约束冲突当"IO 错误"报出去。

### 3. 临时文件与正式文件同目录，`promote` 是同目录 rename

临时文件落在 `filesDir/books/.import-<uuid>.tmp`，与正式文件 `filesDir/books/<bookId>.epub`
同目录，因此 `promote` 是一次同文件系统的 rename——这才是原子的。

rename 失败时**不降级**成"复制一份再删临时文件"：那不是原子操作，中途失败会留下半截书。

### 4. 落库是一个事务，失败要补偿文件

`book` + `chapters` 在 `IrmDatabase.inTransaction` 里同生共死。
若事务失败，必须删除**已经晋升过的**正式文件与封面——否则留下一个库里查不到、
用户也看不见的孤儿文件。

### 5. 删除顺序：先数据库，后文件

先删文件再删库，中途失败会留下"指向不存在文件的书"：打不开、删不掉，是最糟的脏数据。
反过来最坏只是残留一个文件，而且会通过 `DeleteBookResult.fileRemoved = false` 如实上报，
由 IRM-024 的启动清扫兜底。

### 6. `deleteLearningData = false` 靠"外键置 NULL"实现

schema v1 里 `learning_events.book_id` 的外键是 `ON DELETE CASCADE`，
想"删书但保留学习历史"，唯一办法是先把 `book_id / chapter_id / session_id` 置 NULL
（NULL 不参与外键约束），再删书。

因此 `delete(deleteLearningData = false)` 走 `detachEventsFromBook()`，
`DeleteBookResult.deletedEvents` 报 0——历史确实还在，不是删了。

### 7. 导入失败不留 FAILED 行

`ImportStatus.FAILED` 在数据模型里保留，但**导入流程不写入它**：
失败只以 `ImportResult.Rejected(code, message)` 的形式回给 UI。

理由：一条 FAILED 行需要"重试 / 清除"入口才能不变成垃圾，那是 IRM-024 的范围；
MVP 让失败停在当场提示，库里只留成功导入的书，不变量更简单（库里每一行都能打开）。

### 8. 元数据缺失时的取值口径

| 字段 | 缺失/非法时 | 为什么 |
|---|---|---|
| `title` | 用来源文件名 | `Book` 要求书名非空；用文件名不是伪造，是如实标注来源 |
| `language` | `"und"`（未确定） | 绝不填 `en`——那是伪造语种，会让 IRM-013 的英文匹配在错语料上跑 |
| `layout` | `REFLOWABLE` | EPUB 未声明 `rendition:layout` 时规范默认重排；若落到 `UNKNOWN` 会把**所有 EPUB2** 拒之门外 |

### 9. spine 资源存在性必须逐条校验

Readium 解析 OPF 时只记录链接，不校验文件是否真的在容器里。
少了这一步，"spine 引用了不存在的 chapter2.xhtml" 的书会被判成合法书，
直到读者翻到那一章才炸。导入时逐条 `publication.get(link).read()`，
第一个读不到的资源即报 `RESOURCE` 并给出 href。

### 10. `rebuiltWordStates` 恒为 0

熟悉度投影属于 IRM-020。这里刻意不拿"受影响的词数"来冒充重建过——
数字必须对应真实发生的动作。

## 后果

- 优点：导入的每一步失败都能回到"这本书从来没来过"；这些行为有 12 个 JVM 单测覆盖，
  不需要真机就能回归。
- 代价：失败原因不落库，用户离开提示后就查不到历史失败记录（IRM-024 补）；
  删除文件时若失败会残留文件（已通过 `fileRemoved` 上报）。
