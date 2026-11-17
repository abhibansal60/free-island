package dev.abhibansal.freeisland

import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

/** The settings file a user saves and loads: a plain properties file, one `key=type:value` line each. */
fun writeSettings(prefs: Map<String, *>): String {
    val p = Properties()
    prefs.forEach { (k, v) ->
        when (v) {
            is Boolean -> p["$k"] = "b:$v"
            is Int -> p["$k"] = "i:$v"
            is String -> p["$k"] = "s:$v"
            is Set<*> -> p["$k"] = "set:" + v.joinToString(",")
        }
    }
    return StringWriter().also { p.store(it, "Free Island settings") }.toString()
}

/** Settings from a file the user picked. Anything malformed or from another app is skipped, not trusted. */
fun readSettings(text: String): Map<String, Any> {
    val p = Properties().apply { runCatching { load(StringReader(text)) } }
    return p.stringPropertyNames().filter { KEY.matches(it) }.mapNotNull { k ->
        val (type, value) = p.getProperty(k).split(":", limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        when (type) {
            "b" -> value.toBooleanStrictOrNull()
            "i" -> value.toIntOrNull()
            "s" -> value
            "set" -> value.split(",").filter { it.isNotBlank() }.toSet()
            else -> null
        }?.let { k to it }
    }.toMap()
}

private val KEY = Regex("[a-z_]+")
