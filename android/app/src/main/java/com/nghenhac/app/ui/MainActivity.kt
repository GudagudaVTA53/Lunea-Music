package com.nghenhac.app.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.R
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.settings.AppStyle
import com.nghenhac.app.data.settings.ThemeColor
import com.nghenhac.app.ui.player.PlayerViewModel
import com.nghenhac.app.ui.player.rememberCoverColor
import com.nghenhac.app.ui.permission.AudioPermissionGate
import com.nghenhac.app.ui.theme.LuneaTheme
import com.nghenhac.app.ui.theme.StyleEnvironment
import com.nghenhac.app.ui.theme.isDark
import com.nghenhac.app.ui.theme.rememberThemeColors
import com.nghenhac.app.ui.theme.specFor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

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

            val cover = if (state.color == ThemeColor.COVER) playingCoverColor() else null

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
                palette = rememberThemeColors(state.color, dark, cover),
                pureBlack = state.pureBlack,
            ) {
                val background = MaterialTheme.colorScheme.background.toArgb()
                LaunchedEffect(background) { window.setBackgroundDrawable(ColorDrawable(background)) }
                AudioPermissionGate {
                    AppRoot()
                }
            }
        }
    }

    /** Màu ảnh bìa bài đang phát. Giữ màu của bài trước trong lúc ảnh mới đang tải. */
    @Composable
    private fun playingCoverColor(): androidx.compose.ui.graphics.Color? {
        val player: PlayerViewModel = viewModel()
        val uri by remember { player.state.map { it.artworkUri }.distinctUntilChanged() }
            .collectAsStateWithLifecycle(player.state.value.artworkUri)
        val color = rememberCoverColor(uri)?.toArgb()
        var last by rememberSaveable { mutableStateOf<Int?>(null) }
        SideEffect { if (color != null) last = color }
        return if (uri == null) null else (color ?: last)?.let { androidx.compose.ui.graphics.Color(it) }
    }

    /** Nền trơn của lần mở sau gần với giao diện, để mở app không bị chớp màu. */
    private fun matchLaunchScreen(style: AppStyle, dark: Boolean) {
        val femme = style == AppStyle.FEMME
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setSplashScreenTheme(
                when {
                    style == AppStyle.LUNEA -> if (dark) R.style.Theme_Lunea_Yoru else R.style.Theme_Lunea_Sakura
                    femme && dark -> R.style.Theme_Lunea_Femme
                    femme -> R.style.Theme_Lunea_FemmeLight
                    dark -> R.style.Theme_Lunea
                    else -> R.style.Theme_Lunea_Light
                },
            )
        }
    }
}
