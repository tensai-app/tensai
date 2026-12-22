package io.github.tensaiapp.agent

import java.math.BigDecimal
import org.json.JSONArray
import org.json.JSONObject

/**
 * The string argument [key], `null` when it is absent or a JSON null. A model that writes `"text": null`
 * means "no text", and Android's `optString` would hand back the four letters "null".
 */
internal fun JSONObject.stringArg(key: String): String? =
    if (!has(key) || isNull(key)) null else get(key).toString()

/** [argsJson] with its keys sorted and its numbers in one form, so equal objects read the same; `null` when not one. */
internal fun canonicalJson(argsJson: String): String? = try {
    canonical(JSONObject(argsJson))
} catch (e: Exception) {
    // Odd numbers throw more than JSONException (NumberFormatException on an infinity): such a call is not comparable.
    null
}

private fun canonical(value: Any): String = when (value) {
    is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canonical(value.get(it)) }
    is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
    is Number -> BigDecimal(value.toString()).stripTrailingZeros().toString()
    is String -> JSONObject.quote(value)
    else -> value.toString()
}
