import SwiftUI
import CreatingJShared

@main
struct CreatingJMobileApp: App {
    var body: some Scene {
        WindowGroup {
            ComposeRootView()
                .ignoresSafeArea(.keyboard)
                .onOpenURL { url in
                    IosDeepLinkBridge.shared.handleIncomingUrl(url: url.absoluteString)
                }
        }
    }
}

struct ComposeRootView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
