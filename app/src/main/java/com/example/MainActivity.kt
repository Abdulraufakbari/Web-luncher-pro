package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import com.example.ui.MainAppScreen
import com.example.ui.WebLauncherViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: WebLauncherViewModel
    private var initialShortcutAction by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Create the ViewModel using standard constructor injection
        viewModel = ViewModelProvider(this)[WebLauncherViewModel::class.java]

        // Handle incoming shortcut actions
        handleShortcutIntent(intent)

        // Setup dynamic launcher application shortcuts
        setupDynamicShortcuts(this)

        setContent {
            MyApplicationTheme {
                MainAppScreen(
                    viewModel = viewModel,
                    initialShortcutAction = initialShortcutAction
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            // Check for clipboard links automatically whenever users return to the app and windows have gained focus
            viewModel.checkClipboardForLinks()
        }
    }

    private fun handleShortcutIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action == "ACTION_OPEN_FAVORITES" || action == "ACTION_OPEN_LAST_LINK") {
            initialShortcutAction = action
        }
    }

    private fun setupDynamicShortcuts(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            val shortcutManager = context.getSystemService(ShortcutManager::class.java) ?: return

            // Shortcut #1: Open Favorite Links directly
            val favoriteShortcutIntent = Intent(context, MainActivity::class.java).apply {
                action = "ACTION_OPEN_FAVORITES"
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            val favoriteShortcut = ShortcutInfo.Builder(context, "shortcut_favorites")
                .setShortLabel("خوښ شوي لینکونه")
                .setLongLabel("خوښ شوي خلاص کړئ")
                .setIcon(Icon.createWithResource(context, android.R.drawable.btn_star_big_on))
                .setIntent(favoriteShortcutIntent)
                .build()

            // Shortcut #2: Open Last visited link directly
            val lastLinkShortcutIntent = Intent(context, MainActivity::class.java).apply {
                action = "ACTION_OPEN_LAST_LINK"
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            val lastLinkShortcut = ShortcutInfo.Builder(context, "shortcut_last_link")
                .setShortLabel("وروستی لینک")
                .setLongLabel("وروستی لینک خلاص کړئ")
                .setIcon(Icon.createWithResource(context, android.R.drawable.ic_menu_recent_history))
                .setIntent(lastLinkShortcutIntent)
                .build()

            try {
                shortcutManager.dynamicShortcuts = listOf(favoriteShortcut, lastLinkShortcut)
            } catch (e: Exception) {
                // Fail-safe for platform variances
            }
        }
    }
}
