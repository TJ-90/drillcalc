import SwiftUI
import DrillCalcUI

@main
struct DrillCalcApp: App {
    var body: some Scene {
        WindowGroup {
            // Compose reads the safe area itself, so SwiftUI must not inset the view.
            ComposeView().ignoresSafeArea(.all)
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
