package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

import com.example.BuildConfig

data class SecuritySettings(
    val autoLockOnBackground: Boolean = !BuildConfig.DEBUG,
    val rotationLocked: Boolean = true,
    val rememberUsername: Boolean = true,
    val biometricEnabled: Boolean = true,
    val stayLoggedIn: Boolean = true
)

data class RegisteredUserProfile(
    val fullName: String = "",
    val email: String = "",
    val organization: String = "",
    val username: String = "",
    val registeredAt: Long = 0L
)

/**
 * Stores registered user profile and salted PBKDF2 password hash encrypted via AndroidKeyStore AES-GCM.
 */
class AuthManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isAccountConfigured(): Boolean = readCredentialsJson() != null

    fun getStoredUsername(): String? =
        readCredentialsJson()?.optString(KEY_USERNAME)?.takeIf { it.isNotBlank() }

    fun getRegisteredProfile(): RegisteredUserProfile? {
        val json = readCredentialsJson() ?: return null
        val username = json.optString(KEY_USERNAME).takeIf { it.isNotBlank() } ?: return null
        return RegisteredUserProfile(
            fullName = json.optString(KEY_FULL_NAME).ifBlank { username },
            email = json.optString(KEY_EMAIL),
            organization = json.optString(KEY_ORGANIZATION),
            username = username,
            registeredAt = json.optLong(KEY_REGISTERED_AT, 0L)
        )
    }

    fun getSettings(): SecuritySettings {
        val stayLoggedIn = prefs.getBoolean(PREF_STAY_LOGGED_IN, true)
        val defaultAutoLock = if (BuildConfig.DEBUG || stayLoggedIn) false else true
        return SecuritySettings(
            autoLockOnBackground = prefs.getBoolean(PREF_AUTO_LOCK, defaultAutoLock),
            rotationLocked = prefs.getBoolean(PREF_ROTATION_LOCK, true),
            rememberUsername = prefs.getBoolean(PREF_REMEMBER_USER, true),
            biometricEnabled = prefs.getBoolean(PREF_BIOMETRIC_ENABLED, true),
            stayLoggedIn = stayLoggedIn
        )
    }

    fun updateSettings(settings: SecuritySettings) {
        prefs.edit()
            .putBoolean(PREF_AUTO_LOCK, settings.autoLockOnBackground)
            .putBoolean(PREF_ROTATION_LOCK, settings.rotationLocked)
            .putBoolean(PREF_REMEMBER_USER, settings.rememberUsername)
            .putBoolean(PREF_BIOMETRIC_ENABLED, settings.biometricEnabled)
            .putBoolean(PREF_STAY_LOGGED_IN, settings.stayLoggedIn)
            .apply()
    }

    fun isSessionActive(): Boolean =
        prefs.getBoolean(PREF_SESSION_ACTIVE, true)

    fun setSessionActive(active: Boolean) {
        prefs.edit().putBoolean(PREF_SESSION_ACTIVE, active).apply()
    }

    /**
     * In development builds (BuildConfig.DEBUG), automatically provisions a default local owner
     * account if none is configured yet so the developer does not have to repeatedly enter
     * username and password on every rebuild or emulator reset.
     */
    fun ensureDefaultDevAccount(isDebugBuild: Boolean = BuildConfig.DEBUG): Boolean {
        if (!isDebugBuild) return false
        if (isAccountConfigured()) return true
        return registerAccount(
            fullName = DEV_DEFAULT_FULL_NAME,
            email = DEV_DEFAULT_EMAIL,
            organization = DEV_DEFAULT_ORG,
            username = DEV_DEFAULT_USERNAME,
            password = DEV_DEFAULT_PASSWORD
        ).onSuccess {
            setSessionActive(true)
        }.isSuccess
    }

    fun shouldAutoAuthenticateOnLaunch(isDebugBuild: Boolean = BuildConfig.DEBUG): Boolean {
        if (isDebugBuild) {
            ensureDefaultDevAccount(true)
            return isAccountConfigured() && isSessionActive()
        }
        val settings = getSettings()
        return isAccountConfigured() && settings.stayLoggedIn && isSessionActive()
    }

    fun registerAccount(
        fullName: String,
        email: String,
        organization: String,
        username: String,
        password: String
    ): Result<RegisteredUserProfile> {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim()
        val cleanOrg = organization.trim()
        val cleanUser = username.trim()

        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Zadejte prosím jméno a příjmení."))
        }
        if (cleanEmail.isNotEmpty() && !EMAIL_REGEX.matches(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Zadejte platnou e-mailovou adresu."))
        }
        if (cleanEmail.isEmpty()) {
            return Result.failure(IllegalArgumentException("E-mailová adresa je povinná."))
        }
        if (cleanUser.length < 3) {
            return Result.failure(IllegalArgumentException("Uživatelské jméno musí mít alespoň 3 znaky."))
        }
        if (password.length < 4) {
            return Result.failure(IllegalArgumentException("Heslo musí mít alespoň 4 znaky."))
        }

        return runCatching {
            val now = System.currentTimeMillis()
            val hashed = PasswordHasher.hashPassword(password)
            val json = JSONObject().apply {
                put(KEY_FULL_NAME, cleanName)
                put(KEY_EMAIL, cleanEmail)
                put(KEY_ORGANIZATION, cleanOrg)
                put(KEY_USERNAME, cleanUser)
                put(KEY_SALT, hashed.saltBase64)
                put(KEY_HASH, hashed.hashBase64)
                put(KEY_REGISTERED_AT, now)
            }
            writeCredentialsJson(json)
            RegisteredUserProfile(
                fullName = cleanName,
                email = cleanEmail,
                organization = cleanOrg,
                username = cleanUser,
                registeredAt = now
            )
        }
    }

    fun createOrUpdateAccount(username: String, password: String): Result<Unit> {
        val cleanUser = username.trim()
        if (cleanUser.length < 3) {
            return Result.failure(IllegalArgumentException("Uživatelské jméno musí mít alespoň 3 znaky."))
        }
        if (password.length < 4) {
            return Result.failure(IllegalArgumentException("Heslo musí mít alespoň 4 znaky."))
        }

        return runCatching {
            val existing = readCredentialsJson()
            val hashed = PasswordHasher.hashPassword(password)
            val json = JSONObject().apply {
                put(KEY_FULL_NAME, existing?.optString(KEY_FULL_NAME).orEmpty())
                put(KEY_EMAIL, existing?.optString(KEY_EMAIL).orEmpty())
                put(KEY_ORGANIZATION, existing?.optString(KEY_ORGANIZATION).orEmpty())
                put(KEY_USERNAME, cleanUser)
                put(KEY_SALT, hashed.saltBase64)
                put(KEY_HASH, hashed.hashBase64)
                put(KEY_REGISTERED_AT, existing?.optLong(KEY_REGISTERED_AT, System.currentTimeMillis()) ?: System.currentTimeMillis())
            }
            writeCredentialsJson(json)
        }
    }

    fun verifyLogin(username: String, password: String): Boolean {
        val json = readCredentialsJson() ?: return false
        val storedUser = json.optString(KEY_USERNAME)
        val salt = json.optString(KEY_SALT)
        val hash = json.optString(KEY_HASH)
        if (storedUser.isBlank() || salt.isBlank() || hash.isBlank()) return false

        val usernameMatches = storedUser.equals(username.trim(), ignoreCase = true)
        val passwordMatches = PasswordHasher.verifyPassword(password, salt, hash)
        return usernameMatches && passwordMatches
    }

    fun changePassword(currentPassword: String, newPassword: String): Result<Unit> {
        val json = readCredentialsJson()
            ?: return Result.failure(IllegalStateException("Účet není nastaven."))
        val storedUser = json.optString(KEY_USERNAME)
        if (!verifyLogin(storedUser, currentPassword)) {
            return Result.failure(IllegalArgumentException("Současné heslo není správné."))
        }
        return createOrUpdateAccount(storedUser, newPassword)
    }

    fun getTodayNfcScanCount(todayDateKey: String): Int {
        val storedDate = prefs.getString(PREF_DAILY_NFC_DATE, null)
        return if (storedDate == todayDateKey) {
            prefs.getInt(PREF_DAILY_NFC_COUNT, 0)
        } else {
            0
        }
    }

    fun incrementTodayNfcScanCount(todayDateKey: String): Int {
        val nextCount = getTodayNfcScanCount(todayDateKey) + 1
        prefs.edit()
            .putString(PREF_DAILY_NFC_DATE, todayDateKey)
            .putInt(PREF_DAILY_NFC_COUNT, nextCount)
            .apply()
        return nextCount
    }

    private fun writeCredentialsJson(json: JSONObject) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encrypted = cipher.doFinal(json.toString().toByteArray(StandardCharsets.UTF_8))
        val ivBase64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val cipherBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)

        prefs.edit()
            .putString(PREF_CRED_IV, ivBase64)
            .putString(PREF_CRED_BLOB, cipherBase64)
            .apply()
    }

    private fun readCredentialsJson(): JSONObject? {
        val ivStr = prefs.getString(PREF_CRED_IV, null) ?: return null
        val blobStr = prefs.getString(PREF_CRED_BLOB, null) ?: return null
        return runCatching {
            val iv = Base64.decode(ivStr, Base64.NO_WRAP)
            val encrypted = Base64.decode(blobStr, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            val plainBytes = cipher.doFinal(encrypted)
            JSONObject(String(plainBytes, StandardCharsets.UTF_8))
        }.getOrNull()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "bds_info_chip_auth_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val PREFS_NAME = "bds_auth_prefs"
        private const val PREF_CRED_IV = "cred_iv"
        private const val PREF_CRED_BLOB = "cred_blob"
        private const val PREF_AUTO_LOCK = "auto_lock_bg"
        private const val PREF_ROTATION_LOCK = "rotation_locked"
        private const val PREF_REMEMBER_USER = "remember_username"
        private const val PREF_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val PREF_STAY_LOGGED_IN = "stay_logged_in"
        private const val PREF_SESSION_ACTIVE = "session_active"
        private const val PREF_DAILY_NFC_DATE = "daily_nfc_scan_date"
        private const val PREF_DAILY_NFC_COUNT = "daily_nfc_scan_count"

        const val DEV_DEFAULT_USERNAME = "admin"
        const val DEV_DEFAULT_PASSWORD = "1234"
        private const val DEV_DEFAULT_FULL_NAME = "Vývojový účet (BDS)"
        private const val DEV_DEFAULT_EMAIL = "spoustaml@gmail.com"
        private const val DEV_DEFAULT_ORG = "BDS"

        private const val KEY_FULL_NAME = "full_name"
        private const val KEY_EMAIL = "email"
        private const val KEY_ORGANIZATION = "organization"
        private const val KEY_USERNAME = "username"
        private const val KEY_SALT = "salt"
        private const val KEY_HASH = "hash"
        private const val KEY_REGISTERED_AT = "registered_at"

        private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
