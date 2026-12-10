package immo.onboarding

import android.content.Context

object OnboardingPreferences {
    private const val PREFS_NAME = "astroresize_onboarding"
    private const val KEY_COMPLETED = "completed_v1"

    fun isCompleted(context: Context): Boolean =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_COMPLETED, false)

    fun setCompleted(context: Context, completed: Boolean): Boolean =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COMPLETED, completed)
            .commit()
}
