package ru.mesh.expressive.data.local

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.credentials.CreateCredentialException
import android.credentials.CreateCredentialRequest
import android.credentials.CreateCredentialResponse
import android.credentials.CredentialManager
import android.credentials.CredentialOption
import android.credentials.GetCredentialException
import android.credentials.GetCredentialRequest
import android.credentials.GetCredentialResponse
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.mesh.expressive.shared.ReMeshCredential
import kotlin.coroutines.resume

internal sealed interface PasswordManagerResult {
    data class Success(val invite: String, val accountId: String) : PasswordManagerResult
    data object Cancelled : PasswordManagerResult
    data object NotAvailable : PasswordManagerResult
    data class Error(val message: String) : PasswordManagerResult
}

internal sealed interface BiometricResult {
    data object Verified : BiometricResult
    data object Cancelled : BiometricResult
    data object NotEnrolled : BiometricResult
    data class Error(val message: String) : BiometricResult
}

/**
 * Integrates Android's built-in Credential Manager (API 34+: Google Password Manager, Samsung Pass,
 * Bitwarden, KeePass, etc.) and BiometricPrompt (API 28+: fingerprint / face / device PIN)
 * with zero extra third-party dependencies.
 */
internal object SocialCredentialAuth {
    private const val TYPE_PASSWORD_CREDENTIAL = "android.credentials.TYPE_PASSWORD_CREDENTIAL"
    private const val BUNDLE_KEY_ID = "androidx.credentials.BUNDLE_KEY_ID"
    private const val BUNDLE_KEY_PASSWORD = "androidx.credentials.BUNDLE_KEY_PASSWORD"

    fun isPasswordManagerSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    /**
     * Prompts the user's system Password Manager (API 34+) to save their ReMesh Social key.
     */
    suspend fun saveToPasswordManager(
        context: Context,
        accountLabel: String,
        invite: String,
    ): PasswordManagerResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return PasswordManagerResult.NotAvailable
        }
        val activity = findActivity(context) ?: return PasswordManagerResult.Error("Не удалось открыть менеджер паролей.")
        val token = ReMeshCredential.parse(invite)
            ?: return PasswordManagerResult.Error("Некорректный ключ аккаунта.")
        val manager = activity.getSystemService(CredentialManager::class.java)
            ?: return PasswordManagerResult.NotAvailable

        val userId = accountLabel.trim().ifBlank { "ReMesh Social" }
        val credentialData = Bundle().apply {
            putString(BUNDLE_KEY_ID, userId)
            putString(BUNDLE_KEY_PASSWORD, token)
        }
        val request = CreateCredentialRequest.Builder(TYPE_PASSWORD_CREDENTIAL, credentialData, Bundle())
            .setIsSystemProviderRequired(false)
            .setAlwaysSendAppInfoToProvider(true)
            .build()

        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                manager.createCredential(
                    activity,
                    request,
                    signal,
                    ContextCompat.getMainExecutor(activity),
                    object : OutcomeReceiver<CreateCredentialResponse, CreateCredentialException> {
                        override fun onResult(result: CreateCredentialResponse) {
                            if (cont.isActive) cont.resume(PasswordManagerResult.Success(ReMeshCredential.invite(token), userId))
                        }

                        override fun onError(error: CreateCredentialException) {
                            if (!cont.isActive) return
                            val result = when (error.type) {
                                CreateCredentialException.TYPE_USER_CANCELED -> PasswordManagerResult.Cancelled
                                CreateCredentialException.TYPE_NO_CREATE_OPTIONS ->
                                    PasswordManagerResult.Error("На устройстве не включён менеджер паролей (Google / Samsung Pass / Bitwarden).")
                                else -> PasswordManagerResult.Error("Не удалось сохранить ключ в менеджер паролей.")
                            }
                            cont.resume(result)
                        }
                    }
                )
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(PasswordManagerResult.Error("Менеджер паролей недоступен."))
            }
        }
    }

    /**
     * Prompts the user's system Password Manager (with fingerprint / screen lock) to retrieve a saved ReMesh Social key.
     */
    suspend fun signInWithPasswordManager(context: Context): PasswordManagerResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return PasswordManagerResult.NotAvailable
        }
        val activity = findActivity(context) ?: return PasswordManagerResult.Error("Не удалось открыть менеджер паролей.")
        val manager = activity.getSystemService(CredentialManager::class.java)
            ?: return PasswordManagerResult.NotAvailable

        val option = CredentialOption.Builder(TYPE_PASSWORD_CREDENTIAL, Bundle(), Bundle())
            .setIsSystemProviderRequired(false)
            .build()
        val request = GetCredentialRequest.Builder(Bundle())
            .addCredentialOption(option)
            .build()

        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                manager.getCredential(
                    activity,
                    request,
                    signal,
                    ContextCompat.getMainExecutor(activity),
                    object : OutcomeReceiver<GetCredentialResponse, GetCredentialException> {
                        override fun onResult(result: GetCredentialResponse) {
                            if (!cont.isActive) return
                            val data = result.credential.data
                            val rawPassword = data.getString(BUNDLE_KEY_PASSWORD).orEmpty()
                            val accountId = data.getString(BUNDLE_KEY_ID).orEmpty()
                            val token = ReMeshCredential.parse(rawPassword)
                            if (token != null) {
                                cont.resume(PasswordManagerResult.Success(ReMeshCredential.invite(token), accountId))
                            } else {
                                cont.resume(PasswordManagerResult.Error("Сохранённый пароль не похож на ключ ReMesh Social."))
                            }
                        }

                        override fun onError(error: GetCredentialException) {
                            if (!cont.isActive) return
                            val res = when (error.type) {
                                GetCredentialException.TYPE_USER_CANCELED -> PasswordManagerResult.Cancelled
                                GetCredentialException.TYPE_NO_CREDENTIAL ->
                                    PasswordManagerResult.Error("В менеджере паролей пока нет сохранённого ключа ReMesh Social.")
                                else -> PasswordManagerResult.Error("Не удалось получить ключ из менеджера паролей.")
                            }
                            cont.resume(res)
                        }
                    }
                )
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(PasswordManagerResult.Error("Менеджер паролей недоступен."))
            }
        }
    }

    /**
     * Verifies the user with Fingerprint / Face Unlock / Device PIN before revealing sensitive account keys
     * or unlocking a local key-file.
     */
    suspend fun verifyBiometric(
        context: Context,
        title: String,
        subtitle: String,
    ): BiometricResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return BiometricResult.NotEnrolled
        }
        val activity = findActivity(context) ?: return BiometricResult.Error("Не удалось запустить проверку.")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = activity.getSystemService(BiometricManager::class.java)
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            val canAuth = bm?.canAuthenticate(authenticators) ?: BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
            if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                return BiometricResult.NotEnrolled
            }
        }

        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            val executor = ContextCompat.getMainExecutor(activity)
            try {
                val builder = BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle(subtitle)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                    @Suppress("DEPRECATION")
                    builder.setDeviceCredentialAllowed(true)
                } else {
                    builder.setNegativeButton("Отмена", executor) { _, _ ->
                        if (cont.isActive) cont.resume(BiometricResult.Cancelled)
                    }
                }
                builder.build().authenticate(
                    signal,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (cont.isActive) cont.resume(BiometricResult.Verified)
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (!cont.isActive) return
                            val outcome = when (errorCode) {
                                BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                                BiometricPrompt.BIOMETRIC_ERROR_CANCELED -> BiometricResult.Cancelled
                                BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS,
                                BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL,
                                BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT,
                                BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricResult.NotEnrolled
                                else -> BiometricResult.Error(errString.toString().ifBlank { "Проверка не пройдена." })
                            }
                            cont.resume(outcome)
                        }
                    }
                )
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(BiometricResult.NotEnrolled)
            }
        }
    }
}
