import XCTest

// Uygulamayi bir insan gibi kullanir: adini ve oda kodunu yazar, siteyi acar, sinema moduna girer.
final class AppTests: XCTestCase {
    let out = "/tmp/swtest"
    var n = 0
    let app = XCUIApplication()

    override func setUp() { continueAfterFailure = true }

    func shot(_ name: String, tree: Bool = false) {
        n += 1
        let base = String(format: "%@/%02d-%@", out, n, name)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: base + ".png"))
        if tree { try? app.debugDescription.write(toFile: base + ".txt", atomically: true, encoding: .utf8) }
    }
    func results() -> String { FileManager.default.contents(atPath: out + "/results.json").flatMap { String(data: $0, encoding: .utf8) } ?? "" }
    func waitFor(_ s: String, _ sec: Double) -> Bool {
        let end = Date().addingTimeInterval(sec)
        while Date() < end { if results().contains(s) { return true }; usleep(400_000) }
        return false
    }
    func type(_ id: String, _ t: String) {
        let f = app.textFields[id]
        guard f.waitForExistence(timeout: 20) else { print("YOK:", id); return }
        f.tap(); sleep(1)
        if let v = f.value as? String, !v.isEmpty, v != f.placeholderValue { f.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: v.count)) }
        f.typeText(t)
    }

    func testApp() throws {
        app.launchEnvironment = ["SW_TEST_URL": "http://localhost:8000/", "SW_RESET": "1"]
        app.launch()
        sleep(3); shot("ana-ekran", tree: true)
        type("name", "iPhone")
        type("room", "test")
        if !app.textFields["server"].exists { app.buttons["serverToggle"].tap() }
        type("server", "wss://localhost:8443\n")
        sleep(1); shot("dolu")
        let site = app.buttons["site-test"]
        for _ in 0..<4 where !site.isHittable { app.swipeUp(velocity: .slow) }
        site.tap()
        sleep(6); shot("site", tree: true)

        _ = waitFor("SINEMA_BEKLE", 200)
        shot("sohbet-oncesi")
        app.buttons["theater"].tap()
        sleep(4); shot("sinema", tree: true)
        _ = waitFor("SOHBET_BEKLE", 60)
        sleep(1); shot("sinema-mesaj")
        let bubble = app.webViews.staticTexts["💬"].firstMatch
        if bubble.exists && bubble.isHittable { bubble.tap(); sleep(2); shot("sinema-sohbet", tree: true) }
        _ = waitFor("CIKIS_BEKLE", 60)
        let web = app.webViews.firstMatch
        let x = app.webViews.buttons.matching(NSPredicate(format: "label CONTAINS 'Exit theater' OR label CONTAINS 'Sinema modundan'")).firstMatch
        if !x.exists || !x.isHittable { web.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.15)).tap(); sleep(1) }
        shot("sinema-kontrol"); // Kontroller gizliyken ilk dokunus sadece onlari gosterir, 3,5 sn icinde ikinci dokunus cikarir
        let c = web.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: x.frame.midX - web.frame.minX, dy: x.frame.midY - web.frame.minY))
        c.tap(); sleep(1)
        for _ in 0..<4 where !app.buttons["home"].exists { c.tap(); usleep(900_000) }
        sleep(3); shot("sinema-cikis")
        _ = waitFor("\"done\": true", 90)

        // Gercek siteler: panel siteye ragmen aciliyor mu (video oynatmaya calismiyoruz)
        app.buttons["home"].tap(); sleep(2); shot("eve-donus")
        for (i, link) in ["https://www.w3.org/2010/05/video/mediaevents.html", "https://vimeo.com/76979871", "https://m.youtube.com/watch?v=aqz-KE-bpKQ"].enumerated() {
            for _ in 0..<4 where !app.textFields["address"].isHittable { app.swipeUp(velocity: .slow) }
            type("address", link + "\n")
            for k in 1...4 { sleep(8); shot("video\(i)-\(k)") }
            app.buttons["home"].tap(); sleep(2)
        }
        for id in ["yt", "nf"] {
            let b = app.buttons["site-" + id]
            for _ in 0..<4 where !b.isHittable { app.swipeUp(velocity: .slow) }
            if !b.exists { print("YOK:", id); continue }
            b.tap(); sleep(10); shot("site-" + id)
            sleep(id == "yt" ? 15 : 5); shot("site-" + id + "-2", tree: true)
            print("YOK: baglanti " + id, app.webViews.staticTexts["2 people"].exists ? "VAR" : "YOK")
            app.buttons["home"].tap(); sleep(2)
        }
    }
}
