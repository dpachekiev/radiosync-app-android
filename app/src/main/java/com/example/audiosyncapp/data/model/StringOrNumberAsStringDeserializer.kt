package com.example.audiosyncapp.data.model

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import java.lang.reflect.Type

/**
 * Acepta IDs como string o número JSON (Gson fallaría solo con [String] obligatorio).
 */
class StringOrNumberAsStringDeserializer : JsonDeserializer<String> {
    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): String {
        if (!json.isJsonPrimitive) return ""
        val p = json.asJsonPrimitive
        return when {
            p.isString -> p.asString
            p.isNumber -> p.asBigDecimal.stripTrailingZeros().toPlainString()
            p.isBoolean -> p.asBoolean.toString()
            else -> ""
        }
    }
}
