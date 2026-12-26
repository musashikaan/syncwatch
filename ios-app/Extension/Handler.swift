import SafariServices

// Safari uzantisi (iPad'de Netflix'i Safari'den izleyenler icin). Uygulamaya mesaj gondermiyor.
final class Handler: NSObject, NSExtensionRequestHandling {
    func beginRequest(with context: NSExtensionContext) { context.completeRequest(returningItems: [], completionHandler: nil) }
}
