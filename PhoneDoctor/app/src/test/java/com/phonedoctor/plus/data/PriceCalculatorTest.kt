package com.phonedoctor.plus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceCalculatorTest {
    private fun quote(price: Int) = Quote(
        model = "Test Phone",
        brand = "TestBrand",
        storage = "128 GB",
        launchYear = 2024,
        currentPrice = price,
    )

    private fun calculate(
        price: Int = 100_000,
        ageMonths: Int? = null,
        failedTests: Int = 0,
        physicalNoAnswers: Int = 0,
        modelMatch: Boolean? = null,
    ) = PriceCalculator.apply(quote(price), ageMonths, failedTests, physicalNoAnswers, modelMatch)

    @Test
    fun `opened box is the first and only default deduction`() {
        val result = calculate()
        assertEquals(listOf(20_000), result.deductions.map { it.amount })
        assertEquals(80_000, result.offerPrice)
    }

    @Test
    fun `age six months is free and seven months deducts zero point six percent`() {
        assertEquals(80_000, calculate(ageMonths = 6).offerPrice)
        val seven = calculate(ageMonths = 7)
        assertEquals(listOf(20_000, 480), seven.deductions.map { it.amount })
        assertEquals(79_520, seven.offerPrice)
        assertEquals(80_000, calculate(ageMonths = -10).offerPrice)
        val justBelowCap = calculate(ageMonths = 55)
        assertEquals(listOf(20_000, 23_520), justBelowCap.deductions.map { it.amount })
        assertEquals(56_480, justBelowCap.offerPrice)
    }

    @Test
    fun `age deduction is capped at thirty percent`() {
        val result = calculate(ageMonths = 56)
        assertEquals(listOf(20_000, 24_000), result.deductions.map { it.amount })
        assertEquals(56_000, result.offerPrice)
        assertEquals(result.offerPrice, calculate(ageMonths = 10_000).offerPrice)
    }

    @Test
    fun `failed tests use aggregate stage and cap at thirty percent`() {
        val nine = calculate(failedTests = 9)
        assertEquals(listOf(20_000, 21_600), nine.deductions.map { it.amount })
        assertEquals(58_400, nine.offerPrice)
        assertEquals(56_000, calculate(failedTests = 10).offerPrice)
        assertEquals(56_000, calculate(failedTests = 500).offerPrice)
        assertEquals(80_000, calculate(failedTests = -1).offerPrice)
    }

    @Test
    fun `physical issues use aggregate stage and cap at twenty five percent`() {
        val nine = calculate(physicalNoAnswers = 9)
        assertEquals(listOf(20_000, 18_000), nine.deductions.map { it.amount })
        assertEquals(62_000, nine.offerPrice)
        assertEquals(60_000, calculate(physicalNoAnswers = 10).offerPrice)
        assertEquals(60_000, calculate(physicalNoAnswers = 500).offerPrice)
        assertEquals(80_000, calculate(physicalNoAnswers = -1).offerPrice)
    }

    @Test
    fun `only explicit IMEI mismatch causes five percent deduction`() {
        assertEquals(80_000, calculate(modelMatch = null).offerPrice)
        assertEquals(80_000, calculate(modelMatch = true).offerPrice)
        val mismatch = calculate(modelMatch = false)
        assertEquals(listOf(20_000, 4_000), mismatch.deductions.map { it.amount })
        assertEquals(76_000, mismatch.offerPrice)
    }

    @Test
    fun `all stages apply sequentially with caps`() {
        val result = calculate(ageMonths = 56, failedTests = 10, physicalNoAnswers = 10, modelMatch = false)
        assertEquals(listOf(20_000, 24_000, 16_800, 9_800, 1_470), result.deductions.map { it.amount })
        assertEquals(27_930, result.offerPrice)
    }

    @Test
    fun `rounding is half up at each stage and final nearest ten`() {
        val stageRounding = calculate(price = 312, ageMonths = 7)
        assertEquals(listOf(62, 2), stageRounding.deductions.map { it.amount })
        assertEquals(250, stageRounding.offerPrice)

        val finalTie = calculate(price = 31)
        assertEquals(listOf(6), finalTie.deductions.map { it.amount })
        assertEquals(30, finalTie.offerPrice)

        val catalogueExample = calculate(price = 31_000, ageMonths = 12)
        assertEquals(listOf(6_200, 893), catalogueExample.deductions.map { it.amount })
        assertEquals(23_910, catalogueExample.offerPrice)
    }

    @Test
    fun `skipped and untested results do not count as failures`() {
        CheckupStore.results.clear()
        try {
            CheckupStore.results[1] = TestResult(result = 2)
            CheckupStore.results[2] = TestResult(result = -1)
            CheckupStore.results[3] = TestResult(result = 1)
            CheckupStore.results[4] = TestResult(result = 0)
            assertEquals(1, PriceCalculator.failedCount())
            CheckupStore.results.remove(4)
            assertEquals(0, PriceCalculator.failedCount())
        } finally {
            CheckupStore.results.clear()
        }
    }

    @Test
    fun `zero and negative prices never produce a negative offer`() {
        assertEquals(0, calculate(price = 0, ageMonths = 100, failedTests = 100, physicalNoAnswers = 100, modelMatch = false).offerPrice)
        assertEquals(0, calculate(price = -100).offerPrice)
    }

    @Test
    fun `maximum supported integer price does not overflow`() {
        val result = calculate(price = Int.MAX_VALUE)
        assertTrue(result.offerPrice > 0)
        assertEquals(1_717_986_920, result.offerPrice)
    }
}
