package io.github.jvpgjava.creatingj.mobile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeUIViewController
import io.github.jvpgjava.creatingj.mobile.ui.CreatingJApp
import platform.UIKit.UIViewController

object IosDeepLinkBridge {
    internal var latestDeepLink by mutableStateOf<String?>(null)

    fun handleIncomingUrl(url: String) {
        if (url.startsWith("creatingj://", ignoreCase = true)) {
            latestDeepLink = url
        }
    }
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    CreatingJApp(
        secureStorage = IosKeychainSecureStorage(),
        onOpenExternalUrl = { url -> openIosExternalUrl(url) },
        onCopyText = { text -> copyIosClipboard(text) },
        pendingDeepLinkUri = IosDeepLinkBridge.latestDeepLink,
    )
}
