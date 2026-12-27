package com.deskcal

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.deskcal.di.AppContainer
import com.deskcal.ui.DeskCalRoot
import com.deskcal.ui.WeekViewModel
import com.deskcal.ui.theme.DeskCalTheme
import com.deskcal.week.WeekLogic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

class MainActivity : ComponentActivity() {

    private val container: AppContainer
        get() = (application as DeskCalApp).container

    private val viewModel: WeekViewModel by viewModels {
        container.weekViewModelFactory()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        container.reminderScheduler.scheduleNext()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
        setContent {
            val settings by container.settings.settingsFlow.collectAsStateWithLifecycle()
            DeskCalTheme(textScale = settings.textScale, darkTheme = settings.darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DeskCalRoot(
                        viewModel = viewModel,
                        container = container,
                    )
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    applyNightMode()
                    delay(NIGHT_CHECK_INTERVAL_MS)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        applyNightMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }
    }

    private fun applyNightMode() {
        val s = container.settings.settingsFlow.value
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val night = s.nightModeEnabled &&
            WeekLogic.isInNightMode(hour, s.nightModeStartHour, s.nightModeEndHour)
        val lp = window.attributes
        lp.screenBrightness =
            if (night) NIGHT_BRIGHTNESS else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
    }

    companion object {
        private const val NIGHT_BRIGHTNESS = 0.06f
        private const val NIGHT_CHECK_INTERVAL_MS = 30_000L
        private const val REQ_NOTIFICATIONS = 1001
    }
}
