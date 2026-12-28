package com.novelreader.app.system

import android.content.Context
import android.content.SharedPreferences
import android.view.Window
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AppLockState(
    val biometricEnabled: Boolean = false,
    val flagSecureEnabled: Boolean = false,
    val autoLockGraceSeconds: Int = 30,
    val isLocked: Boolean = false,
    val lastError: String? = null
)

/**
 * Native Android BiometricPrompt + `FLAG_SECURE` privacy shield matching iOS `AppLockManager`:
 * - Applies `WindowManager.LayoutParams.FLAG_SECURE` when enabled or locked.
 * - Tracks background timestamp and locks automatically once `autoLockGraceSeconds` elapses.
 * - Notifies [onPrivacyLockStateChanged] so `BookshelfUpdateRadarService` & `OfflineDownloadManager`
 *   immediately abort active background tasks on lock.
 */
class AppLockController(
    context: Context,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val onPrivacyLockStateChanged: (Boolean) -> Unit = {}
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var backgroundedAtMs: Long? = null

    private val _state = MutableStateFlow(
        AppLockState(
            biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false),
            flagSecureEnabled = prefs.getBoolean(KEY_FLAG_SECURE, false),
            autoLockGraceSeconds = prefs.getInt(KEY_GRACE_SECONDS, 30),
            isLocked = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
        )
    )
    val state: StateFlow<AppLockState> = _state.asStateFlow()

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
        _state.update {
            it.copy(
                biometricEnabled = enabled,
                isLocked = if (!enabled) false else it.isLocked,
                lastError = null
            )
        }
        if (!enabled) onPrivacyLockStateChanged(false)
    }

    fun setFlagSecureEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FLAG_SECURE, enabled).apply()
        _state.update { it.copy(flagSecureEnabled = enabled) }
    }

    fun setAutoLockGraceSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, 600)
        prefs.edit().putInt(KEY_GRACE_SECONDS, clamped).apply()
        _state.update { it.copy(autoLockGraceSeconds = clamped) }
    }

    fun applyWindowSecureFlag(window: Window) {
        val cur = _state.value
        if (cur.flagSecureEnabled || cur.isLocked) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun onEnterBackground() {
        backgroundedAtMs = clockMs()
        if (_state.value.biometricEnabled && _state.value.autoLockGraceSeconds == 0) {
            lockNow()
        }
    }

    fun onReturnForeground() {
        val cur = _state.value
        if (!cur.biometricEnabled) return
        val bgAt = backgroundedAtMs ?: return
        val elapsedSec = (clockMs() - bgAt) / 1000L
        if (elapsedSec >= cur.autoLockGraceSeconds) {
            lockNow()
        }
    }

    fun lockNow() {
        if (!_state.value.biometricEnabled) return
        _state.update { it.copy(isLocked = true, lastError = null) }
        onPrivacyLockStateChanged(true)
    }

    fun unlock() {
        backgroundedAtMs = null
        _state.update { it.copy(isLocked = false, lastError = null) }
        onPrivacyLockStateChanged(false)
    }

    fun promptBiometricUnlock(activity: FragmentActivity) {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val manager = BiometricManager.from(activity)
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            unlock()
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlock()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    _state.update { it.copy(lastError = errString.toString()) }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("观页隐私锁")
            .setSubtitle("验证生物识别或设备密码以继续阅读")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    /**
     * Prompts biometric / device-credential verification for sensitive sub-areas such as
     * `藏书暗格（私密书架）`. Falls back cleanly to immediate [onSuccess] when no device lock
     * is enrolled.
     */
    fun authenticateSensitiveAccess(
        activity: FragmentActivity,
        title: String = "解锁藏书暗格",
        subtitle: String = "验证生物识别或设备密码以查看私密书架",
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val manager = BiometricManager.from(activity)
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            onSuccess()
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    companion object {
        private const val PREFS_NAME = "guanye_app_lock_prefs"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_FLAG_SECURE = "flag_secure"
        private const val KEY_GRACE_SECONDS = "grace_seconds"
    }
}
