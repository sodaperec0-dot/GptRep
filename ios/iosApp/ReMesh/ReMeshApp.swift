import SwiftUI
import ComposeApp

@main
struct ReMeshApplication: App {
    var body: some Scene {
        WindowGroup { ComposeRoot().ignoresSafeArea(.keyboard) }
    }
}
struct ComposeRoot: UIViewControllerRepresentable {
    private let store = KeychainStore()
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(store: store)
    }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
