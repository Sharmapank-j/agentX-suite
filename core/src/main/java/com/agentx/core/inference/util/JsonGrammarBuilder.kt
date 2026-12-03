package com.agentx.core.inference.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Generates llama.cpp-compatible GBNF grammars for guaranteed valid JSON and constrained
 * JSON Schema decoding inside `llama_sampler_init_grammar`.
 */
object JsonGrammarBuilder {

    const val GENERIC_JSON_GBNF: String = """
root   ::= object
value  ::= object | array | string | number | ("true" | "false" | "null") ws

object ::=
  "{" ws (
            string ":" ws value
    ("," ws string ":" ws value)*
  )? "}" ws

array  ::=
  "[" ws (
            value
    ("," ws value)*
  )? "]" ws

string ::=
  "\"" (
    [^"\\\x7F\x00-\x1F] |
    "\\" (["\\bfnrt] | "u" [0-9a-fA-F]{4})
  )* "\"" ws

number ::= ("-"? ([0-9] | [1-9] [0-9]{0,15})) ("." [0-9]+)? ([eE] [-+]? [0-9] [1-9]{0,15})? ws
ws ::= | " " | "\n" [ \t]{0,20}
"""

    private const val PRIMITIVE_RULES: String = """
value  ::= object | array | string | number | ("true" | "false" | "null") ws
object ::= "{" ws ( string ":" ws value ("," ws string ":" ws value)* )? "}" ws
array  ::= "[" ws ( value ("," ws value)* )? "]" ws
string ::= "\"" ( [^"\\\x7F\x00-\x1F] | "\\" (["\\bfnrt] | "u" [0-9a-fA-F]{4}) )* "\"" ws
number ::= ("-"? ([0-9] | [1-9] [0-9]{0,15})) ("." [0-9]+)? ([eE] [-+]? [0-9] [1-9]{0,15})? ws
integer ::= ("-"? ([0-9] | [1-9] [0-9]{0,15})) ws
boolean ::= ("true" | "false") ws
null ::= "null" ws
ws ::= | " " | "\n" [ \t]{0,20}
"""

    /**
     * Converts a JSON Schema subset into a llama.cpp GBNF grammar rule set.
     * Falls back cleanly to [GENERIC_JSON_GBNF] when the schema is blank or unparseable.
     */
    fun fromJsonSchema(schemaJson: String?): String {
        val raw = schemaJson?.trim().orEmpty()
        if (raw.isBlank()) return GENERIC_JSON_GBNF.trim()
        val parsed = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return GENERIC_JSON_GBNF.trim()

        val rules = linkedMapOf<String, String>()
        val rootExpr = buildRule(parsed, "root", rules) ?: return GENERIC_JSON_GBNF.trim()
        return buildString {
            appendLine("root ::= $rootExpr")
            rules.filterKeys { it != "root" }.forEach { (name, body) ->
                appendLine("$name ::= $body")
            }
            append(PRIMITIVE_RULES.trim())
        }.trim()
    }

    private fun buildRule(
        schema: JsonObject,
        nameHint: String,
        rules: MutableMap<String, String>
    ): String? {
        val enumEl = schema["enum"] as? JsonArray
        if (enumEl != null && enumEl.isNotEmpty()) {
            val literals = enumEl.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> {
                        if (el.isString) {
                            "\"\\\"${escapeGbnfLiteral(el.content)}\\\"\" ws"
                        } else {
                            "\"${escapeGbnfLiteral(el.content)}\" ws"
                        }
                    }
                    else -> null
                }
            }
            if (literals.isNotEmpty()) {
                return "(${literals.joinToString(" | ")})"
            }
        }

        val typeStr = schema["type"]?.jsonPrimitive?.contentOrNull?.lowercase()
        val props = schema["properties"] as? JsonObject
        if (typeStr == "object" || props != null) {
            if (props == null || props.isEmpty()) {
                return "object"
            }
            val requiredSet = (schema["required"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.toSet()
                ?: emptySet()

            val orderedKeys = props.keys.toList()
            val requiredKeys = orderedKeys.filter { it in requiredSet }.ifEmpty { orderedKeys }
            val propRules = mutableListOf<String>()
            requiredKeys.forEachIndexed { idx, key ->
                val propSchema = props[key] as? JsonObject
                val ruleName = sanitizeRuleName("${nameHint}_$key")
                val valRule = if (propSchema != null) {
                    buildRule(propSchema, ruleName, rules) ?: "value"
                } else {
                    "value"
                }
                val propRuleName = sanitizeRuleName("${nameHint}_kv_$key")
                rules[propRuleName] = "\"\\\"${escapeGbnfLiteral(key)}\\\"\" \":\" ws $valRule"
                propRules.add(propRuleName)
            }
            // If there are additional optional properties not in required, allow optional pairs via generic object suffix if needed
            val pairExpr = propRules.joinToString(" \",\" ws ")
            val objExpr = "\"{\" ws $pairExpr \"}\" ws"
            return objExpr
        }

        return when (typeStr) {
            "string" -> "string"
            "integer" -> "integer"
            "number" -> "number"
            "boolean" -> "boolean"
            "null" -> "null"
            "array" -> {
                val items = schema["items"] as? JsonObject
                val itemExpr = if (items != null) {
                    buildRule(items, "${nameHint}_item", rules) ?: "value"
                } else {
                    "value"
                }
                val itemRule = sanitizeRuleName("${nameHint}_item_rule")
                rules[itemRule] = itemExpr
                "\"[\" ws ( $itemRule (\",\" ws $itemRule)* )? \"]\" ws"
            }
            else -> "value"
        }
    }

    private fun sanitizeRuleName(raw: String): String {
        val cleaned = raw.lowercase().replace(Regex("[^a-z0-9-]"), "-")
        return cleaned.ifBlank { "prop" }
    }

    private fun escapeGbnfLiteral(value: String): String {
        return buildString {
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }
    }
}
