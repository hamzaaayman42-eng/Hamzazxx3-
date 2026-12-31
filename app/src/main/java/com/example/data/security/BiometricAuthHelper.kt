package com.example.data.security

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricCapability {
    AVAILABLE,
    NONE_ENROLLED,
    NO_HARDWARE,
    UNAVAILABLE,
}

enum class BiometricHardwareKind {
    FINGERPRINT,
    FACE,
    FACE_AND_FINGERPRINT,
    GENERIC_BIOMETRIC,
    NONE,
}

object BiometricAuthHelper {
    private const val ALLOWED_BIOMETRICS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun checkCapability(context: Context): BiometricCapability {
        val manager = BiometricManager.from(context)
        return when (manager.canAuthenticate(ALLOWED_BIOMETRICS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricCapability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapability.NONE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricCapability.NO_HARDWARE
            else -> BiometricCapability.UNAVAILABLE
        }
    }

    fun detectHardwareKind(context: Context): BiometricHardwareKind {
        if (checkCapability(context) == BiometricCapability.NO_HARDWARE) {
            return BiometricHardwareKind.NONE
        }
        val pm = context.packageManager
        val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            pm.hasSystemFeature(PackageManager.FEATURE_FACE)
        } else {
            false
        }
        return when {
            hasFace && hasFingerprint -> BiometricHardwareKind.FACE_AND_FINGERPRINT
            hasFace -> BiometricHardwareKind.FACE
            hasFingerprint -> BiometricHardwareKind.FINGERPRINT
            checkCapability(context) == BiometricCapability.AVAILABLE -> BiometricHardwareKind.GENERIC_BIOMETRIC
            else -> BiometricHardwareKind.NONE
        }
    }

    fun hardwareLabel(kind: BiometricHardwareKind, isArabic: Boolean): String = when (kind) {
        BiometricHardwareKind.FACE_AND_FINGERPRINT ->
            if (isArabic) "بصمة الإصبع أو الوجه" else "Fingerprint or Face"
        BiometricHardwareKind.FACE ->
            if (isArabic) "التعرف على الوجه" else "Face Unlock"
        BiometricHardwareKind.FINGERPRINT ->
            if (isArabic) "بصمة الإصبع" else "Fingerprint"
        BiometricHardwareKind.GENERIC_BIOMETRIC ->
            if (isArabic) "البصمة الحيوية" else "Biometrics"
        BiometricHardwareKind.NONE ->
            if (isArabic) "غير مدعومة على هذا الجهاز" else "Not supported on this device"
    }

    fun buildEnrollIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    ALLOWED_BIOMETRICS,
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        isArabic: Boolean,
        requireConfirmation: Boolean = false,
        onSuccess: () -> Unit,
        onFallbackToPassword: () -> Unit,
        onError: (String) -> Unit,
        onAttemptFailed: ((String) -> Unit)? = null,
    ) {
        val capability = checkCapability(activity)
        if (capability != BiometricCapability.AVAILABLE) {
            val message = when (capability) {
                BiometricCapability.NONE_ENROLLED ->
                    if (isArabic) "لا توجد بصمة مسجلة في إعدادات الجهاز. استخدم الرقم السري للبنك."
                    else "No biometrics enrolled on this device. Use your Bank PIN."
                BiometricCapability.NO_HARDWARE ->
                    if (isArabic) "هذا الجهاز لا يدعم المستشعر الحيوي. استخدم الرقم السري للبنك."
                    else "No biometric hardware detected. Use your Bank PIN."
                else ->
                    if (isArabic) "المصادقة الحيوية غير متاحة حالياً. استخدم الرقم السري للبنك."
                    else "Biometric authentication is currently unavailable. Use your Bank PIN."
            }
            onError(message)
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                when (errorCode) {
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_CANCELED,
                    -> onFallbackToPassword()

                    BiometricPrompt.ERROR_LOCKOUT -> onError(
                        if (isArabic) "تم إيقاف البصمة مؤقتاً بسبب محاولات خاطئة متكررة. استخدم الرقم السري."
                        else "Biometrics temporarily locked due to too many attempts. Use your Bank PIN."
                    )

                    BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> onError(
                        if (isArabic) "تم قفل البصمة نهائياً لحماية جهازك. استخدم الرقم السري أو افتح الجهاز برمز القفل."
                        else "Biometrics permanently locked. Unlock device with screen lock or use Bank PIN."
                    )

                    BiometricPrompt.ERROR_HW_UNAVAILABLE,
                    BiometricPrompt.ERROR_HW_NOT_PRESENT,
                    -> onError(
                        if (isArabic) "المستشعر الحيوي غير متاح حالياً. استخدم الرقم السري للبنك."
                        else "Biometric sensor unavailable. Use your Bank PIN."
                    )

                    BiometricPrompt.ERROR_NO_BIOMETRICS -> onError(
                        if (isArabic) "لا توجد بصمة أو وجه مسجل. أضفها في إعدادات الجهاز أو استخدم الرقم السري."
                        else "No fingerprint or face enrolled. Add one in Settings or use Bank PIN."
                    )

                    else -> onError(
                        errString.toString().ifBlank {
                            if (isArabic) "تعذر التحقق الحيوي. استخدم الرقم السري."
                            else "Biometric verification failed. Use your Bank PIN."
                        }
                    )
                }
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                onAttemptFailed?.invoke(
                    if (isArabic) "لم يتم التعرف. حاول مرة أخرى أو استخدم الرقم السري."
                    else "Not recognized. Try again or use your Bank PIN."
                )
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(ALLOWED_BIOMETRICS)
            .setConfirmationRequired(requireConfirmation)
            .build()

        prompt.authenticate(promptInfo)
    }
}
