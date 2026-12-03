import SwiftUI
import WeftMateCore

/// Unified Agent slide-out drawer serving both Computer and Phone-Direct chat modes.
struct PhoneSidebar: View {
    @ObservedObject var app: AppleAppModel
    @ObservedObject var phone: PhoneStandaloneModel
    @Binding var search: String
    let close: () -> Void
    let newConversation: () -> Void
    let newWork: () -> Void
    let mainConversation: () -> Void
    let navigate: (PhoneSidebarDestination) -> Void
    var openRoute: (String) -> Void = { _ in }
    let settings: (Bool) -> Void
    @EnvironmentObject private var health: DailyHealthModel
    @State private var historyFilter = "all" // all, computer, phone
    @ScaledMetric(relativeTo: .body) private var fontSize = AppleTokens.Phone.listSize
    private var healthBadgeText: String? {
        guard health.state.connected && health.state.enabled else { return nil }
        let merged = health.state.delivered.merging(health.state.pending) { _, p in p }
        guard let latest = merged.filter({ $0.value.status == "available" }).sorted(by: { $0.key > $1.key }).first?.value else { return nil }
        if let steps = latest.steps, steps > 0 { return "\(steps) 步" }
        if let mins = latest.sleepMinutes, mins > 0 {
            let n = Int(mins.rounded())
            return n >= 60 ? "\(n / 60)h\(n % 60)m" : "\(n)分"
        }
        return nil
    }
    private var computerConnected: Bool { app.session != nil && !app.offline.hostOffline }
    private var hostTitle: String {
        if app.session != nil { return app.cloudLogin.selectedComputerName }
        return "手机直连"
    }
    private var accountSubtitle: String {
        if app.session != nil {
            let mail = app.cloudLogin.email
            if !mail.isEmpty { return mail + (computerConnected ? " · 已连接" : " · 离线") }
            return computerConnected ? "电脑已连接" : "电脑离线"
        }
        if app.cloudLogin.authenticated {
            return app.cloudLogin.email.isEmpty ? "已登录账号" : "已登录 " + app.cloudLogin.email
        }
        return "点击登录或连接电脑"
    }
    private var avatarText: String? {
        if !app.cloudLogin.email.isEmpty { return String(app.cloudLogin.email.prefix(1)).uppercased() }
        if app.session != nil, !hostTitle.isEmpty { return String(hostTitle.prefix(1)).uppercased() }
        return nil
    }
    var body: some View {
        VStack(spacing: AppleTokens.Space.p0) {
            // Top Search pill + circular '+' New Chat button (ChatGPT / Claude mobile pattern)
            HStack(spacing: AppleTokens.Space.p8) {
                HStack(spacing: AppleTokens.Space.p8) {
                    WeftIcon("search", size: AppleTokens.Space.p16).foregroundStyle(Weave.muted)
                    TextField("搜索对话…", text: $search).textFieldStyle(.plain)
                        .frame(minHeight: AppleTokens.Space.p44).contentShape(Rectangle())
                        .submitLabel(.search).onSubmit { navigate(.conversations) }
                        .accessibilityIdentifier("phone.sidebar.search")
                }
                .padding(.horizontal, AppleTokens.Space.p14)
                .frame(height: AppleTokens.Space.p44)
                .background(Weave.soft, in: Capsule())
                .overlay(Capsule().strokeBorder(Weave.line, lineWidth: 0.5))

                PhoneActionMenu {
                    Button("新建对话", action: newConversation).accessibilityIdentifier("phone.sidebar.newChat")
                    Button("新建工作", action: newWork).accessibilityIdentifier("phone.sidebar.newWork")
                } label: {
                    WeftIcon("plus", size: 20)
                        .foregroundStyle(Weave.accent)
                        .frame(width: AppleTokens.Space.p44, height: AppleTokens.Space.p44)
                        .background(Weave.accentSoft, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("新建对话")
                .accessibilityIdentifier("phone.sidebar.new")
            }
            .padding(.horizontal, AppleTokens.Space.p16)
            .padding(.top, AppleTokens.Space.p12)
            .padding(.bottom, AppleTokens.Space.p8)

            ScrollView {
                VStack(alignment: .leading, spacing: AppleTokens.Space.p4) {
                    // Unified Agent Workspace Entries (replaces bottom tab bar)
                    row("动态", icon: "bell", id: "phone.sidebar.activity") { openRoute("shell.activity") }
                    row("健康", icon: "health", badge: healthBadgeText, id: "phone.sidebar.health") { openRoute("shell.health") }
                    ForEach(PhoneSidebarDestination.lasting) { destination($0) }
                    destination(.projects)

                    Divider().overlay(Weave.line).padding(.vertical, AppleTokens.Space.p10)

                    // Recent conversations header + All / Computer / Phone filter pills
                    HStack(spacing: AppleTokens.Space.p6) {
                        Text("最近对话")
                            .font(AppleTokens.Fonts.caption)
                            .foregroundStyle(Weave.muted)
                            .accessibilityAddTraits(.isHeader)
                        Spacer(minLength: 4)
                        if app.session != nil || !app.conversations.isEmpty {
                            HStack(spacing: AppleTokens.Space.p4) {
                                filterPill("全部", key: "all")
                                filterPill("电脑", key: "computer")
                                filterPill("手机", key: "phone")
                            }
                        }
                    }
                    .padding(.horizontal, AppleTokens.Space.p12)
                    .padding(.bottom, AppleTokens.Space.p4)

                    PhoneConversationDirectory(
                        app: app,
                        phone: phone,
                        query: search,
                        recentOnly: true,
                        sourceFilter: historyFilter,
                        close: close
                    )

                    destination(.conversations)
                }
                .padding(.horizontal, AppleTokens.Space.p12)
                .padding(.vertical, AppleTokens.Space.p6)
            }

            Divider().overlay(Weave.line).padding(.horizontal, AppleTokens.Space.p16)

            // Pinned bottom Account / Computer / Settings card
            HStack(spacing: AppleTokens.Space.p10) {
                Button { settings(true) } label: {
                    HStack(spacing: AppleTokens.Space.p10) {
                        Group {
                            if let avatarText {
                                Text(avatarText)
                                    .font(AppleTokens.Fonts.callout.weight(.semibold))
                                    .foregroundStyle(Weave.onAccent)
                            } else {
                                WeftIcon("account", size: 18)
                                    .foregroundStyle(Weave.onAccent)
                            }
                        }
                        .frame(width: AppleTokens.Space.p36, height: AppleTokens.Space.p36)
                        .background(Weave.accent, in: Circle())
                        VStack(alignment: .leading, spacing: AppleTokens.Space.p3) {
                            HStack(spacing: AppleTokens.Space.p6) {
                                Text(hostTitle).font(AppleTokens.Fonts.callout.weight(.medium)).lineLimit(1)
                                Circle()
                                    .fill(computerConnected ? Weave.status : Weave.muted.opacity(0.45))
                                    .frame(width: 7, height: 7)
                            }
                            Text(accountSubtitle)
                                .font(AppleTokens.Fonts.caption)
                                .foregroundStyle(Weave.muted)
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, minHeight: AppleTokens.Space.p44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("phone.sidebar.account")

                Button { settings(false) } label: { WeftIcon("settings", size: 18) }
                    .phoneIcon(quiet: true)
                    .accessibilityLabel("设置")
                    .accessibilityIdentifier("phone.sidebar.settings")
            }
            .padding(.horizontal, AppleTokens.Space.p12)
            .padding(.vertical, AppleTokens.Space.p8)
            .background(Weave.soft.opacity(0.75), in: RoundedRectangle(cornerRadius: AppleTokens.Radius.r14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: AppleTokens.Radius.r14, style: .continuous).strokeBorder(Weave.line, lineWidth: 0.5))
            .padding(.horizontal, AppleTokens.Space.p16)
            .padding(.vertical, AppleTokens.Space.p12)
        }
        .font(.system(size: fontSize))
        .foregroundStyle(Weave.ink)
        .background(Weave.canvas)
    }
    private func filterPill(_ title: String, key: String) -> some View {
        let selected = historyFilter == key
        return Button { historyFilter = key } label: {
            Text(title)
                .font(AppleTokens.Fonts.caption)
                .fontWeight(selected ? .semibold : .regular)
                .foregroundStyle(selected ? Weave.ink : Weave.muted)
                .padding(.horizontal, AppleTokens.Space.p10)
                .padding(.vertical, AppleTokens.Space.p4)
                .background(selected ? Weave.surface : Weave.soft, in: Capsule())
                .overlay(Capsule().strokeBorder(selected ? Weave.line : .clear, lineWidth: 0.8))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("phone.sidebar.filter." + key)
    }
    private func destination(_ item: PhoneSidebarDestination) -> some View {
        row(item.title, icon: item.icon, id: "phone.sidebar." + item.rawValue.replacingOccurrences(of: "shell.", with: "")) { navigate(item) }
    }
    private func row(_ title: String, icon: String, badge: String? = nil, id: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: AppleTokens.Space.p12) {
                WeftIcon(icon, size: 18).foregroundStyle(Weave.secondary)
                Text(title).fontWeight(.medium)
                Spacer(minLength: 0)
                if let badge, !badge.isEmpty {
                    Text(badge)
                        .font(AppleTokens.Fonts.caption)
                        .foregroundStyle(Weave.accent)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Weave.accentSoft, in: Capsule())
                }
            }
            .frame(maxWidth: .infinity, minHeight: AppleTokens.Space.p44, alignment: .leading)
            .padding(.horizontal, AppleTokens.Space.p12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(id)
    }
}

struct PhoneConversationDirectory: View {
    @ObservedObject var app: AppleAppModel
    @ObservedObject var phone: PhoneStandaloneModel
    var query: String
    var recentOnly = false
    var sourceFilter = "all" // all, computer, phone
    var close: () -> Void
    @Environment(\.phoneOpenConversation) private var openConversation
    @AppStorage("phone.conversationMode") private var savedMode = "chat"
    @State private var archived = false
    private var mode: ConversationMode { ConversationMode(rawValue: savedMode) ?? .chat }
    private var sections: [SessionSidebarSection] {
        if app.mainChat.capabilities.supports("workAndChat") {
            return WorkAndChat.sections(rows: app.conversations, groups: app.sessionGroups, mode: mode, query: query, archived: archived)
        }
        return SessionSidebar.sections(rows: app.conversations, groups: app.sessionGroups, query: query)
    }
    var body: some View {
        VStack(alignment: .leading, spacing: AppleTokens.Space.p4) {
            if !recentOnly, app.mainChat.capabilities.supports("workAndChat") {
                PhoneConversationModes(selection: Binding(get: { mode }, set: { savedMode = $0.rawValue }))
                Toggle("查看归档", isOn: $archived).font(AppleTokens.Fonts.callout)
            }
            if sourceFilter != "computer" && !phone.state.threads.isEmpty {
                if !recentOnly { Text("手机上的对话").font(AppleTokens.Fonts.caption).foregroundStyle(Weave.muted) }
                ForEach(Array(phone.state.threads.filter { query.isEmpty || $0.title.localizedCaseInsensitiveContains(query) }.prefix(recentOnly ? 5 : Int.max))) { thread in
                    let isSelected = phone.showsLocalConversation(connected: app.session != nil, openedSessionID: app.openedSessionID) && phone.state.selected == thread.id
                    Button { phone.select(thread.id); select(thread.id) } label: {
                        HStack(spacing: AppleTokens.Space.p10) {
                            WeftIcon("phone", size: 15).foregroundStyle(isSelected ? Weave.accent : Weave.muted)
                            Text(thread.title).lineLimit(1).fontWeight(isSelected ? .semibold : .regular)
                            Spacer(minLength: 0)
                        }
                        .padding(.horizontal, AppleTokens.Space.p10)
                        .frame(maxWidth: .infinity, minHeight: AppleTokens.Space.p44, alignment: .leading)
                        .background(isSelected ? Weave.accentSoft : .clear, in: RoundedRectangle(cornerRadius: AppleTokens.Radius.r12, style: .continuous))
                        .contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityIdentifier("phone.conversation." + thread.id)
                }
            }
            if sourceFilter != "phone" {
                if app.cloudLogin.multipleComputers && !recentOnly {
                    ComputerConversationList(cloud: app.cloudLogin, currentHostID: app.session?.hostId, currentConversations: app.conversations, query: query, mode: mode, archived: archived, groups: app.sessionGroups, close: close)
                } else {
                    let computerRows = recentOnly
                        ? app.conversations.filter { !$0.archived && (query.isEmpty || $0.title.localizedCaseInsensitiveContains(query)) }
                        : sections.flatMap(\.rows)
                    ForEach(Array(computerRows.prefix(recentOnly ? 8 : Int.max))) { row in
                        if app.renamingSessionID == row.id { EditableSessionRow(app: app, conversation: row) }
                        else {
                            let isSelected = !phone.showsLocalConversation(connected: app.session != nil, openedSessionID: app.openedSessionID) && app.openedSessionID == row.id
                            Button { select(row.id) } label: {
                                HStack(spacing: AppleTokens.Space.p10) {
                                    WeftIcon("desktop", size: 15).foregroundStyle(isSelected ? Weave.accent : Weave.muted)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(row.title.isEmpty ? "未命名对话" : row.title)
                                            .lineLimit(1)
                                            .fontWeight(isSelected ? .semibold : .regular)
                                        if let project = row.projectName, !project.isEmpty {
                                            Text("项目：" + project).font(AppleTokens.Fonts.caption).foregroundStyle(Weave.muted).lineLimit(1)
                                        }
                                    }
                                    Spacer(minLength: 0)
                                    if row.unread { Circle().fill(Weave.accent).frame(width: 8, height: 8) }
                                }
                                .padding(.horizontal, AppleTokens.Space.p10)
                                .frame(maxWidth: .infinity, minHeight: AppleTokens.Space.p44, alignment: .leading)
                                .background(isSelected ? Weave.accentSoft : .clear, in: RoundedRectangle(cornerRadius: AppleTokens.Radius.r12, style: .continuous))
                                .contentShape(Rectangle())
                            }.buttonStyle(.plain).contextMenu { SessionActions(app: app, conversation: row) }.accessibilityIdentifier("conversationRow." + row.id)
                        }
                    }
                }
            }
        }.padding(.horizontal, AppleTokens.Space.p4)
    }
    private func select(_ id: String) {
        if app.openedSessionID == id { openConversation?(id) }
        else { app.openedSessionID = id }
        close()
    }
}
