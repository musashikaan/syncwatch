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

    override func setUp() { continueAfterFailure = true }

    func testSync() throws {
        // 1) Ayarlar > Uygulamalar > Safari > Uzantilar > SyncWatch
        let settings = XCUIApplication(bundleIdentifier: "com.apple.Preferences")
        settings.launch()
        shot("ayarlar", settings)
        if !tap(settings, "Safari", scrolls: 0) { tap(settings, "Apps"); shot("uygulamalar", settings); tap(settings, "Safari") }
        shot("safari", settings)
        tap(settings, "Extensions")
        shot("uzantilar", settings)
        tap(settings, "SyncWatch – Watch Together", scrolls: 1)
        _ = settings.switches.firstMatch.waitForExistence(timeout: 20)
        shot("syncwatch", settings)
        let sw = settings.switches.firstMatch
        if sw.exists, (sw.value as? String) != "1" {
            sw.coordinate(withNormalizedOffset: CGVector(dx: 0.92, dy: 0.5)).tap(); sleep(3)
            if (sw.value as? String) != "1" { sw.switches.firstMatch.tap(); sleep(3) }
        }
        shot("acildi", settings)
        // Tum sitelere izin
        for site in ["All Websites", "Other Websites", "localhost"] {
            if tap(settings, site, scrolls: site == "All Websites" ? 2 : 0) {
                sleep(2); shot("izin", settings)
                tap(settings, "Allow", scrolls: 0); sleep(2); shot("izin-verildi", settings); break
            }
        }

        // 2) Test sayfasi
        let safari = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari")
        safari.launch()
        sleep(2)
        safari.open(URL(string: "http://localhost:8000/")!)
        sleep(25)
        shot("sayfa", safari)
        // Safari'nin tanitim balonu ilk dokunusu yutuyor: once onu kapat
        for l in ["Close", "close", "Dismiss", "dismiss popup"] {
            let c = safari.buttons[l].firstMatch
            if c.exists && c.isHittable { c.tap(); sleep(1); break }
        }
        // Izin penceresi cikarsa kabul et
        for t in ["Always Allow", "Always Allow on Every Website", "Allow for One Day"] {
            let b = safari.buttons[t]
            if b.exists && b.isHittable { b.tap(); sleep(2); shot("izin-penceresi", safari) }
        }

        // 3) Arkadasin komutlari surerken: dokunma butonu cikarsa dokun, arada goruntu al
        let end = Date().addingTimeInterval(400)
        var tapped = false, turn = 0
        while Date() < end {
            let b = safari.webViews.buttons.matching(NSPredicate(format: "label CONTAINS 'Tap to continue' OR label CONTAINS 'Devam etmek'")).firstMatch
            if b.exists && b.isHittable {
                shot("dokunma-butonu", safari); b.tap(); tapped = true; sleep(2); shot("dokunustan-sonra")
            }
            if let d = FileManager.default.contents(atPath: out + "/results.json"), let s = String(data: d, encoding: .utf8), s.contains("\"done\": true") { break }
            sleep(3)
            turn += 1
            if turn % 4 == 0 && n < 20 { shot("oynarken") }
        }
        print("dokunuldu:", tapped)
    }
}
