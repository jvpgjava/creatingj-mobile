package io.github.jvpgjava.creatingj.mobile.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jvpgjava.creatingj.mobile.AndroidKeyStoreSecureStorage
import io.github.jvpgjava.creatingj.mobile.copyAndroidClipboard
import io.github.jvpgjava.creatingj.mobile.openAndroidCustomTab
import io.github.jvpgjava.creatingj.mobile.ui.CreatingJApp

class MainActivity : ComponentActivity() {
    private var deepLinkUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkUri = intent?.dataString
        val secureStorage = AndroidKeyStoreSecureStorage(applicationContext)

        setContent {
            CreatingJApp(
                secureStorage = secureStorage,
                onOpenExternalUrl = { url -> openAndroidCustomTab(this, url) },
                onCopyText = { text -> copyAndroidClipboard(this, text) },
                pendingDeepLinkUri = deepLinkUri,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkUri = intent.dataString
    }
}
