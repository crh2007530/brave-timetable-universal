package com.xingheyuzhuan.shiguangschedule.data.campus.device

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.prefs.Preferences

private class DesktopCredentialStore : CampusCredentialStore {

    private val prefs: Preferences = Preferences.userRoot().node("com/xingheyuzhuan/brave/campus")

    override fun read(provider: String): Map<String, String> {
        val prefix = "$provider."
        val keys = runCatching { prefs.keys() }.getOrNull() ?: return emptyMap()
        return keys.filter { it.startsWith(prefix) }.associate { key ->
            key.removePrefix(prefix) to (prefs.get(key, "") ?: "")
        }
    }

    override fun write(provider: String, values: Map<String, String>) {
        values.forEach { (key, value) -> prefs.put("$provider.$key", value) }
        runCatching { prefs.flush() }
    }

    override fun clear(provider: String) {
        val prefix = "$provider."
        val keys = runCatching { prefs.keys() }.getOrNull() ?: return
        keys.filter { it.startsWith(prefix) }.forEach { prefs.remove(it) }
        runCatching { prefs.flush() }
    }
}

@Composable
internal actual fun rememberCampusCredentialStore(): CampusCredentialStore =
    remember { DesktopCredentialStore() }
