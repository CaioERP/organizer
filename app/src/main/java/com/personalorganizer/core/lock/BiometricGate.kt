package com.personalorganizer.core.lock

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.personalorganizer.R

enum class LockAvailability {
    /** Há digital/biometria fraca ou PIN/padrão/senha do aparelho. */
    Available,

    /** O aparelho não tem bloqueio de tela configurado. */
    NoDeviceLock,

    /** O aparelho não suporta autenticação (ou está indisponível agora). */
    Unsupported,
}

/** Envolve `BiometricManager`/`BiometricPrompt`: biometria fraca ou credencial do aparelho. */
object BiometricGate {
    private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    fun availability(context: Context): LockAvailability =
        when (BiometricManager.from(context).canAuthenticate(AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> LockAvailability.Available
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> LockAvailability.NoDeviceLock
            else -> LockAvailability.Unsupported
        }

    /**
     * Cria o prompt ligado ao ciclo de vida da [activity]. Chame no `onCreate`: depois de girar a
     * tela, o prompt ainda aberto reencontra o callback da Activity nova. [onSuccess] só roda com
     * autenticação válida; qualquer erro ou cancelamento chama [onCancel]. Uma digital que não casou
     * não encerra o prompt.
     */
    fun createPrompt(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onCancel: () -> Unit,
    ): BiometricPrompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onCancel()
            }
        },
    )

    fun promptInfo(
        activity: FragmentActivity,
        title: String = activity.getString(R.string.lock_prompt_title),
    ): BiometricPrompt.PromptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(activity.getString(R.string.lock_prompt_subtitle))
        .setAllowedAuthenticators(AUTHENTICATORS)
        .build()
}
