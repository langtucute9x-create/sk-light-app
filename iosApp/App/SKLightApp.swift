import SwiftUI
import SKLightUi

@main
struct SKLightApp: App {
    var body: some Scene { WindowGroup { ComposeView().ignoresSafeArea() } }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { MainViewControllerKt.MainViewController() }
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
