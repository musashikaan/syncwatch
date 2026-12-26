import Foundation

/// Oda baglantilari. Sayfadaki bridge.js bunu normal bir WebSocket gibi kullanir.
final class Sockets: NSObject, URLSessionWebSocketDelegate {
    private var tasks: [String: URLSessionWebSocketTask] = [:]
    private let event: (String, String, String) -> Void
    private lazy var session = URLSession(configuration: .default, delegate: self, delegateQueue: .main)

    init(event: @escaping (String, String, String) -> Void) { self.event = event }

    func open(_ id: String, _ url: URL) {
        let t = session.webSocketTask(with: url)
        t.maximumMessageSize = 8 * 1024 * 1024          // cikartmalar
        t.taskDescription = id
        tasks[id] = t
        t.resume()
        listen(id, t)
    }

    func send(_ id: String, _ text: String) {
        guard let t = tasks[id] else { return }
        t.send(.string(text)) { [weak self] e in if e != nil { DispatchQueue.main.async { self?.ended(id) } } }
    }

    func close(_ id: String) { tasks.removeValue(forKey: id)?.cancel(with: .goingAway, reason: nil) }

    func closeAll() {
        let old = tasks
        tasks = [:]
        old.values.forEach { $0.cancel(with: .goingAway, reason: nil) }
    }

    private func listen(_ id: String, _ t: URLSessionWebSocketTask) {
        t.receive { [weak self] r in
            DispatchQueue.main.async {
                guard let self, self.tasks[id] === t else { return }
                switch r {
                case .success(.string(let s)): self.event(id, "message", s)
                case .success(.data(let d)): self.event(id, "message", String(decoding: d, as: UTF8.self))
                case .success: break
                case .failure: return self.ended(id)
                }
                self.listen(id, t)
            }
        }
    }

    private func ended(_ id: String) {
        guard let t = tasks.removeValue(forKey: id) else { return }
        t.cancel()
        event(id, "close", "")
    }

    func urlSession(_ s: URLSession, webSocketTask t: URLSessionWebSocketTask, didOpenWithProtocol p: String?) {
        if let id = t.taskDescription, tasks[id] === t { event(id, "open", "") }
    }
    func urlSession(_ s: URLSession, webSocketTask t: URLSessionWebSocketTask, didCloseWith c: URLSessionWebSocketTask.CloseCode, reason: Data?) {
        if let id = t.taskDescription, tasks[id] === t { ended(id) }
    }
    func urlSession(_ s: URLSession, task t: URLSessionTask, didCompleteWithError e: Error?) {
        if let id = t.taskDescription, tasks[id] === t { ended(id) }
    }
}
