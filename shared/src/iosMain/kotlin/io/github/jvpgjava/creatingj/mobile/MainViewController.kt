package io.github.jvpgjava.creatingj.mobile

import androidx.compose.ui.window.ComposeUIViewController
import io.github.jvpgjava.creatingj.mobile.ui.CreatingJApp
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController = ComposeUIViewController {
    CreatingJApp(
        secureStorage = IosSecureStorage(),
        onOpenExternalUrl = {},
    )
}
