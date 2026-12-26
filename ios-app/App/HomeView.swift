import SwiftUI

struct Site: Identifiable {
    let id: String, name: String, url: String, color: Color
    static let all: [Site] = {
        var s = [
            Site(id: "yt", name: "YouTube", url: "https://m.youtube.com/", color: .red),
            Site(id: "nf", name: "Netflix", url: "https://www.netflix.com/browse", color: Color(red: 0.9, green: 0.04, blue: 0.08)),
            Site(id: "pv", name: "Prime Video", url: "https://www.primevideo.com/", color: .cyan),
            Site(id: "dp", name: "Disney+", url: "https://www.disneyplus.com/", color: .blue),
            Site(id: "hb", name: "HBO Max", url: "https://play.hbomax.com/", color: .purple),
            Site(id: "tw", name: "Twitch", url: "https://m.twitch.tv/", color: .indigo),
            Site(id: "vm", name: "Vimeo", url: "https://vimeo.com/watch", color: .teal),
            Site(id: "dm", name: "Dailymotion", url: "https://www.dailymotion.com/", color: .mint),
            Site(id: "mb", name: "MUBI", url: "https://mubi.com/", color: .gray),
        ]
        if isTurkish {
            s += [
                Site(id: "ex", name: "Exxen", url: "https://www.exxen.com/", color: .yellow),
                Site(id: "gn", name: "GAİN", url: "https://www.gain.tv/", color: .orange),
                Site(id: "tb", name: "tabii", url: "https://www.tabii.com/", color: .green),
            ]
        }
        // Otomatik test icin ek kutu
        if let t = ProcessInfo.processInfo.environment["SW_TEST_URL"] {
            s.insert(Site(id: "test", name: "Test", url: t, color: .white), at: 0)
        }
        return s
    }()
}

struct HomeView: View {
    @EnvironmentObject var store: Store
    let open: (URL) -> Void
    @State private var name = ""
    @State private var room = ""
    @State private var server = ""
    @State private var address = ""
    @State private var showServer = false
    @State private var warning = ""
    @FocusState private var focused: Bool

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                HStack(spacing: 12) {
                    Image("Logo").resizable().frame(width: 46, height: 46).clipShape(RoundedRectangle(cornerRadius: 11))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("SyncWatch").font(.title.bold())
                        Text(L("Uzaktan, aynı saniyede izle", "Watch together, in sync")).font(.subheadline).foregroundStyle(.secondary)
                    }
                }

                VStack(alignment: .leading, spacing: 12) {
                    field(L("Adın", "Your name"), text: $name, id: "name")
                    HStack(spacing: 8) {
                        field(L("Oda kodu (herkeste aynı)", "Room code (same for everyone)"), text: $room, id: "room")
                        Button { room = Store.newRoomCode() } label: { Image(systemName: "dice.fill").frame(width: 48, height: 48).background(.quaternary, in: RoundedRectangle(cornerRadius: 12)) }
                            .accessibilityLabel(L("Yeni oda kodu üret", "Generate a room code"))
                        ShareLink(item: inviteText) { Image(systemName: "square.and.arrow.up").frame(width: 48, height: 48).background(.quaternary, in: RoundedRectangle(cornerRadius: 12)) }
                            .disabled(trimmed(room).isEmpty)
                            .accessibilityLabel(L("Oda kodunu paylaş", "Share the room code"))
                    }
                    if showServer {
                        field(L("Sunucu (wss://...)", "Server (wss://...)"), text: $server, id: "server")
                    } else {
                        Button(L("Sunucu ayarı", "Server settings")) { showServer = true }.font(.footnote).accessibilityIdentifier("serverToggle")
                    }
                    if !warning.isEmpty { Text(warning).font(.footnote).foregroundStyle(.orange) }
                }
                .padding(16)
                .background(Color.white.opacity(0.06), in: RoundedRectangle(cornerRadius: 18))

                VStack(alignment: .leading, spacing: 12) {
                    Text(L("Nerede izliyoruz?", "Where are we watching?")).font(.title3.bold())
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 104), spacing: 10)], spacing: 10) {
                        ForEach(Site.all) { s in
                            Button { go(s.url) } label: {
                                VStack(alignment: .leading, spacing: 14) {
                                    Circle().fill(s.color).frame(width: 12, height: 12)
                                    Text(s.name).font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.7)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(14)
                                .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 14))
                            }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("site-" + s.id)
                        }
                    }
                    HStack(spacing: 8) {
                        field(L("Başka site ya da video linki", "Other site or video link"), text: $address, id: "address").onSubmit { go(address) }
                        Button { go(address) } label: { Image(systemName: "arrow.right").frame(width: 48, height: 48).background(Color("Brand"), in: RoundedRectangle(cornerRadius: 12)).foregroundStyle(.white) }
                            .disabled(trimmed(address).isEmpty)
                            .accessibilityLabel(L("Aç", "Open"))
                    }
                }

                Text(L("Herkes aynı videoyu kendi hesabıyla açar. Biri durdurunca herkeste durur.",
                       "Everyone opens the same video on their own account. When one pauses, everyone pauses."))
                    .font(.footnote).foregroundStyle(.secondary)
                Link(L("Gizlilik politikası", "Privacy policy"), destination: URL(string: "https://musashikaan.github.io/syncwatch/privacy.html")!).font(.footnote)
            }
            .padding(20)
            .frame(maxWidth: 640)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(LinearGradient(colors: [Color(red: 0.14, green: 0.11, blue: 0.32), .black], startPoint: .top, endPoint: .center).ignoresSafeArea())
        .onAppear(perform: load)
        .onReceive(store.$data) { d in if let r = d["sw_room"] as? String, r != room, !focused { room = r } }
    }

    private func field(_ title: String, text: Binding<String>, id: String) -> some View {
        TextField(title, text: text)
            .textInputAutocapitalization(id == "name" ? .words : .never)
            .autocorrectionDisabled()
            .keyboardType(id == "server" || id == "address" ? .URL : .default)
            .focused($focused)
            .padding(.horizontal, 14).frame(height: 48)
            .background(Color.black.opacity(0.35), in: RoundedRectangle(cornerRadius: 12))
            .accessibilityIdentifier(id)
    }

    private func trimmed(_ s: String) -> String { s.trimmingCharacters(in: .whitespacesAndNewlines) }

    private var inviteText: String {
        L("SyncWatch'ta birlikte izleyelim! Oda kodu: \(trimmed(room))\nhttps://musashikaan.github.io/syncwatch/",
          "Let's watch together on SyncWatch! Room code: \(trimmed(room))\nhttps://musashikaan.github.io/syncwatch/")
    }

    private func load() {
        name = store.get("name"); room = store.get("room"); server = store.get("server")
        if server.isEmpty { server = Store.defaultServer }
        showServer = server.isEmpty
    }

    private func go(_ text: String) {
        focused = false
        let r = trimmed(room).lowercased(), s = trimmed(server)
        guard !r.isEmpty else { warning = L("Önce bir oda kodu yaz ya da zarla üret.", "Enter a room code first, or roll the dice."); return }
        guard let su = URL(string: s), ["ws", "wss"].contains(su.scheme ?? ""), su.host != nil else {
            showServer = true; warning = L("Sunucu adresi wss:// ile başlamalı.", "The server address must start with wss://"); return
        }
        guard let url = WebModel.url(from: text) else { return }
        warning = ""
        store.merge(["sw_name": trimmed(name).isEmpty ? L("Misafir", "Guest") : String(trimmed(name).prefix(20)), "sw_room": r, "sw_server": s, "sw_auto": "1"])
        open(url)
    }
}
