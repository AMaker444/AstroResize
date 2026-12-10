package immo.onboarding

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import immo.customizer.AppAppearance
import immo.customizer.AppLocale
import immo.customizer.CustomizerActivity
import immo.customizer.SettingsColors
import io.github.suqi8.coui.kmp.theme.COUITheme

class OnboardingActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppAppearance.load(this)
        AppLocale.getSelectedTag(this)
        val replay = intent.getBooleanExtra(EXTRA_REPLAY, false)
        val initialStep = intent.getStringExtra(EXTRA_INITIAL_STEP)
        if (!replay && initialStep == null && OnboardingPreferences.isCompleted(this)) {
            openMainAndFinish()
            return
        }
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        setContent {
            val colors = SettingsColors(dark = false)
            COUITheme(colors = colors.scheme) {
                OnboardingScreen(
                    initialStepName = initialStep,
                    onLanguageApplied = { stepName ->
                        intent.putExtra(EXTRA_INITIAL_STEP, stepName)
                        intent.putExtra(EXTRA_REPLAY, true)
                        recreate()
                    },
                    onFinished = { openMainAndFinish() },
                )
            }
        }
    }

    private fun openMainAndFinish() {
        startActivity(
            Intent(this, CustomizerActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
        )
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_REPLAY = "replay_setup"
        const val EXTRA_INITIAL_STEP = "initial_step"
    }
}
