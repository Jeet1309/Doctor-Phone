package com.phonedoctor.plus.data

import org.junit.Assert.assertEquals
import org.junit.Test

class VariantDetectorTest {
    @Test
    fun `ram rounds physical total to a commercial capacity`() {
        assertEquals("3 GB", VariantDetector.ramLabel(2_662))
        assertEquals("4 GB", VariantDetector.ramLabel(3_788))
        assertEquals("8 GB", VariantDetector.ramLabel(7_782))
        assertEquals("12 GB", VariantDetector.ramLabel(11_674))
        assertEquals("16 GB", VariantDetector.ramLabel(15_565))
        assertEquals("32 GB", VariantDetector.ramLabel(31_744))
    }

    @Test
    fun `storage rounds the data partition to a commercial capacity`() {
        assertEquals("8 GB", VariantDetector.storageLabel(5.0))
        assertEquals("16 GB", VariantDetector.storageLabel(10.0))
        assertEquals("32 GB", VariantDetector.storageLabel(24.0))
        assertEquals("64 GB", VariantDetector.storageLabel(50.0))
        assertEquals("128 GB", VariantDetector.storageLabel(112.0))
        assertEquals("256 GB", VariantDetector.storageLabel(238.0))
        assertEquals("512 GB", VariantDetector.storageLabel(476.0))
        assertEquals("1 TB", VariantDetector.storageLabel(950.0))
    }

    @Test
    fun `unknown capacity is handled without crashing`() {
        assertEquals("2 GB", VariantDetector.ramLabel(0))
        assertEquals("8 GB", VariantDetector.storageLabel(0.0))
        assertEquals("32 GB", VariantDetector.ramLabel(Long.MAX_VALUE / 2))
    }
}
