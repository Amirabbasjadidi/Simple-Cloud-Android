package io.github.amirabbasjadidi.simplecloud.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A paired server: its base URL, this device's token, and who it belongs to. */
data class Session(val server: String, val token: String, val username: String) {
    fun api() = ApiClient(server.toHttpUrl(), token)
}

/**
 * The paired session and what the server last said about it. The token is stored encrypted with
 * an AES key that never leaves the Android Keystore; server and username are not secret.
 */
object Account {
    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session

    /** 403 account_disabled: the admin disabled the account. The token stays; it works again once re-enabled. */
    val disabled = MutableStateFlow(false)

    /** 403 not_admin (admin app only): the account lost the admin role. The token stays; offer to disconnect. */
    val notAdmin = MutableStateFlow(false)

    /** Set when the website signed this device out (401 device_revoked); the pairing screen says so. */
    val signedOutByServer = MutableStateFlow(false)

    private const val PREFS = "session"
    private const val KEY_ALIAS = "simplecloud-token"

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val server = p.getString("server", null) ?: return
        val token = runCatching { decrypt(p.getString("token", null)!!) }.getOrNull()
        if (token == null) { // key lost (e.g. restored from another phone): pair again
            clear(context)
            return
        }
        _session.value = Session(server, token, p.getString("username", "").orEmpty())
    }

    fun save(context: Context, session: Session) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) {
            putString("server", session.server)
            putString("token", encrypt(session.token))
            putString("username", session.username)
        }
        signedOutByServer.value = false
        disabled.value = false
        notAdmin.value = false
        _session.value = session
    }

    /** Forget the server on this phone only. The device stays listed on the website until signed out there. */
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) { clear() }
        disabled.value = false
        notAdmin.value = false
        _session.value = null
    }

    /** Every API failure goes through here so revoked / disabled are handled the same way everywhere. */
    fun handle(context: Context, e: ApiException) {
        when {
            e.deviceRevoked -> { clear(context); signedOutByServer.value = true }
            e.accountDisabled -> disabled.value = true
            e.notAdmin -> notAdmin.value = true
        }
    }

    /**
     * Runs [block] with the current session's API (blocking: call off the main thread). A server
     * refusal goes through [handle] first, so the first 401 device_revoked from any request, uploads
     * included, returns the app to the pairing screen. Throws IllegalStateException when not paired.
     */
    fun <T> call(context: Context, block: (ApiClient) -> T): T {
        val api = session.value?.api() ?: throw IllegalStateException("not paired")
        try {
            return block(api)
        } catch (e: ApiException) {
            handle(context, e)
            throw e
        }
    }

    /** Whenever the app comes to the foreground: is the token still good? Offline is fine (nothing changes). */
    suspend fun check(context: Context) = withContext(Dispatchers.IO) {
        try {
            call(context) { it.me() }
            disabled.value = false
            notAdmin.value = false
        } catch (_: ApiException) { // handled
        } catch (_: IOException) {
        } catch (_: IllegalStateException) { // signed out meanwhile
        }
    }

    /**
     * "Disconnect": sign this device out on the server (DELETE /api/devices/me), then forget it here in
     * every case: done, already signed out (401), or unreachable. The user can still remove the
     * device on the website if the server never heard about it.
     */
    suspend fun signOut(context: Context) = withContext(Dispatchers.IO + NonCancellable) { // finishes even if the screen goes
        try {
            session.value?.api()?.signOut()
        } catch (_: Exception) {
        }
        clear(context)
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(data: String): String {
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12)) }
        return String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }
}
