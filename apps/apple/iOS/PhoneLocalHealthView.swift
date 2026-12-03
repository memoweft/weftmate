import Charts
import SwiftUI
import WeftMateCore

/// Rich standalone-capable iPhone HealthKit Dashboard.
/// Works 100% locally on iPhone (even without a computer connected) and supports one-tap AI health analysis
/// via either Phone-Direct AI models or the connected computer host.
struct PhoneLocalHealthView: View {
    @ObservedObject var app: AppleAppModel
    @EnvironmentObject private var health: DailyHealthModel
    var ask: ((String) -> Void)? = nil

    private var sortedDays: [(day: String, value: DailyHealth)] {
        let merged = health.state.delivered.merging(health.state.pending) { _, pending in pending }
        return merged
            .filter { $0.value.status == "available" }
            .sorted { $0.key < $1.key }
            .map { (day: $0.key, value: $0.value) }
    }

    private var recent7Days: [(day: String, value: DailyHealth)] {
        Array(sortedDays.suffix(7))
    }

    private var latestEntry: (day: String, value: DailyHealth)? {
        sortedDays.last
    }

    private var latest: DailyHealth? { latestEntry?.value }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: AppleTokens.Space.p16) {
                if !health.reader.available {
                    unavailableCard
                } else if !health.state.connected || !health.state.enabled {
                    connectCard
                } else {
                    aiSummaryCard
                    if let today = latest {
                        sleepHeroCard(today)
                        activityCard(today)
                        vitalsGrid(today)
                        if recent7Days.count >= 2 {
                            trendsSection
                        }
                    } else if !health.busy {
                        emptyReadingsCard
                    }
                }
                if health.busy {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("正在从 Apple 健康读取最新数据…")
                            .font(AppleTokens.Fonts.callout)
                            .foregroundStyle(Weave.muted)
                    }
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.vertical, 12)
                }
            }
            .padding(AppleTokens.Space.p16)
        }
        .background(Weave.canvas)
        .navigationTitle("健康")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await health.activate(app: app) }
                } label: {
                    WeftIcon("sync")
                }
                .disabled(health.busy)
                .accessibilityLabel("刷新健康数据")
                .accessibilityIdentifier("phoneHealth.refresh")
            }
        }
        .refreshable {
            await health.activate(app: app)
        }
        .task(id: app.phoneAccountIdentity) {
            await health.enteredHealthPage(app: app)
            if health.state.connected && health.state.expandedAuthorization != true {
                _ = await health.checkExpansion(app: app)
            }
        }
    }

    // MARK: - Cards

    private var unavailableCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("当前设备暂不支持 Apple 健康")
                .font(AppleTokens.Fonts.headline)
            Text("在配备 Apple 健康（HealthKit）的 iPhone 上安装并授予健康权限后，即可查看睡眠、步数、心率、血氧与 7 天趋势。")
                .font(AppleTokens.Fonts.callout)
                .foregroundStyle(Weave.muted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .phoneCard()
    }

    private var connectCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 10) {
                Image(systemName: "heart.text.square.fill")
                    .font(.system(size: 28))
                    .foregroundStyle(Color(red: 0.90, green: 0.25, blue: 0.35))
                VStack(alignment: .leading, spacing: 2) {
                    Text("连接 Apple 健康")
                        .font(AppleTokens.Fonts.title3.bold())
                    Text("无需连接电脑，iPhone 本地即可独立分析")
                        .font(AppleTokens.Fonts.caption)
                        .foregroundStyle(Weave.muted)
                }
            }
            Text("授权读取步数、睡眠分期、静息心率、HRV、血氧与运动记录。原始数据留在你的设备本地，只在你点击「AI 健康解读」时把每日汇总发给对话模型。")
                .font(AppleTokens.Fonts.callout)
                .foregroundStyle(Weave.secondary)
            Button("授权并读取 Apple 健康") {
                Task { await health.expand(app: app) }
            }
            .disabled(health.busy || !health.reader.available)
            .buttonStyle(PrimaryActionStyle())
            .accessibilityIdentifier("phoneHealth.authorize")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .phoneCard()
    }

    private var aiSummaryCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Label("今日健康概览", systemImage: "sparkles")
                    .font(AppleTokens.Fonts.caption.weight(.semibold))
                    .foregroundStyle(Weave.accent)
                Spacer()
                if let day = latestEntry?.day {
                    Text(day)
                        .font(AppleTokens.Fonts.caption)
                        .foregroundStyle(Weave.muted)
                }
            }
            Text(localHeadline)
                .font(AppleTokens.Fonts.title3.bold())
                .foregroundStyle(Weave.ink)
            Text(localSubSummary)
                .font(AppleTokens.Fonts.callout)
                .foregroundStyle(Weave.secondary)

            HStack(spacing: 10) {
                if let ask {
                    Button {
                        ask(buildHealthPrompt())
                    } label: {
                        Label("让 AI 解读我的健康", systemImage: "bubble.left.and.sparkles.fill")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(PrimaryActionStyle())
                    .accessibilityIdentifier("phoneHealth.askAI")
                }
                if health.state.expandedAuthorization != true {
                    Button("补全指标权限") {
                        Task { await health.expand(app: app) }
                    }
                    .buttonStyle(OutlineActionStyle())
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .phoneCard()
    }

    private func sleepHeroCard(_ today: DailyHealth) -> some View {
        let totalMin = today.sleepMinutes ?? today.sleep?.minutes
        let deep = today.sleep?.deepMinutes ?? 0
        let rem = today.sleep?.remMinutes ?? 0
        let core = today.sleep?.coreMinutes ?? max(0, (totalMin ?? 0) - deep - rem)
        let stageSum = max(1, deep + rem + core)

        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Label("昨晚睡眠", systemImage: "moon.stars.fill")
                    .font(AppleTokens.Fonts.headline)
                    .foregroundStyle(Weave.ink)
                Spacer()
                if let start = today.sleep?.start, let end = today.sleep?.end {
                    Text("\(PhoneHealthText.time(start, zone: .current)) – \(PhoneHealthText.time(end, zone: .current))")
                        .font(AppleTokens.Fonts.caption)
                        .foregroundStyle(Weave.muted)
                }
            }
            HealthDurationNumber(minutes: totalMin)

            if (totalMin ?? 0) > 0 && (deep > 0 || rem > 0) {
                GeometryReader { geo in
                    HStack(spacing: 2) {
                        Capsule()
                            .fill(Color(red: 0.25, green: 0.36, blue: 0.90))
                            .frame(width: max(6, geo.size.width * CGFloat(deep / stageSum)))
                        Capsule()
                            .fill(Color(red: 0.45, green: 0.72, blue: 0.98))
                            .frame(width: max(6, geo.size.width * CGFloat(rem / stageSum)))
                        Capsule()
                            .fill(Color(red: 0.65, green: 0.75, blue: 0.92).opacity(0.6))
                    }
                }
                .frame(height: 8)

                HStack(spacing: 14) {
                    stageLegend(color: Color(red: 0.25, green: 0.36, blue: 0.90), label: "深睡 \(formatMinutes(deep))")
                    stageLegend(color: Color(red: 0.45, green: 0.72, blue: 0.98), label: "REM \(formatMinutes(rem))")
                    stageLegend(color: Color(red: 0.65, green: 0.75, blue: 0.92), label: "核心 \(formatMinutes(core))")
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .phoneCard()
    }

    private func stageLegend(color: Color, label: String) -> some View {
        HStack(spacing: 5) {
            Circle().fill(color).frame(width: 7, height: 7)
            Text(label).font(AppleTokens.Fonts.caption).foregroundStyle(Weave.muted)
        }
    }

    private func activityCard(_ today: DailyHealth) -> some View {
        let steps = today.steps ?? 0
        let goal = 8000.0
        let progress = min(1.0, Double(steps) / goal)

        return VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .center, spacing: 16) {
                ZStack {
                    Circle()
                        .stroke(Weave.line, lineWidth: 8)
                    Circle()
                        .trim(from: 0, to: progress)
                        .stroke(
                            Color(red: 0.16, green: 0.74, blue: 0.52),
                            style: StrokeStyle(lineWidth: 8, lineCap: .round)
                        )
                        .rotationEffect(.degrees(-90))
                    Text("\(Int((progress * 100).rounded()))%")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(Weave.ink)
                }
                .frame(width: 58, height: 58)

                VStack(alignment: .leading, spacing: 4) {
                    Text("今日活动")
                        .font(AppleTokens.Fonts.headline)
                    HStack(alignment: .firstTextBaseline, spacing: 4) {
                        Text(today.steps.map { "\($0)" } ?? "—")
                            .font(AppleTokens.Fonts.title.bold())
                        Text("步 / 8000")
                            .font(AppleTokens.Fonts.caption)
                            .foregroundStyle(Weave.muted)
                    }
                    Text("活动能量 \(PhoneHealthText.number(today.activeEnergyKcal)) 千卡 · 运动 \(formatMinutes(today.exerciseMinutes))")
                        .font(AppleTokens.Fonts.caption)
                        .foregroundStyle(Weave.secondary)
                }
                Spacer()
            }

            if !today.workouts.isEmpty {
                Divider().overlay(Weave.line)
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(Array(today.workouts.enumerated()), id: \.offset) { _, workout in
                        HStack {
                            Image(systemName: "figure.run")
                                .font(.system(size: 13))
                                .foregroundStyle(Weave.accent)
                            Text(workout.type)
                                .font(AppleTokens.Fonts.callout.weight(.medium))
                            Spacer()
                            Text(formatMinutes(workout.minutes))
                                .font(AppleTokens.Fonts.callout)
                                .foregroundStyle(Weave.secondary)
                            if let kcal = workout.kcal {
                                Text("· \(Int(kcal.rounded())) 千卡")
                                    .font(AppleTokens.Fonts.caption)
                                    .foregroundStyle(Weave.muted)
                            }
                        }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .phoneCard()
    }

    private func vitalsGrid(_ today: DailyHealth) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("身体指标")
                .font(AppleTokens.Fonts.headline)
                .padding(.horizontal, 4)

            LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                vitalTile("静息心率", value: PhoneHealthText.number(today.restingHeartRateBpm), unit: "次/分", symbol: "heart.fill", tint: Color(red: 0.92, green: 0.28, blue: 0.36))
                vitalTile("心率变异性", value: PhoneHealthText.number(today.hrvSdnnMs), unit: "毫秒", symbol: "waveform.path.ecg", tint: Color(red: 0.22, green: 0.62, blue: 0.96))
                vitalTile("血氧饱和度", value: PhoneHealthText.number(today.spo2Pct), unit: "%", symbol: "lungs.fill", tint: Color(red: 0.14, green: 0.72, blue: 0.62))
                vitalTile("呼吸频率", value: PhoneHealthText.number(today.respiratoryRateBrpm), unit: "次/分", symbol: "wind", tint: Color(red: 0.52, green: 0.48, blue: 0.94))
                if today.wristTempC != nil || today.vo2Max != nil {
                    vitalTile("手腕温度", value: PhoneHealthText.number(today.wristTempC, metric: "wristTempC"), unit: "°C", symbol: "thermometer.medium", tint: Color(red: 0.94, green: 0.56, blue: 0.20))
                    vitalTile("最大摄氧量", value: PhoneHealthText.number(today.vo2Max), unit: "mL/kg", symbol: "flame.fill", tint: Color(red: 0.92, green: 0.42, blue: 0.22))
                }
            }
        }
    }

    private func vitalTile(_ title: String, value: String, unit: String, symbol: String, tint: Color) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Image(systemName: symbol)
                    .font(.system(size: 13))
                    .foregroundStyle(tint)
                Text(title)
                    .font(AppleTokens.Fonts.caption.weight(.medium))
                    .foregroundStyle(Weave.secondary)
            }
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(value)
                    .font(AppleTokens.Fonts.title2.bold())
                    .foregroundStyle(Weave.ink)
                Text(unit)
                    .font(AppleTokens.Fonts.caption)
                    .foregroundStyle(Weave.muted)
            }
        }
        .frame(maxWidth: .infinity, minHeight: 84, alignment: .leading)
        .phoneCard()
    }

    private var trendsSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("近 7 天趋势")
                .font(AppleTokens.Fonts.headline)
                .padding(.horizontal, 4)

            // 7-day Steps Chart
            VStack(alignment: .leading, spacing: 8) {
                Text("每日步数")
                    .font(AppleTokens.Fonts.callout.weight(.medium))
                    .foregroundStyle(Weave.secondary)
                Chart(recent7Days, id: \.day) { item in
                    BarMark(
                        x: .value("日期", shortDay(item.day)),
                        y: .value("步数", item.value.steps ?? 0)
                    )
                    .foregroundStyle(Color(red: 0.16, green: 0.74, blue: 0.52).gradient)
                    .cornerRadius(5)
                }
                .frame(height: 128)
            }
            .phoneCard()

            // 7-day Sleep Chart
            if recent7Days.contains(where: { ($0.value.sleepMinutes ?? 0) > 0 }) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("睡眠时长（小时）")
                        .font(AppleTokens.Fonts.callout.weight(.medium))
                        .foregroundStyle(Weave.secondary)
                    Chart(recent7Days, id: \.day) { item in
                        BarMark(
                            x: .value("日期", shortDay(item.day)),
                            y: .value("小时", (item.value.sleepMinutes ?? 0) / 60.0)
                        )
                        .foregroundStyle(Color(red: 0.30, green: 0.48, blue: 0.94).gradient)
                        .cornerRadius(5)
                    }
                    .frame(height: 128)
                }
                .phoneCard()
            }
        }
    }

    private var emptyReadingsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("暂时还没有读到健康数据")
                .font(AppleTokens.Fonts.headline)
            Text("请确认已在 iPhone「设置 → 健康 → 数据访问与设备 → WeftMate」中打开读取权限，然后下拉刷新。")
                .font(AppleTokens.Fonts.callout)
                .foregroundStyle(Weave.muted)
            Button("重新请求健康权限") {
                Task { await health.expand(app: app) }
            }
            .buttonStyle(OutlineActionStyle())
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .phoneCard()
    }

    // MARK: - Helpers & AI Prompt Builder

    private var localHeadline: String {
        guard let today = latest else { return "已接入 Apple 健康" }
        if let sleep = today.sleepMinutes, sleep >= 420 {
            return "昨晚睡眠充足，今天状态不错"
        }
        if let sleep = today.sleepMinutes, sleep < 360 {
            return "昨晚睡得偏短，今天记得留出恢复时间"
        }
        if let steps = today.steps, steps >= 8000 {
            return "今日步数已达标，保持节奏"
        }
        return "听听身体今天的节奏"
    }

    private var localSubSummary: String {
        guard let today = latest else { return "下拉刷新或点右上角同步即可更新今日数据。" }
        var parts: [String] = []
        if let sleep = today.sleepMinutes { parts.append("睡眠 \(formatMinutes(sleep))") }
        if let steps = today.steps { parts.append("步数 \(steps)") }
        if let rhr = today.restingHeartRateBpm { parts.append("静息心率 \(Int(rhr.rounded())) 次/分") }
        if let hrv = today.hrvSdnnMs { parts.append("HRV \(Int(hrv.rounded())) ms") }
        return parts.isEmpty ? "今天的测量正在陆续同步中。" : parts.joined(separator: " · ")
    }

    private func buildHealthPrompt() -> String {
        var lines: [String] = ["请根据我最近从 iPhone Apple 健康读取的真实汇总数据，帮我分析一下睡眠、恢复状态和今天的运动/作息建议（语气自然简洁）："]
        for item in recent7Days {
            let v = item.value
            var segs: [String] = []
            if let s = v.steps { segs.append("步数\(s)") }
            if let sl = v.sleepMinutes { segs.append("睡眠\(formatMinutes(sl))") }
            if let deep = v.sleep?.deepMinutes, deep > 0 { segs.append("深睡\(formatMinutes(deep))") }
            if let rem = v.sleep?.remMinutes, rem > 0 { segs.append("REM \(formatMinutes(rem))") }
            if let rhr = v.restingHeartRateBpm { segs.append("静息心率\(Int(rhr.rounded()))") }
            if let hrv = v.hrvSdnnMs { segs.append("HRV \(Int(hrv.rounded()))ms") }
            if let spo2 = v.spo2Pct { segs.append("血氧\(String(format: "%.1f", spo2))%") }
            if let ex = v.exerciseMinutes, ex > 0 { segs.append("运动\(formatMinutes(ex))") }
            if !segs.isEmpty {
                lines.append("- \(item.day): " + segs.joined(separator: "，"))
            }
        }
        return lines.joined(separator: "\n")
    }

    private func shortDay(_ iso: String) -> String {
        String(iso.suffix(5))
    }

    private func formatMinutes(_ value: Double?) -> String {
        guard let value else { return "—" }
        let n = Int(value.rounded())
        return n >= 60 ? "\(n / 60)小时\(n % 60)分" : "\(n)分钟"
    }
}
