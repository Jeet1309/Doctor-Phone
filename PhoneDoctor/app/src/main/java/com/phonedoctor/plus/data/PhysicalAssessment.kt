package com.phonedoctor.plus.data

import android.content.Context

data class PhysicalAssessmentRecord(
    val imeiChecksumValid: Boolean,
    val answers: List<Boolean>,
    val ageMonths: Int? = null,
    val modelMatch: Boolean? = null,
)

object PhysicalAssessmentStore {
    private const val PREFS = "pd_physical_assessment"
    private const val IMEI_VALID = "imei_checksum_valid"
    private const val ANSWER_PREFIX = "answer_"
    private const val MODEL_MATCH = "model_match"
    private const val AGE_MONTHS = "age_months"

    data class AgeOption(val label: String, val months: Int)
    val ageOptions = listOf(
        AgeOption("3 months", 3),
        AgeOption("6 months", 6),
        AgeOption("1 year", 12),
        AgeOption("2 years", 24),
        AgeOption("4 years", 48),
    )

    val questions = listOf(
        "Both SIM cards working?",
        "No finance lock? (Select Yes if there is no finance lock)",
        "Device is not bent",
        "Screen free of damage, cracks or chipping",
        "Screen has no lines, dots, ghost images or flicker",
        "Display is original",
        "Screen is not loose",
        "Body is free of damage or cracks",
        "Camera image has no spots, blur or blank areas",
        "Battery health is more than 85%",
        "Body is free of major dents",
        "Screen has no major scratches",
        "Camera glass is undamaged",
        "No body parts are missing",
        "Device is still under warranty (less than 9 months)",
        "Device is free of minor scratches on screen and body",
        "Original brand box is available",
    )

    fun isValidImei(value: String): Boolean {
        if (value.length != 15 || value.any { !it.isDigit() }) return false
        val sum = value.reversed().mapIndexed { index, char ->
            var digit = char.digitToInt()
            if (index % 2 == 1) {
                digit *= 2
                if (digit > 9) digit -= 9
            }
            digit
        }.sum()
        return sum % 10 == 0
    }

    fun save(context: Context, imei: String, answers: List<Boolean>, ageMonths: Int?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putBoolean(IMEI_VALID, isValidImei(imei))
            if (ageMonths != null) putInt(AGE_MONTHS, ageMonths) else remove(AGE_MONTHS)
            questions.indices.forEach { index -> putBoolean(ANSWER_PREFIX + index, answers[index]) }
        }.apply()
    }

    fun saveLookup(context: Context, modelMatch: Boolean?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(MODEL_MATCH, when (modelMatch) { true -> 1; false -> 0; null -> -1 })
            .apply()
    }

    fun clearLookup(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(MODEL_MATCH).apply()
    }

    fun read(context: Context): PhysicalAssessmentRecord? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(IMEI_VALID)) return null
        return PhysicalAssessmentRecord(
            imeiChecksumValid = prefs.getBoolean(IMEI_VALID, false),
            answers = questions.indices.map { prefs.getBoolean(ANSWER_PREFIX + it, false) },
            ageMonths = if (prefs.contains(AGE_MONTHS)) prefs.getInt(AGE_MONTHS, 12) else null,
            modelMatch = if (!prefs.contains(MODEL_MATCH)) null else when (prefs.getInt(MODEL_MATCH, -1)) {
                1 -> true
                0 -> false
                else -> null
            },
        )
    }
}
