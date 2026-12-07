package com.xingheyuzhuan.shiguangschedule.data.campus.device

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

private const val PREFS_NAME = "campus_credentials"

private class AndroidCredentialStore(context: Context) : CampusCredentialStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(provider: String): Map<String, String> {
        val prefix = "$provider."
        val result = mutableMapOf<String, String>()
        prefs.all.forEach { (key, value) ->
            if (key.startsWith(prefix) && value is String) {
                result[key.removePrefix(prefix)] = value
            }
        }
        return result
    }

    override fun write(provider: String, values: Map<String, String>) {
        val editor = prefs.edit()
        values.forEach { (key, value) -> editor.putString("$provider.$key", value) }
        editor.apply()
    }

    override fun clear(provider: String) {
        val prefix = "$provider."
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }
}

@Composable
internal actual fun rememberCampusCredentialStore(): CampusCredentialStore {
    val context = LocalContext.current.applicationContext
    com.xingheyuzhuan.shiguangschedule.ui.campus.device.AppContextHolder.context = context
    return remember(context) { AndroidCredentialStore(context) }
}
