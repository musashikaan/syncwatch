import SwiftUI
import WebKit

/// Uygulamanin icindeki tarayici: her sayfaya eklentinin content.js dosyasini ekler.
final class WebModel: NSObject, ObservableObject {
    @Published var isOpen = false
    @Published var address = ""
    @Published var canGoBack = false
    @Published var loading = false
    @Published var progress = 0.0
    @Published var theater = false
    @Published var message = ""
    private(set) var webView: WKWebView?
    private var watchers: [NSKeyValueObservation] = []
    /// Eklenti kodu sayfanin kendi kodundan ayri bir dunyada calisir (Safari uzantilarindaki gibi)
    private let world = WKContentWorld.world(name: "SyncWatch")
    private lazy var sockets = Sockets { [weak self] id, what, data in
        guard let self, let w = self.webView else { return }
        w.callAsyncJavaScript("globalThis.__swSocket && globalThis.__swSocket(id, what, data)",
                              arguments: ["id": id, "what": what, "data": data], in: nil, in: self.world, completionHandler: nil)
    }

    static func url(from text: String) -> URL? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return nil }
        if let u = URL(string: t), ["http", "https"].contains(u.scheme?.lowercased() ?? ""), u.host != nil { return u }
        if !t.contains(" "), t.contains("."), let u = URL(string: "https://" + t), u.host != nil { return u }
        var c = URLComponents(string: "https://m.youtube.com/results")!
        c.queryItems = [URLQueryItem(name: "search_query", value: t)]
        return c.url
    }

    func open(_ url: URL) {
        let w = webView ?? make()
        isOpen = true
        UIApplication.shared.isIdleTimerDisabled = true      // izlerken ekran kapanmasin
        go(url, in: w)
    }

    func go(_ url: URL, in w: WKWebView? = nil) {
        guard let v = w ?? webView else { return }
        v.customUserAgent = Self.agent(for: url)
        v.load(URLRequest(url: url))
    }

    /// Netflix telefon tarayicisina oynatici vermiyor, ona Mac Safari'si gibi gorunuyoruz
    private static func agent(for url: URL) -> String? {
        guard url.host()?.hasSuffix("netflix.com") == true, UIDevice.current.userInterfaceIdiom == .phone else { return nil }
        return "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/\(UIDevice.current.systemVersion) Safari/605.1.15"
    }

    func close() {
        if theater { theater = false; AppDelegate.rotate(landscape: false) }
        watchers = []
        sockets.closeAll()
        webView?.stopLoading()
        webView?.configuration.userContentController.removeAllScriptMessageHandlers()
        webView?.removeFromSuperview()
        webView = nil                                       // sayfa kapaninca oda baglantisi da kapanir
        isOpen = false
        UIApplication.shared.isIdleTimerDisabled = false
    }

    func toggleTheater() { webView?.evaluateJavaScript("window.__swTheater && window.__swTheater.toggle(); 0", in: nil, in: world) }

    private func script(_ name: String, _ w: WKContentWorld, start: Bool = false) -> WKUserScript {
        let url = Bundle.main.url(forResource: name, withExtension: "js")!
        let src = (try? String(contentsOf: url, encoding: .utf8)) ?? ""
        // Hesap giris sayfalarina hicbir sey ekleme
        let guarded = "if (!/^(accounts\\.google\\.com|appleid\\.apple\\.com|login\\.)/.test(location.hostname)) {\n\(src)\n}"
        return WKUserScript(source: guarded, injectionTime: start ? .atDocumentStart : .atDocumentEnd, forMainFrameOnly: true, in: w)
    }

    private func make() -> WKWebView {
        let c = WKWebViewConfiguration()
        c.allowsInlineMediaPlayback = true
        c.mediaTypesRequiringUserActionForPlayback = []     // arkadasin "oynat" deyince dokunmadan baslasin
        c.allowsAirPlayForMediaPlayback = true
        c.allowsPictureInPictureMediaPlayback = true
        c.applicationNameForUserAgent = "Version/\(UIDevice.current.systemVersion) Mobile/15E148 Safari/604.1"
        let u = c.userContentController
        u.addScriptMessageHandler(self, contentWorld: world, name: "store")
        u.add(WeakHandler(self), contentWorld: world, name: "sw")
        u.addUserScript(script("netflix", .page, start: true))
        u.addUserScript(script("viewport", world))
        u.addUserScript(script("page", .page))
        u.addUserScript(script("bridge", world))
        u.addUserScript(script("content", world))
        u.addUserScript(script("theater", world))
        let w = WKWebView(frame: .zero, configuration: c)
        w.navigationDelegate = self
        w.uiDelegate = self
        w.allowsBackForwardNavigationGestures = true
        w.isOpaque = false
        w.backgroundColor = .black
        w.scrollView.backgroundColor = .black
        #if DEBUG
        w.isInspectable = true
        #endif
        watchers = [
            w.observe(\.url) { [weak self] w, _ in self?.address = w.url?.host()?.replacingOccurrences(of: "www.", with: "") ?? "" },
            w.observe(\.canGoBack) { [weak self] w, _ in self?.canGoBack = w.canGoBack },
            w.observe(\.isLoading) { [weak self] w, _ in self?.loading = w.isLoading },
            w.observe(\.estimatedProgress) { [weak self] w, _ in self?.progress = w.estimatedProgress },
        ]
        webView = w
        return w
    }

    func flash(_ t: String) {
        message = t
        DispatchQueue.main.asyncAfter(deadline: .now() + 3) { [weak self] in if self?.message == t { self?.message = "" } }
    }
}

/// WKUserContentController modeli elinde tutup bellekte birakmasin
private final class WeakHandler: NSObject, WKScriptMessageHandler {
    weak var model: WebModel?
    init(_ m: WebModel) { model = m }
    func userContentController(_ c: WKUserContentController, didReceive m: WKScriptMessage) { model?.received(m.body) }
}

extension WebModel: WKScriptMessageHandlerWithReply, WKNavigationDelegate, WKUIDelegate {
    func received(_ body: Any) {
        guard let o = body as? [String: Any], o["type"] as? String == "theater" else { return }
        if o["error"] != nil { flash(L("Bu sayfada video bulunamadı, önce videoyu aç", "No video on this page, open one first")); return }
        let on = o["on"] as? Bool ?? false
        guard on != theater else { return }
        theater = on
        AppDelegate.rotate(landscape: on)
    }

    // Eklentinin ayar deposu
    func userContentController(_ c: WKUserContentController, didReceive message: WKScriptMessage, replyHandler: @escaping (Any?, String?) -> Void) {
        guard let o = message.body as? [String: Any], let op = o["op"] as? String else { return replyHandler(nil, "bad") }
        if op == "get" { return replyHandler(Store.shared.json, nil) }
        if op == "set", let s = o["data"] as? String, let d = s.data(using: .utf8),
           let v = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
            Store.shared.merge(v.filter { $0.key.hasPrefix("sw_") })
            return replyHandler(true, nil)
        }
        let id = o["id"] as? String ?? ""
        switch op {
        case "wsOpen":
            guard let s = o["url"] as? String, let u = URL(string: s), ["ws", "wss"].contains(u.scheme?.lowercased() ?? "") else { return replyHandler(nil, "bad url") }
            sockets.open(id, u)
        case "wsSend": sockets.send(id, o["data"] as? String ?? "")
        case "wsClose": sockets.close(id)
        default: return replyHandler(nil, "bad")
        }
        replyHandler(true, nil)
    }

    // Yeni sayfa geldi: eski sayfanin oda baglantisi kapansin
    func webView(_ w: WKWebView, didCommit n: WKNavigation!) { sockets.closeAll() }

    func webView(_ w: WKWebView, decidePolicyFor a: WKNavigationAction, preferences: WKWebpagePreferences, decisionHandler: @escaping (WKNavigationActionPolicy, WKWebpagePreferences) -> Void) {
        // Siteler kendi uygulamalarini (youtube://, nflx://, App Store) acmaya calisir: burada kal
        let scheme = a.request.url?.scheme?.lowercased() ?? ""
        guard ["http", "https", "about", "blob", "data"].contains(scheme) else { return decisionHandler(.cancel, preferences) }
        if a.targetFrame?.isMainFrame ?? true, let host = a.request.url?.host(), host.hasSuffix("apps.apple.com") || host.hasSuffix("itunes.apple.com") {
            return decisionHandler(.cancel, preferences)
        }
        // Netflix'e baska bir sayfadaki linkten gelindiyse kimligi degistirip yeniden ac
        if a.targetFrame?.isMainFrame ?? false, a.request.httpMethod == "GET", let u = a.request.url, Self.agent(for: u) ?? "" != w.customUserAgent ?? "" {
            decisionHandler(.cancel, preferences)
            return go(u)
        }
        decisionHandler(.allow, preferences)
    }

    func webView(_ w: WKWebView, didStartProvisionalNavigation n: WKNavigation!) {
        if theater { theater = false; AppDelegate.rotate(landscape: false) }
    }

    func webView(_ w: WKWebView, didFailProvisionalNavigation n: WKNavigation!, withError e: Error) {
        if (e as NSError).code != NSURLErrorCancelled { flash(e.localizedDescription) }
    }

    func webViewWebContentProcessDidTerminate(_ w: WKWebView) { sockets.closeAll(); w.reload() }

    // Yeni sekme isteyen linkler ayni pencerede acilsin
    func webView(_ w: WKWebView, createWebViewWith c: WKWebViewConfiguration, for a: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if a.targetFrame == nil { w.load(a.request) }
        return nil
    }
}

struct WebContainer: UIViewRepresentable {
    let view: WKWebView
    func makeUIView(context: Context) -> WKWebView { view }
    func updateUIView(_ v: WKWebView, context: Context) {}
}

struct BrowserView: View {
    @ObservedObject var web: WebModel
    @State private var editing = false
    @State private var text = ""

    var body: some View {
        VStack(spacing: 0) {
            if let v = web.webView { WebContainer(view: v) }
            if !web.theater { toolbar }
        }
        .background(Color.black.ignoresSafeArea())
        .ignoresSafeArea(.keyboard, edges: .bottom)
        .statusBarHidden(web.theater)
        .persistentSystemOverlays(web.theater ? .hidden : .automatic)
        .overlay(alignment: .bottom) {
            if !web.message.isEmpty {
                Text(web.message).font(.footnote).padding(.horizontal, 14).padding(.vertical, 10)
                    .background(.ultraThinMaterial, in: Capsule()).padding(.bottom, 70)
            }
        }
        .alert(L("Site ya da video linki", "Site or video link"), isPresented: $editing) {
            TextField("youtube.com/watch?v=...", text: $text).textInputAutocapitalization(.never).autocorrectionDisabled()
            Button(L("Aç", "Open")) { if let u = WebModel.url(from: text) { web.go(u) } }
            Button(L("Vazgeç", "Cancel"), role: .cancel) {}
        }
    }

    private var toolbar: some View {
        VStack(spacing: 0) {
            ProgressView(value: web.progress).opacity(web.loading ? 1 : 0).frame(height: 2)
            HStack(spacing: 4) {
                icon("house.fill", L("Ana ekran", "Home"), "home") { web.close() }
                icon("chevron.left", L("Geri", "Back"), "back") { web.webView?.goBack() }.disabled(!web.canGoBack)
                Button { text = web.webView?.url?.absoluteString ?? ""; editing = true } label: {
                    Text(web.address.isEmpty ? "…" : web.address).font(.footnote).lineLimit(1)
                        .frame(maxWidth: .infinity).frame(height: 36).background(.quaternary, in: Capsule())
                }
                .buttonStyle(.plain).accessibilityIdentifier("addressBar")
                icon("arrow.clockwise", L("Yenile", "Reload"), "reload") { web.webView?.reload() }
                icon("rectangle.inset.filled", L("Sinema modu", "Theater mode"), "theater") { web.toggleTheater() }
            }
            .padding(.horizontal, 8).padding(.vertical, 5)
        }
        .background(Color(white: 0.09))
    }

    private func icon(_ system: String, _ label: String, _ id: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Image(systemName: system).frame(width: 44, height: 44) }
            .accessibilityLabel(label).accessibilityIdentifier(id)
    }
}
