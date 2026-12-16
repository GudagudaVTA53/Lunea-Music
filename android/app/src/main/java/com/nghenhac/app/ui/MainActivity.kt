package com.nghenhac.app.ui

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.R
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.settings.AppStyle
import com.nghenhac.app.ui.permission.AudioPermissionGate
import com.nghenhac.app.ui.theme.LuneaTheme
import com.nghenhac.app.ui.theme.StyleEnvironment
import com.nghenhac.app.ui.theme.isDark
import com.nghenhac.app.ui.theme.specFor

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appearance = appContainer.appearanceSettings
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // App vẽ xong là hiện ngay, bỏ đoạn mờ dần của hệ thống.
            splashScreen.setOnExitAnimationListener { it.remove() }
        }

        setContent {
            val flow = remember { appearance.stateFlow() }
            val state by flow.collectAsStateWithLifecycle(appearance.current())
            val dark = state.themeMode.isDark()

            LaunchedEffect(dark, state.style) { matchLaunchScreen(state.style, dark) }

            // Màu chữ trên thanh trạng thái theo giao diện sáng/tối.
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            LuneaTheme(
                darkTheme = dark,
                style = StyleEnvironment(specFor(state.style), state.effectsEnabled, state.femmeAnimations),
            ) {
                AudioPermissionGate {
                    AppRoot()
                }
            }
        }
    }

    /** Nền cửa sổ và nền trơn của lần mở sau cùng màu với giao diện, để mở app không bị chớp màu. */
    private fun matchLaunchScreen(style: AppStyle, dark: Boolean) {
        val femme = style == AppStyle.FEMME
        val background = when {
            femme && dark -> R.color.window_background_femme
            femme -> R.color.window_background_femme_light
            dark -> R.color.window_background
            else -> R.color.window_background_light
        }
        window.setBackgroundDrawableResource(background)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setSplashScreenTheme(
                when {
                    femme && dark -> R.style.Theme_Lunea_Femme
                    femme -> R.style.Theme_Lunea_FemmeLight
                    dark -> R.style.Theme_Lunea
                    else -> R.style.Theme_Lunea_Light
                },
            )
        }
    }
}
