package com.irm.domain.qa

import com.irm.domain.model.LearningEventPayload
import com.irm.domain.model.LookupOpenedPayload
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** QA fixed v2-shaped JSON. Historical database provenance is not asserted. */
class V2PayloadDecodeQaTest {
    @Test fun fixedV2ShapeDecodesThroughStoredPayloadSerializer() {
        val storedJson = """
            {"type":"com.irm.domain.model.LookupOpenedPayload",
             "trigger":"WORD_TAP","dictionaryVersion":"self-authored-fixture-v1",
             "dictionaryHit":false,"rawSurface":"quartzlet",
             "resourceHref":"OEBPS/chapter.xhtml","blockPath":"html[1]/body[1]/p[4]",
             "blockTextOffset":2,"contextBefore":"A ","contextAfter":" glowed quietly.",
             "lexicalResolution":"UNRESOLVED","occurrenceResolution":"UNRESOLVED"}
        """.trimIndent()
        val decoded = Json.decodeFromString(LearningEventPayload.serializer(), storedJson)
            as LookupOpenedPayload
        assertEquals("quartzlet", decoded.rawSurface)
        assertEquals(2, decoded.blockTextOffset)
        assertNull(decoded.resolutionFailureStage)
    }
}
