package com.phonedoctor.plus.data

/**
 * Pricing v1 (on-device, no server formula settings):
 * the server supplies the catalogue current price. Deductions apply sequentially
 * on the remaining value. First deduction is always the opened-box 20%.
 *  1) Opened box: 20%
 *  2) Age: after 6 months, 0.6% per month, capped at 30% of current value
 *  3) each failed checkup test: 3% of current value, capped at 30%
 *  4) each "No" physical answer: 2.5% of current value, capped at 25%
 *  5) IMEI model mismatch: 5% of current value
 * Skipped / not tested checkups never reduce the offer. No minimum floor.
 */
object PriceCalculator {
    fun apply(
        base: Quote,
        ageMonths: Int?,
        failedTests: Int,
        physicalNoAnswers: Int,
        modelMatch: Boolean?,
    ): Quote {
        val deductions = mutableListOf<Deduction>()
        var remaining = base.currentPrice

        fun applyPercent(label: String, percent: Double) {
            if (percent <= 0.0 || remaining <= 0) return
            val amount = Math.round(remaining * percent).toInt().coerceAtMost(remaining)
            if (amount > 0) {
                deductions += Deduction(label, amount)
                remaining -= amount
            }
        }

        applyPercent("Opened box", 0.20)

        val months = ageMonths ?: 0
        if (months > 6) applyPercent("Age ($months months)", minOf(0.30, (months - 6) * 0.006))

        if (failedTests > 0) {
            applyPercent("$failedTests failed test${if (failedTests == 1) "" else "s"}", minOf(0.30, failedTests * 0.03))
        }
        if (physicalNoAnswers > 0) {
            applyPercent("$physicalNoAnswers physical issue${if (physicalNoAnswers == 1) "" else "s"}", minOf(0.25, physicalNoAnswers * 0.025))
        }
        if (modelMatch == false) applyPercent("IMEI model mismatch", 0.05)

        val offer = Math.max(0, ((remaining + 5) / 10) * 10)
        return Quote(
            model = base.model,
            brand = base.brand,
            storage = base.storage,
            launchYear = base.launchYear,
            currentPrice = base.currentPrice,
            basePrice = base.basePrice,
            offerPrice = offer,
            deductions = deductions,
            ageMonths = ageMonths,
            modelMatch = modelMatch,
            source = base.source,
            updatedAt = base.updatedAt,
        )
    }

    fun failedCount(): Int = CheckupStore.results.values.count { it.result == 0 }
}
