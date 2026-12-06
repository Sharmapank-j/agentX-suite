package com.agentx.core.agent.actions

import java.util.Locale

/**
 * Deterministic unit, measurement, digital storage, and clinical laboratory converter.
 */
object BuiltInUnitConverter {

    private data class LinearUnit(val factorToBase: Double, val group: String, val display: String)

    private val UNITS = mapOf(
        // Mass (base = kg)
        "kg" to LinearUnit(1.0, "mass", "kg"),
        "kilogram" to LinearUnit(1.0, "mass", "kg"),
        "kilograms" to LinearUnit(1.0, "mass", "kg"),
        "g" to LinearUnit(0.001, "mass", "g"),
        "gram" to LinearUnit(0.001, "mass", "g"),
        "grams" to LinearUnit(0.001, "mass", "g"),
        "mg" to LinearUnit(1e-6, "mass", "mg"),
        "lb" to LinearUnit(0.45359237, "mass", "lb"),
        "lbs" to LinearUnit(0.45359237, "mass", "lb"),
        "pound" to LinearUnit(0.45359237, "mass", "lb"),
        "pounds" to LinearUnit(0.45359237, "mass", "lb"),
        "oz" to LinearUnit(0.028349523125, "mass", "oz"),
        // Length (base = m)
        "m" to LinearUnit(1.0, "length", "m"),
        "meter" to LinearUnit(1.0, "length", "m"),
        "meters" to LinearUnit(1.0, "length", "m"),
        "cm" to LinearUnit(0.01, "length", "cm"),
        "mm" to LinearUnit(0.001, "length", "mm"),
        "km" to LinearUnit(1000.0, "length", "km"),
        "in" to LinearUnit(0.0254, "length", "in"),
        "inch" to LinearUnit(0.0254, "length", "in"),
        "inches" to LinearUnit(0.0254, "length", "in"),
        "ft" to LinearUnit(0.3048, "length", "ft"),
        "foot" to LinearUnit(0.3048, "length", "ft"),
        "feet" to LinearUnit(0.3048, "length", "ft"),
        "mi" to LinearUnit(1609.344, "length", "mi"),
        "mile" to LinearUnit(1609.344, "length", "mi"),
        "miles" to LinearUnit(1609.344, "length", "mi"),
        // Volume (base = mL)
        "ml" to LinearUnit(1.0, "volume", "mL"),
        "l" to LinearUnit(1000.0, "volume", "L"),
        "liter" to LinearUnit(1000.0, "volume", "L"),
        "liters" to LinearUnit(1000.0, "volume", "L"),
        "floz" to LinearUnit(29.5735, "volume", "fl oz"),
        // Data (base = MB)
        "kb" to LinearUnit(1.0 / 1024.0, "data", "KB"),
        "mb" to LinearUnit(1.0, "data", "MB"),
        "gb" to LinearUnit(1024.0, "data", "GB"),
        "tb" to LinearUnit(1024.0 * 1024.0, "data", "TB"),
        // Time (base = s)
        "s" to LinearUnit(1.0, "time", "s"),
        "sec" to LinearUnit(1.0, "time", "s"),
        "secs" to LinearUnit(1.0, "time", "s"),
        "second" to LinearUnit(1.0, "time", "s"),
        "seconds" to LinearUnit(1.0, "time", "s"),
        "min" to LinearUnit(60.0, "time", "min"),
        "mins" to LinearUnit(60.0, "time", "min"),
        "minute" to LinearUnit(60.0, "time", "min"),
        "minutes" to LinearUnit(60.0, "time", "min"),
        "h" to LinearUnit(3600.0, "time", "hr"),
        "hr" to LinearUnit(3600.0, "time", "hr"),
        "hour" to LinearUnit(3600.0, "time", "hr"),
        "hours" to LinearUnit(3600.0, "time", "hr"),
        "day" to LinearUnit(86400.0, "time", "day"),
        "days" to LinearUnit(86400.0, "time", "day")
    )

    fun convert(value: Double, fromRaw: String, toRaw: String, analyteHint: String = ""): Result<Pair<Double, String>> {
        val from = normalize(fromRaw)
        val to = normalize(toRaw)
        val hint = analyteHint.trim().lowercase()

        // Temperature special handling
        if (isTempUnit(from) && isTempUnit(to)) {
            val celsius = when (from) {
                "c", "celsius" -> value
                "f", "fahrenheit" -> (value - 32.0) * 5.0 / 9.0
                "k", "kelvin" -> value - 273.15
                else -> value
            }
            val result = when (to) {
                "c", "celsius" -> celsius
                "f", "fahrenheit" -> celsius * 9.0 / 5.0 + 32.0
                "k", "kelvin" -> celsius + 273.15
                else -> celsius
            }
            val outLabel = tempDisplay(to)
            val markdown = formatResult(value, tempDisplay(from), result, outLabel)
            return Result.success(result to markdown)
        }

        // Clinical analyte conversions (glucose, creatinine, cholesterol, hemoglobin)
        if (isLabPair(from, to)) {
            val converted = convertClinicalAnalyte(value, from, to, hint)
            if (converted != null) {
                val (res, labelFrom, labelTo, note) = converted
                val md = buildString {
                    append(formatResult(value, labelFrom, res, labelTo))
                    if (note.isNotBlank()) append("\n• Conversion Basis: **$note**")
                }
                return Result.success(res to md)
            }
        }

        val uFrom = UNITS[from]
        val uTo = UNITS[to]
        if (uFrom != null && uTo != null) {
            if (uFrom.group != uTo.group) {
                return Result.failure(IllegalArgumentException("Cannot convert incompatible units '${uFrom.display}' (${uFrom.group}) -> '${uTo.display}' (${uTo.group})."))
            }
            val converted = (value * uFrom.factorToBase) / uTo.factorToBase
            return Result.success(converted to formatResult(value, uFrom.display, converted, uTo.display))
        }

        return Result.failure(IllegalArgumentException("Unsupported unit pair: '$fromRaw' -> '$toRaw'."))
    }

    private fun normalize(raw: String): String =
        raw.trim().lowercase()
            .replace("°", "")
            .replace(" ", "")

    private fun isTempUnit(u: String): Boolean = u in setOf("c", "celsius", "f", "fahrenheit", "k", "kelvin")

    private fun tempDisplay(u: String): String = when (u) {
        "c", "celsius" -> "°C"
        "f", "fahrenheit" -> "°F"
        "k", "kelvin" -> "K"
        else -> u
    }

    private fun isLabPair(from: String, to: String): Boolean {
        val labUnits = setOf("mg/dl", "mmol/l", "umol/l", "µmol/l", "g/dl", "g/l")
        return from in labUnits && to in labUnits
    }

    private data class LabConversion(val result: Double, val fromLabel: String, val toLabel: String, val note: String)

    private fun convertClinicalAnalyte(value: Double, from: String, to: String, hint: String): LabConversion? {
        return when {
            from == "mg/dl" && to == "mmol/l" -> when {
                hint.contains("chol") || hint.contains("ldl") || hint.contains("hdl") ->
                    LabConversion(value * 0.02586, "mg/dL", "mmol/L", "Cholesterol (×0.02586)")
                hint.contains("trig") ->
                    LabConversion(value * 0.01129, "mg/dL", "mmol/L", "Triglycerides (×0.01129)")
                hint.contains("ca") ->
                    LabConversion(value * 0.2495, "mg/dL", "mmol/L", "Calcium (×0.2495)")
                else ->
                    LabConversion(value / 18.018, "mg/dL", "mmol/L", "Glucose (÷18.018)")
            }
            from == "mmol/l" && to == "mg/dl" -> when {
                hint.contains("chol") || hint.contains("ldl") || hint.contains("hdl") ->
                    LabConversion(value / 0.02586, "mmol/L", "mg/dL", "Cholesterol (÷0.02586)")
                hint.contains("trig") ->
                    LabConversion(value / 0.01129, "mmol/L", "mg/dL", "Triglycerides (÷0.01129)")
                hint.contains("ca") ->
                    LabConversion(value / 0.2495, "mmol/L", "mg/dL", "Calcium (÷0.2495)")
                else ->
                    LabConversion(value * 18.018, "mmol/L", "mg/dL", "Glucose (×18.018)")
            }
            from == "mg/dl" && (to == "umol/l" || to == "µmol/l") ->
                LabConversion(value * 88.4, "mg/dL", "µmol/L", "Creatinine (×88.4)")
            (from == "umol/l" || from == "µmol/l") && to == "mg/dl" ->
                LabConversion(value / 88.4, "µmol/L", "mg/dL", "Creatinine (÷88.4)")
            from == "g/dl" && to == "g/l" ->
                LabConversion(value * 10.0, "g/dL", "g/L", "Hemoglobin / Protein (×10)")
            from == "g/l" && to == "g/dl" ->
                LabConversion(value / 10.0, "g/L", "g/dL", "Hemoglobin / Protein (÷10)")
            else -> null
        }
    }

    private fun formatResult(input: Double, fromLabel: String, output: Double, toLabel: String): String {
        val inStr = formatNumber(input)
        val outStr = formatNumber(output)
        return """
## Unit Conversion
• Input: **$inStr $fromLabel**
• Result: **$outStr $toLabel**
        """.trimIndent()
    }

    private fun formatNumber(v: Double): String {
        return if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 1e12) {
            v.toLong().toString()
        } else {
            String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
        }
    }
}
