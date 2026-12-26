import Foundation

let isTurkish = (Locale.preferredLanguages.first ?? "").hasPrefix("tr")
func L(_ tr: String, _ en: String) -> String { isTurkish ? tr : en }

/// Eklentinin chrome.storage.local deposunun uygulamadaki karsiligi (oda, ad, cikartmalar, konumlar).
final class Store: ObservableObject {
    static let shared = Store()
    @Published private(set) var data: [String: Any] = [:]
    private let file: URL

    private init() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        file = dir.appendingPathComponent("syncwatch.json")
        let env = ProcessInfo.processInfo.environment
        if env["SW_RESET"] == nil, let d = try? Data(contentsOf: file),
           let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] { data = o }
    }

    /// Bos birakilan sunucu kutusunun varsayilani: Info.plist -> SWDefaultServer
    static var defaultServer: String { (Bundle.main.object(forInfoDictionaryKey: "SWDefaultServer") as? String) ?? "" }

    func get(_ key: String) -> String {
        guard let v = data["sw_" + key] else { return "" }
        return "\(v)"
    }

    func set(_ key: String, _ value: String) { merge(["sw_" + key: value]) }

    func merge(_ o: [String: Any]) {
        for (k, v) in o { data[k] = v }
        save()
    }

    var json: String {
        guard let d = try? JSONSerialization.data(withJSONObject: data), let s = String(data: d, encoding: .utf8) else { return "{}" }
        return s
    }

    private func save() {
        guard let d = try? JSONSerialization.data(withJSONObject: data) else { return }
        let url = file
        DispatchQueue.global(qos: .utility).async { try? d.write(to: url, options: .atomic) }
    }

    static func newRoomCode() -> String {
        let words = ["film", "dizi", "popcorn", "cinema", "sofa", "movie", "night", "party"]
        let chars = Array("abcdefghjkmnpqrstuvwxyz23456789")
        return words.randomElement()! + "-" + String((0..<6).map { _ in chars.randomElement()! })
    }
}
