package com.phonedoctor.plus.data

import android.content.Context

data class PhysicalAssessmentRecord(
    val imeiLastFour: String,
    val imeiChecksumValid: Boolean,
    val answers: List<Boolean>,
    val lookupBrand: String = "",
    val lookupModel: String = "",
    val lookupSource: String = "",
)

object PhysicalAssessmentStore {
    private const val PREFS = "pd_physical_assessment"
    private const val LAST_FOUR = "imei_last_four"
    private const val IMEI_VALID = "imei_checksum_valid"
    private const val ANSWER_PREFIX = "answer_"
    private const val LOOKUP_BRAND = "lookup_brand"
    private const val LOOKUP_MODEL = "lookup_model"
    private const val LOOKUP_SOURCE = "lookup_source"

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

    fun save(context: Context, imei: String, answers: List<Boolean>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putString(LAST_FOUR, imei.takeLast(4))
            putBoolean(IMEI_VALID, isValidImei(imei))
            questions.indices.forEach { index -> putBoolean(ANSWER_PREFIX + index, answers[index]) }
        }.apply()
    }

    fun saveLookup(context: Context, brand: String, model: String, source: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(LOOKUP_BRAND, brand)
            .putString(LOOKUP_MODEL, model)
            .putString(LOOKUP_SOURCE, source)
            .apply()
    }

    fun read(context: Context): PhysicalAssessmentRecord? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(IMEI_VALID)) return null
        return PhysicalAssessmentRecord(
            imeiLastFour = prefs.getString(LAST_FOUR, "") ?: "",
            imeiChecksumValid = prefs.getBoolean(IMEI_VALID, false),
            answers = questions.indices.map { prefs.getBoolean(ANSWER_PREFIX + it, false) },
            lookupBrand = prefs.getString(LOOKUP_BRAND, "") ?: "",
            lookupModel = prefs.getString(LOOKUP_MODEL, "") ?: "",
            lookupSource = prefs.getString(LOOKUP_SOURCE, "") ?: "",
        )
    }
}
