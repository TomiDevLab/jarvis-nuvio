package com.nuvio.tv.jarvis.extras

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One-tap settings backup/restore as a single JSON file the user picks
 * (Storage Access Framework). Only an allowlist of preference files travels,
 * and any key that looks like a credential is dropped even inside them, so
 * the file never contains passwords, tokens, API keys or pairing codes.
 * The AI assistant key file is not on the allowlist at all.
 */
object ExtrasBackup {
    const val FORMAT = "nuvio-jarvis-settings"
    const val VERSION = 1
    const val FILE_NAME = "nuvio-jarvis-settings.json"
    const val MAX_BYTES = 4 * 1024 * 1024

    /** Preference files safe to carry between devices (UI choices only). */
    val allowedFiles = listOf("jarvis_features", "jarvis_extras", "app_modules")

    private val credentialPattern = Regex(
        "(?i)(password|passwd|secret|token|api[_-]?key|auth|credential|pairing|remote_code|private|cookie|session)"
    )

    /** Pure key filter, unit-tested. */
    fun isExportableKey(key: String): Boolean =
        key.isNotBlank() && !credentialPattern.containsMatchIn(key)

    fun exportJson(context: Context): String {
        val files = JSONObject()
        for (name in allowedFiles) {
            val all = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
            val entries = JSONObject()
            for ((key, value) in all) {
                if (!isExportableKey(key) || value == null) continue
                entries.put(key, encodeValue(value) ?: continue)
            }
            files.put(name, entries)
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAtMs", System.currentTimeMillis())
            .put("note", "UI settings only. No passwords, tokens or API keys.")
            .put("files", files)
            .toString(2)
    }

    /** Applies a backup; returns how many values were restored. Throws on a bad file. */
    fun importJson(context: Context, text: String): Int {
        require(text.length <= MAX_BYTES) { "Backup file is too large." }
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) { "Not a Nuvio Jarvis settings backup." }
        require(root.optInt("version", -1) == VERSION) { "Unsupported backup version." }
        val files = root.getJSONObject("files")
        var restored = 0
        for (name in allowedFiles) {
            val entries = files.optJSONObject(name) ?: continue
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            val keys = entries.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!isExportableKey(key)) continue
                val encoded = entries.optJSONObject(key) ?: continue
                when (encoded.optString("t")) {
                    "bool" -> editor.putBoolean(key, encoded.optBoolean("v"))
                    "int" -> editor.putInt(key, encoded.optInt("v"))
                    "long" -> editor.putLong(key, encoded.optLong("v"))
                    "float" -> editor.putFloat(key, encoded.optDouble("v").toFloat())
                    "str" -> editor.putString(key, encoded.optString("v"))
                    "set" -> {
                        val array = encoded.optJSONArray("v") ?: JSONArray()
                        val set = buildSet {
                            for (i in 0 until array.length()) add(array.optString(i))
                        }
                        editor.putStringSet(key, set)
                    }
                    else -> continue
                }
                restored++
            }
            editor.apply()
        }
        ExtrasPrefs.bump()
        return restored
    }

    private fun encodeValue(value: Any): JSONObject? = when (value) {
        is Boolean -> JSONObject().put("t", "bool").put("v", value)
        is Int -> JSONObject().put("t", "int").put("v", value)
        is Long -> JSONObject().put("t", "long").put("v", value)
        is Float -> JSONObject().put("t", "float").put("v", value.toDouble())
        is String -> JSONObject().put("t", "str").put("v", value)
        is Set<*> -> JSONObject().put("t", "set")
            .put("v", JSONArray(value.filterIsInstance<String>()))
        else -> null
    }
}
