import SwiftUI

@main
struct SyncWatchApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @StateObject private var store = Store.shared
    @StateObject private var web = WebModel()

    var body: some Scene {
        WindowGroup {
            ZStack {
                if web.isOpen {
                    BrowserView(web: web)
                } else {
                    HomeView(open: { web.open($0) })
                }
            }
            .environmentObject(store)
            .preferredColorScheme(.dark)
            .tint(Color("Brand"))
            // syncwatch://join?room=film-abc123
            .onOpenURL { url in
                guard url.scheme == "syncwatch",
                      let room = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "room" })?.value,
                      !room.isEmpty else { return }
                web.close()
                store.set("room", String(room.prefix(32)))
            }
        }
    }
}

/// Sinema modunda ekrani yatay kilitlemek icin
final class AppDelegate: NSObject, UIApplicationDelegate {
    static var mask: UIInterfaceOrientationMask = .allButUpsideDown
    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        UIDevice.current.userInterfaceIdiom == .pad ? .all : Self.mask
    }

    static func rotate(landscape: Bool) {
        guard UIDevice.current.userInterfaceIdiom == .phone,
              let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
        mask = landscape ? .landscape : .portrait
        scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: landscape ? .landscapeRight : .portrait)) { _ in }
        // Once dik konuma don, sonra kullanici telefonu cevirirse ekran yine donebilsin
        if !landscape {
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
                guard mask == .portrait else { return }
                mask = .allButUpsideDown
                scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
            }
        }
    }
}
