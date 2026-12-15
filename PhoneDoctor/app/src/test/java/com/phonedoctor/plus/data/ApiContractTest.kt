package com.phonedoctor.plus.data

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiContractTest {
    @Test
    fun `actual catalogue response deserializes and prices locally`() {
        val quote = Gson().fromJson(
            """{"model":"iPhone 13","brand":"Apple","storage":"128 GB","ram":"4 GB","launchYear":2021,"currentPrice":31000,"updatedAt":null}""",
            Quote::class.java,
        )
        assertEquals(31_000, quote.currentPrice)
        assertEquals("4 GB", quote.ram)
        assertNull(quote.updatedAt)
        assertEquals(24_800, PriceCalculator.apply(quote, null, 0, 0, null).offerPrice)
    }
}
