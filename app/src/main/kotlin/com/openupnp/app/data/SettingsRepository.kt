package com.openupnp.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.openupnp.core.model.DlnaDefaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Locale
import java.util.UUID

private val Context.dlnaDataStore: DataStore<Preferences> by preferencesDataStore(name = "openupnp_settings")

enum class AccentMode {
    MONET,
    MONO,
    HEX,
}

object HexColorValidator {
    private val HEX_REGEX = Regex("^#[0-9A-F]{6}$")

    fun normalize(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return ""
        val withHash = if (cleaned.startsWith('#')) cleaned else "#$cleaned"
        return withHash.uppercase(Locale.US)
    }

    fun isValid(raw: String): Boolean {
        val normalized = normalize(raw)
        return normalized.isNotEmpty() && HEX_REGEX.matches(normalized)
    }

    fun parseArgbOrNull(raw: String): Int? {
        val normalized = normalize(raw)
        if (!HEX_REGEX.matches(normalized)) return null
        val rgb = normalized.substring(1).toIntOrNull(16) ?: return null
        return (0xFF shl 24) or rgb
    }
}

data class AppSettings(
    val isDarkTheme: Boolean = true,
    val friendlyName: String = DlnaDefaults.FRIENDLY_NAME,
    val httpPort: Int = DlnaDefaults.HTTP_PORT,
    val includeSubfolders: Boolean = DlnaDefaults.INCLUDE_SUBFOLDERS,
    val disableActivationVibration: Boolean = false,
    val accentMode: AccentMode = AccentMode.MONET,
    val customAccentHex: String = "",
    val safTreeUri: String? = null,
    val serverUdn: String = "",
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val IS_DARK_THEME = booleanPreferencesKey("is_dark_theme")
        val FRIENDLY_NAME = stringPreferencesKey("friendly_name")
        val HTTP_PORT = intPreferencesKey("http_port")
        val INCLUDE_SUBFOLDERS = booleanPreferencesKey("include_subfolders")
        val DISABLE_ACTIVATION_VIBRATION = booleanPreferencesKey("disable_activation_vibration")
        val ACCENT_MODE = stringPreferencesKey("accent_mode")
        val CUSTOM_ACCENT_HEX = stringPreferencesKey("custom_accent_hex")
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        val SERVER_UDN = stringPreferencesKey("server_udn")
    }

    val settingsFlow: Flow<AppSettings> = context.dlnaDataStore.data.map { prefs ->
        val rawPort = prefs[Keys.HTTP_PORT] ?: DlnaDefaults.HTTP_PORT
        val safePort = rawPort.coerceIn(DlnaDefaults.MIN_PORT, DlnaDefaults.MAX_PORT)
        val rawName = prefs[Keys.FRIENDLY_NAME]?.trim().orEmpty()
        val rawMode = prefs[Keys.ACCENT_MODE]
        val parsedMode = AccentMode.entries.firstOrNull { it.name == rawMode } ?: AccentMode.MONET
        val normalizedHex = HexColorValidator.normalize(prefs[Keys.CUSTOM_ACCENT_HEX].orEmpty())
        val effectiveHex = if (HexColorValidator.isValid(normalizedHex)) normalizedHex else ""
        val effectiveMode = if (parsedMode == AccentMode.HEX && effectiveHex.isEmpty()) {
            AccentMode.MONO
        } else {
            parsedMode
        }

        AppSettings(
            isDarkTheme = prefs[Keys.IS_DARK_THEME] ?: true,
            friendlyName = rawName.ifEmpty { DlnaDefaults.FRIENDLY_NAME },
            httpPort = safePort,
            includeSubfolders = prefs[Keys.INCLUDE_SUBFOLDERS] ?: DlnaDefaults.INCLUDE_SUBFOLDERS,
            disableActivationVibration = prefs[Keys.DISABLE_ACTIVATION_VIBRATION] ?: false,
            accentMode = effectiveMode,
            customAccentHex = effectiveHex,
            safTreeUri = prefs[Keys.SAF_TREE_URI]?.takeIf { it.isNotBlank() },
            serverUdn = prefs[Keys.SERVER_UDN].orEmpty(),
        )
    }

    suspend fun ensureServerUdn(): String {
        val existing = context.dlnaDataStore.data.first()[Keys.SERVER_UDN]
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString()
        context.dlnaDataStore.edit { prefs ->
            if (prefs[Keys.SERVER_UDN].isNullOrBlank()) {
                prefs[Keys.SERVER_UDN] = generated
            }
        }
        return context.dlnaDataStore.data.first()[Keys.SERVER_UDN] ?: generated
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.dlnaDataStore.edit { prefs ->
            prefs[Keys.IS_DARK_THEME] = isDark
        }
    }

    suspend fun updateServerSettings(
        friendlyName: String,
        httpPort: Int,
        includeSubfolders: Boolean,
        disableActivationVibration: Boolean? = null,
        accentMode: AccentMode? = null,
        customAccentHex: String? = null,
    ) {
        val normalizedName = friendlyName.trim().ifEmpty { DlnaDefaults.FRIENDLY_NAME }
        val safePort = httpPort.coerceIn(DlnaDefaults.MIN_PORT, DlnaDefaults.MAX_PORT)
        context.dlnaDataStore.edit { prefs ->
            prefs[Keys.FRIENDLY_NAME] = normalizedName
            prefs[Keys.HTTP_PORT] = safePort
            prefs[Keys.INCLUDE_SUBFOLDERS] = includeSubfolders
            if (disableActivationVibration != null) {
                prefs[Keys.DISABLE_ACTIVATION_VIBRATION] = disableActivationVibration
            }
            if (accentMode != null) {
                val cleanHex = HexColorValidator.normalize(customAccentHex.orEmpty())
                val resolvedHex = if (HexColorValidator.isValid(cleanHex)) cleanHex else ""
                val resolvedMode = if (accentMode == AccentMode.HEX && resolvedHex.isEmpty()) {
                    AccentMode.MONO
                } else {
                    accentMode
                }
                prefs[Keys.ACCENT_MODE] = resolvedMode.name
                prefs[Keys.CUSTOM_ACCENT_HEX] = resolvedHex
            }
        }
    }

    suspend fun setSafTreeUri(uriString: String?) {
        context.dlnaDataStore.edit { prefs ->
            if (uriString.isNullOrBlank()) {
                prefs.remove(Keys.SAF_TREE_URI)
            } else {
                prefs[Keys.SAF_TREE_URI] = uriString
            }
        }
    }

    suspend fun resetToDefaults() {
        context.dlnaDataStore.edit { prefs ->
            prefs[Keys.FRIENDLY_NAME] = DlnaDefaults.FRIENDLY_NAME
            prefs[Keys.HTTP_PORT] = DlnaDefaults.HTTP_PORT
            prefs[Keys.INCLUDE_SUBFOLDERS] = DlnaDefaults.INCLUDE_SUBFOLDERS
            prefs[Keys.DISABLE_ACTIVATION_VIBRATION] = false
            prefs[Keys.ACCENT_MODE] = AccentMode.MONET.name
            prefs[Keys.CUSTOM_ACCENT_HEX] = ""
        }
    }
}
