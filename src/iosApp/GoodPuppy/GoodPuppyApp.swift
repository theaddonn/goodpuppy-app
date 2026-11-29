import Shared
import SwiftUI
import UIKit

/// A shell around the shared Kotlin app; see `IosApp.kt`.
@main
struct GoodPuppyApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    var body: some Scene {
        WindowGroup {
            ComposeView()
                // Compose handles the safe areas and the keyboard itself.
                .ignoresSafeArea()
                // Both `goodpuppy://` links and, where enabled, universal links.
                .onOpenURL { url in IosApp.shared.openLink(link: url.absoluteString) }
        }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        // The notification delegate and the background task have to be in place before this returns.
        IosApp.shared.start()
        return true
    }
}

private struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        IosApp.shared.viewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
