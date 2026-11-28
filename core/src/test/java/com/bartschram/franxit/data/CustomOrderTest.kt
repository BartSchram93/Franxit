package com.bartschram.franxit.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CustomOrderTest {

    @Test
    fun productsComeInYourOrderWithNewOnesFirst() {
        // The Overview's products newest first (8 and 9 added after you arranged 3, 1, 5).
        val products = listOf(9L, 8L, 5L, 3L, 1L)
        assertEquals(listOf(9L, 8L, 3L, 1L, 5L), CustomOrder.apply(products, listOf(3L, 1L, 5L)) { it })
        // A product deleted since is skipped; nothing arranged yet: as they come.
        assertEquals(listOf(1L, 5L), CustomOrder.apply(listOf(5L, 1L), listOf(3L, 1L, 5L)) { it })
        assertEquals(products, CustomOrder.apply(products, emptyList()) { it })
    }

    @Test
    fun aProductIsMovedToWhereItWasDropped() {
        val shown = listOf(1L, 2L, 3L, 4L)
        assertEquals(listOf(4L, 1L, 2L, 3L), CustomOrder.move(shown, 4L, 1L))
        assertEquals(listOf(2L, 3L, 1L, 4L), CustomOrder.move(shown, 1L, 3L))
        assertEquals(shown, CustomOrder.move(shown, 2L, 2L))
        assertEquals(shown, CustomOrder.move(shown, 7L, 2L))
    }

    @Test
    fun theOrderIsKeptAsText() {
        assertEquals("3,1,5", CustomOrder.encode(listOf(3L, 1L, 5L)))
        assertEquals(listOf(3L, 1L, 5L), CustomOrder.decode("3,1,5"))
        assertEquals(listOf(3L, 5L), CustomOrder.decode("3,x,5,"))
        assertEquals(emptyList<Long>(), CustomOrder.decode(null))
    }
}
