package io.github.yan233th.shiepknot.campus

import android.content.Context
import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewFeature
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal object CampusWebProfiles {
    private const val PREFIX = "campus-"
    private const val PENDING = "empty_profiles"
    private val accountName = Regex("${PREFIX}[0-9a-f]{64}")
    private val busy = MutableStateFlow(false)
    val clearing = busy.asStateFlow()

    fun nameFor(account: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(account.toByteArray())
        return PREFIX + HexFormat.of().formatHex(hash)
    }

    fun owns(name: String): Boolean = accountName.matches(name)

    private fun preferences(context: Context) =
        context.getSharedPreferences("campus_web", Context.MODE_PRIVATE)

    // A profile loaded in this process cannot be deleted, even after its WebView closes.
    private fun remove(store: ProfileStore, name: String): Boolean = try {
        store.deleteProfile(name)
        true // A false return means it was already absent.
    } catch (_: IllegalStateException) {
        false
    }

    @MainThread
    fun beforeOpen(context: Context, opening: String) {
        val prefs = preferences(context)
        val empty = prefs.getStringSet(PENDING, null) ?: return
        val store = ProfileStore.getInstance()
        // Never delete a new session if the same account reuses an empty profile.
        val pending = empty.filterTo(mutableSetOf()) { owns(it) && !remove(store, it) && it != opening }
        if (pending != empty) prefs.edit().putStringSet(PENDING, pending.ifEmpty { null }).apply()
    }

    @MainThread
    suspend fun clear(context: Context, account: String? = null): Boolean {
        if (!busy.compareAndSet(false, true)) return false
        return try {
            withContext(NonCancellable) { clearProfiles(context, account) }
        } catch (_: RuntimeException) {
            false
        } finally {
            busy.value = false
        }
    }

    internal fun selected(names: List<String>, account: String?): List<String> {
        val target = account?.let(::nameFor)
        return names.filter { owns(it) && (target == null || it == target) }
    }

    private suspend fun clearProfiles(context: Context, account: String?): Boolean {
        if (WebView.getCurrentWebViewPackage() == null ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return false

        val store = ProfileStore.getInstance()
        val prefs = preferences(context)
        val empty = prefs.getStringSet(PENDING, null).orEmpty().toMutableSet()
        val names = store.allProfileNames
        empty.retainAll(names.toSet())
        var complete = true
        for (name in selected(names, account)) {
            // Getting the Profile first would load it and prevent its deletion.
            if (remove(store, name)) {
                empty -= name
                continue
            }
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
                complete = false
                continue
            }
            val profile = store.getProfile(name) ?: continue
            suspendCoroutine<Unit> { done ->
                WebStorageCompat.deleteBrowsingData(profile.webStorage) { done.resume(Unit) }
            }
            empty += name
        }
        prefs.edit().putStringSet(PENDING, empty.ifEmpty { null }).apply()
        return complete
    }
}
