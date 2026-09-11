package com.irm.domain.ports

import com.irm.domain.model.DictionaryResult
import com.irm.domain.model.LookupQuery

/**
 * 词典服务（规格 E6）。
 *
 * MVP 只实现 LocalDictionaryService：离线、低延迟、许可可审计。
 * 网络/LLM provider 未来只能作为可选增强，失败必须回退本地，
 * 且发送内容最小化为"当前句 + 选中词 + locale"。
 */
interface DictionaryService {
    suspend fun lookup(query: LookupQuery): DictionaryResult
}
