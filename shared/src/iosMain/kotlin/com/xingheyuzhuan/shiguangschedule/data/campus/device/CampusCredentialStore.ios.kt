package com.xingheyuzhuan.shiguangschedule.data.campus.device

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSUserDefaults

private class IosCredentialStore : CampusCredentialStore {

    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults

    override fun read(provider: String): Map<String, String> {
        val prefix = "$provider."
        val result = mutableMapOf<String, String>()
        defaults.dictionaryRepresentation().forEach { (key, value) ->
            val name = key as? String
            val text = value as? String
            if (name != null && text != null && name.startsWith(prefix)) {
                result[name.removePrefix(prefix)] = text
            }
        }
        return result
    }

    override fun write(provider: String, values: Map<String, String>) {
        values.forEach { (key, value) -> defaults.setObject(value, forKey = "$provider.$key") }
    }

    override fun clear(provider: String) {
        val prefix = "$provider."
        defaults.dictionaryRepresentation().keys.forEach { key ->
            val name = key as? String
            if (name != null && name.startsWith(prefix)) {
                defaults.removeObjectForKey(name)
            }
        }
    }
}

@Composable
internal actual fun rememberCampusCredentialStore(): CampusCredentialStore =
    remember { IosCredentialStore() }
