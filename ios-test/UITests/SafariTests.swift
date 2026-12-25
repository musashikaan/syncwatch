import XCTest

// Simulatordeki Safari'de eklentiyi acar, test sayfasina girer, gerekince videoya dokunur.
final class SafariTests: XCTestCase {
    let out = "/tmp/swtest"
    var n = 0

    func shot(_ name: String, _ app: XCUIApplication? = nil) {
        n += 1
        let base = String(format: "%@/%02d-%@", out, n, name)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: base + ".png"))
        if let app { try? app.debugDescription.write(toFile: base + ".txt", atomically: true, encoding: .utf8) }
    }

    // Listede asagi kayarak yaziyi bul ve dokun
    @discardableResult
    func tap(_ app: XCUIApplication, _ label: String, scrolls: Int = 12) -> Bool {
        let q = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@ OR label BEGINSWITH %@", label, label + ","))
        for i in 0...scrolls {
            let e = q.firstMatch
            if e.waitForExistence(timeout: i == 0 ? 6 : 1), e.isHittable { e.tap(); return true }
            app.swipeUp(velocity: .slow)
        }
        return false
    }

    func testSync() throws {
        // 1) Ayarlar > Uygulamalar > Safari > Uzantilar > SyncWatch
        let settings = XCUIApplication(bundleIdentifier: "com.apple.Preferences")
        settings.launch()
        shot("ayarlar", settings)
        if !tap(settings, "Safari", scrolls: 0) { tap(settings, "Apps"); shot("uygulamalar", settings); tap(settings, "Safari") }
        shot("safari", settings)
        tap(settings, "Extensions")
        shot("uzantilar", settings)
        tap(settings, "SyncWatch", scrolls: 2)
        sleep(1); shot("syncwatch", settings)
        for i in 0..<min(settings.switches.count, 2) {
            let sw = settings.switches.element(boundBy: i)
            if (sw.value as? String) == "0" { sw.coordinate(withNormalizedOffset: CGVector(dx: 0.92, dy: 0.5)).tap(); sleep(1) }
        }
        shot("acildi", settings)
        // Tum sitelere izin
        for site in ["All Websites", "Other Websites", "localhost"] {
            if tap(settings, site, scrolls: 1) { sleep(1); tap(settings, "Allow", scrolls: 0); sleep(1); shot("izin-" + site, settings); break }
        }

        // 2) Test sayfasi
        let safari = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari")
        safari.launch()
        sleep(2)
        safari.open(URL(string: "http://localhost:8000/")!)
        sleep(6)
        shot("sayfa", safari)

        // 3) Arkadasin komutlari surerken: dokunma butonu cikarsa dokun, arada goruntu al
        let end = Date().addingTimeInterval(120)
        var tapped = false
        while Date() < end {
            let b = safari.webViews.buttons.matching(NSPredicate(format: "label CONTAINS 'Tap to continue' OR label CONTAINS 'Devam etmek'")).firstMatch
            if b.exists && b.isHittable {
                shot("dokunma-butonu", safari); b.tap(); tapped = true; sleep(2); shot("dokunustan-sonra")
            }
            if let d = FileManager.default.contents(atPath: out + "/results.json"), let s = String(data: d, encoding: .utf8), s.contains("\"done\": true") { break }
            sleep(2)
            if n < 30 { shot("oynarken") }
        }
        print("dokunuldu:", tapped)

        // 4) Gercek YouTube sayfasinda panel cikiyor mu
        safari.open(URL(string: "https://m.youtube.com/watch?v=aqz-KE-bpKQ")!)
        sleep(15)
        shot("youtube", safari)
    }
}
