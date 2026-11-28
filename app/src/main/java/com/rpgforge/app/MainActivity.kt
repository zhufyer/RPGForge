package com.rpgforge.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rpgforge.app.ui.navigation.RpgForgeApp
import com.rpgforge.app.ui.theme.RpgForgeTheme

class MainActivity : ComponentActivity() {

    private var pendingShortcutGameId by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#050507"))
        )
        handleShortcutIntent(intent)

        setContent {
            RpgForgeTheme {
                RpgForgeApp(
                    shortcutLaunchGameId = pendingShortcutGameId,
                    onShortcutLaunchConsumed = { pendingShortcutGameId = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        if (intent?.action == ACTION_LAUNCH_GAME) {
            val id = intent.getLongExtra(EXTRA_LAUNCH_GAME_ID, -1L)
            if (id > 0L) {
                pendingShortcutGameId = id
            }
        }
    }

    companion object {
        const val ACTION_LAUNCH_GAME = "com.rpgforge.app.ACTION_LAUNCH_GAME"
        const val EXTRA_LAUNCH_GAME_ID = "extra_launch_game_id"
    }
}
