import SwiftUI
import ComposeApp

@main
struct ReMeshApplication: App {
    var body: some Scene {
        WindowGroup { ReMeshRoot() }
    }
}

private struct NavigationState: Equatable {
    var connected = false
    var selected = 0
    var busy = false
    var glass = true
    var dark = true
}

private final class NavigationObserver: ReMeshNavigationObserver {
    let report: (NavigationState) -> Void

    init(report: @escaping (NavigationState) -> Void) {
        self.report = report
    }

    func changed(connected: Bool, selection: Int32, busy: Bool, glass: Bool, dark: Bool) {
        report(NavigationState(connected: connected, selected: Int(selection),
                               busy: busy, glass: glass, dark: dark))
    }
}

@MainActor
private final class AppNavigation: ObservableObject {
    @Published private(set) var state = NavigationState()

    private(set) lazy var bridge = ReMeshNavigation(observer: NavigationObserver { [weak self] next in
        Task { @MainActor in
            guard let self, self.state != next else { return }
            self.state = next
        }
    })

    func select(_ index: Int) {
        guard !state.busy else { return }
        bridge.select(index: Int32(index))
    }
}

private struct ReMeshRoot: View {
    @StateObject private var navigation = AppNavigation()

    var body: some View {
        let state = navigation.state
        ComposeRoot(navigation: navigation.bridge)
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if state.connected {
                    AuroraDock(state: state, select: navigation.select)
                        .padding(.horizontal, 12)
                        .padding(.bottom, 4)
                }
            }
            .preferredColorScheme(state.dark ? .dark : .light)
    }
}

private enum Destination: Int, CaseIterable {
    case home, social, coins, ai, style

    var title: String {
        switch self {
        case .home: "Главная"
        case .social: "Social"
        case .coins: "Монеты"
        case .ai: "ИИ"
        case .style: "Стиль"
        }
    }

    var symbol: String {
        switch self {
        case .home: "house"
        case .social: "person.2"
        case .coins: "circle.hexagongrid"
        case .ai: "sparkles"
        case .style: "slider.horizontal.3"
        }
    }
}

private struct AuroraDock: View {
    let state: NavigationState
    let select: (Int) -> Void
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var textSize
    @Namespace private var navigationGlass

    var body: some View {
        Group {
            if #available(iOS 26, *), state.glass, !reduceTransparency {
                GlassEffectContainer(spacing: 4) {
                    items(native: true)
                }
            } else if state.glass && !reduceTransparency {
                items(native: false)
                    .padding(3)
                    .background(.regularMaterial, in: Capsule())
            } else {
                items(native: false)
                    .padding(3)
                    .background(Color(uiColor: .secondarySystemBackground), in: Capsule())
            }
        }
        .animation(reduceMotion ? nil : .spring(response: 0.30, dampingFraction: 0.80),
                   value: state.selected)
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Разделы ReMesh")
    }

    private func items(native: Bool) -> some View {
        HStack(spacing: 3) {
            ForEach(Destination.allCases, id: \.rawValue) { destination in
                let selected = state.selected == destination.rawValue
                if #available(iOS 26, *), native {
                    item(destination, selected: selected)
                        .glassEffect(
                            .regular.tint(selected ? Color.teal.opacity(0.28) : .clear)
                                .interactive(!state.busy && !reduceMotion),
                            in: Capsule()
                        )
                        .glassEffectID(destination.rawValue, in: navigationGlass)
                } else {
                    item(destination, selected: selected)
                        .background(selected ? Color.teal.opacity(0.20) : .clear, in: Capsule())
                }
            }
        }
    }

    private func item(_ destination: Destination, selected: Bool) -> some View {
        Button {
            select(destination.rawValue)
        } label: {
            VStack(spacing: 3) {
                Image(systemName: destination.symbol)
                    .font(.system(size: 17, weight: selected ? .semibold : .regular))
                if !textSize.isAccessibilitySize {
                    Text(destination.title)
                        .font(.caption2.weight(selected ? .semibold : .regular))
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 50)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .disabled(state.busy)
        .accessibilityLabel(destination.title)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct ComposeRoot: UIViewControllerRepresentable {
    let navigation: ReMeshNavigation

    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(store: KeychainStore(), navigation: navigation)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
