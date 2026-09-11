package com.irm.irm

import com.irm.irm.ui.IrmDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IrmDestinationTest {

    @Test
    fun `默认入口是书架`() {
        assertEquals(IrmDestination.LIBRARY, IrmDestination.DEFAULT)
    }

    @Test
    fun `每个入口都有唯一 route`() {
        val routes = IrmDestination.entries.map { it.route }
        assertEquals(routes.size, routes.toSet().size)
    }

    @Test
    fun `route 可反查入口`() {
        IrmDestination.entries.forEach { destination ->
            assertEquals(destination, IrmDestination.fromRoute(destination.route))
        }
        assertNull(IrmDestination.fromRoute("unknown"))
        assertNull(IrmDestination.fromRoute(null))
    }
}
