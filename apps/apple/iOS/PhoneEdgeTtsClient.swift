import Foundation

struct PhoneEdgeVoiceSpeaker: Identifiable, Hashable, Sendable {
    let id: String
    let shortName: String
    let label: String
    let description: String
    let rate: String
    let pitch: String
}

enum PhoneEdgeVoices {
    static let all: [PhoneEdgeVoiceSpeaker] = [
        PhoneEdgeVoiceSpeaker(
            id: "xiaoyi-lively",
            shortName: "zh-CN-XiaoyiNeural",
            label: "晓伊 · 灵动",
            description: "轻快自然 · 少女口语感",
            rate: "+4%",
            pitch: "+2Hz"
        ),
        PhoneEdgeVoiceSpeaker(
            id: "xiaoxiao-warm",
            shortName: "zh-CN-XiaoxiaoNeural",
            label: "晓晓 · 温柔",
            description: "细腻亲切 · 温暖自然",
            rate: "+2%",
            pitch: "+0Hz"
        ),
        PhoneEdgeVoiceSpeaker(
            id: "xiaoyi-soft",
            shortName: "zh-CN-XiaoyiNeural",
            label: "晓伊 · 轻柔",
            description: "语速放缓 · 软甜陪伴",
            rate: "-2%",
            pitch: "+4Hz"
        ),
        PhoneEdgeVoiceSpeaker(
            id: "xiaoxiao-calm",
            shortName: "zh-CN-XiaoxiaoNeural",
            label: "晓晓 · 舒缓",
            description: "从容低柔 · 深夜倾听",
            rate: "-4%",
            pitch: "-2Hz"
        ),
    ]

    static func resolve(_ key: String) -> PhoneEdgeVoiceSpeaker {
        all.first { $0.id == key || $0.shortName == key } ?? all[0]
    }
}

enum PhoneSpeechText {
    /// Clean Markdown formatting so TTS reads natural spoken prose and captions stay tidy.
    static func stripMarkdown(_ raw: String) -> String {
        var text = raw.replacingOccurrences(of: "\r\n", with: "\n")
        // Replace fenced code blocks with brief spoken cue
        if let regex = try? NSRegularExpression(pattern: "```[\\s\\S]*?```", options: []) {
            text = regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "（代码略）")
        }
        // Horizontal rules (---, ***, ___)
        if let regex = try? NSRegularExpression(pattern: "(?m)^\\s*([-*_])(?:\\s*\\1){2,}\\s*$", options: []) {
            text = regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "\n")
        }
        if let regex = try? NSRegularExpression(pattern: "\\s+---\\s+", options: []) {
            text = regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "。")
        }
        // Markdown links [label](url) -> label
        if let regex = try? NSRegularExpression(pattern: "\\[([^\\]]+)\\]\\([^)]+\\)", options: []) {
            text = regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "$1")
        }
        // Inline code `foo` -> foo
        if let regex = try? NSRegularExpression(pattern: "`([^`]+)`", options: []) {
            text = regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "$1")
        }
        // Headings, blockquotes, list markers
        if let regex = try? NSRegularExpression(pattern: "(?m)^\\s*(?:#{1,6}\\s+|>+\\s*|[-*+]\\s+|\\d+\\.\\s+)", options: []) {
            text = regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "")
        }
        // Bold / italic / strikethrough markers
        for token in ["**", "__", "~~", "*"] {
            text = text.replacingOccurrences(of: token, with: "")
        }
        // Collapse blank lines and excessive spaces
        if let regex = try? NSRegularExpression(pattern: "\\n{2,}", options: []) {
            text = regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "\n")
        }
        if let regex = try? NSRegularExpression(pattern: "[ \\t]{2,}", options: []) {
            text = regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: " ")
        }
        return text.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// Split long text into cohesive natural chunks with a fast lead-in sentence for snappy first-audio latency.
    static func chunkForSpeech(_ raw: String) -> [String] {
        let clean = stripMarkdown(raw)
        guard !clean.isEmpty else { return [] }
        if clean.count <= 48 { return [clean] }

        let sentences = splitSentences(clean)
        guard !sentences.isEmpty else { return [clean] }

        var chunks: [String] = []
        var buffer = ""
        for sentence in sentences {
            let maxLen = chunks.isEmpty ? 36 : 95
            if !buffer.isEmpty && (buffer.count + sentence.count > maxLen) {
                chunks.append(buffer)
                buffer = sentence
            } else {
                buffer += sentence
            }
            if chunks.isEmpty && buffer.count >= 16 {
                chunks.append(buffer)
                buffer = ""
            }
        }
        if !buffer.isEmpty {
            chunks.append(buffer)
        }
        return chunks
    }

    private static func splitSentences(_ text: String) -> [String] {
        let breaks: Set<Character> = ["。", "！", "？", "!", "?", "\n", "；", ";"]
        var result: [String] = []
        var current = ""
        for ch in text {
            current.append(ch)
            if breaks.contains(ch) {
                let trimmed = current.trimmingCharacters(in: .whitespacesAndNewlines)
                if !trimmed.isEmpty { result.append(trimmed) }
                current = ""
            }
        }
        let tail = current.trimmingCharacters(in: .whitespacesAndNewlines)
        if !tail.isEmpty { result.append(tail) }
        return result
    }
}

/// Pure-Swift 6 Microsoft Edge Neural TTS client (Sec-MS-GEC v2).
actor PhoneEdgeTtsClient {
    static let shared = PhoneEdgeTtsClient()

    private static let baseURL = "speech.platform.bing.com/consumer/speech/synthesize/readaloud"
    private static let trustedClientToken = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    private static let chromiumFullVersion = "143.0.3650.75"
    private static let chromiumMajor = "143"
    private static let secMsGecVersion = "2-\(chromiumFullVersion)"
    private static let winEpoch: Double = 11_644_473_600.0

    private var activeTasks: [UUID: URLSessionWebSocketTask] = [:]

    func cancelAll() {
        let tasks = activeTasks.values
        activeTasks.removeAll()
        for task in tasks {
            task.cancel(with: .goingAway, reason: nil)
        }
    }

    func synthesizeMp3(text: String, voiceKey: String) async -> Data? {
        let clean = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty, !Task.isCancelled else { return nil }
        let preset = PhoneEdgeVoices.resolve(voiceKey)
        return await attemptSynthesize(text: clean, voice: preset)
    }

    private func attemptSynthesize(text: String, voice: PhoneEdgeVoiceSpeaker) async -> Data? {
        let connID = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
        let gec = Self.generateSecMsGecV2()
        guard let url = URL(
            string: "wss://\(Self.baseURL)/edge/v1?TrustedClientToken=\(Self.trustedClientToken)&ConnectionId=\(connID)&Sec-MS-GEC=\(gec)&Sec-MS-GEC-Version=\(Self.secMsGecVersion)"
        ) else {
            return nil
        }
        var request = URLRequest(url: url, timeoutInterval: 8)
        let ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/\(Self.chromiumMajor).0.0.0 Safari/537.36 Edg/\(Self.chromiumMajor).0.0.0"
        request.setValue("no-cache", forHTTPHeaderField: "Pragma")
        request.setValue("no-cache", forHTTPHeaderField: "Cache-Control")
        request.setValue("chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold", forHTTPHeaderField: "Origin")
        request.setValue(ua, forHTTPHeaderField: "User-Agent")
        request.setValue("zh-CN,zh;q=0.9,en-US;q=0.8,en;q=0.7", forHTTPHeaderField: "Accept-Language")
        request.setValue("muid=\(Self.randomHex(byteCount: 16));", forHTTPHeaderField: "Cookie")

        let wsTask = URLSession.shared.webSocketTask(with: request)
        let token = UUID()
        activeTasks[token] = wsTask
        defer {
            activeTasks.removeValue(forKey: token)
            wsTask.cancel(with: .normalClosure, reason: nil)
        }

        wsTask.resume()
        let ts = Self.jsUtcDateString()
        let configMsg = "X-Timestamp:\(ts)\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"},\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}\r\n"
        let ssml = Self.buildSsml(text: text, voiceShortName: voice.shortName, rate: voice.rate, pitch: voice.pitch)
        let ssmlMsg = "X-RequestId:\(connID)\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:\(ts)Z\r\nPath:ssml\r\n\r\n\(ssml)"

        do {
            try await wsTask.send(.string(configMsg))
            try await wsTask.send(.string(ssmlMsg))
        } catch {
            return nil
        }

        var audio = Data()
        let deadline = Date().addingTimeInterval(7.5)
        while !Task.isCancelled && Date() < deadline {
            do {
                let message = try await wsTask.receive()
                switch message {
                case .string(let textMsg):
                    if textMsg.contains("Path:turn.end") {
                        return audio.isEmpty ? nil : audio
                    }
                case .data(let raw):
                    if raw.count > 2 {
                        let headerLen = (Int(raw[0]) << 8) | Int(raw[1])
                        let dataStart = 2 + headerLen
                        if dataStart < raw.count {
                            let header = String(decoding: raw[2..<dataStart], as: UTF8.self)
                            if header.contains("Path:audio") {
                                audio.append(raw[dataStart...])
                            }
                        }
                    }
                @unknown default:
                    break
                }
            } catch {
                break
            }
        }
        return audio.isEmpty ? nil : audio
    }

    private static func buildSsml(text: String, voiceShortName: String, rate: String, pitch: String) -> String {
        let escaped = escapeXml(text)
        let parts = voiceShortName.split(separator: "-")
        let lang = parts.count >= 2 ? "\(parts[0])-\(parts[1])" : "zh-CN"
        return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='\(lang)'><voice name='\(voiceShortName)'><prosody pitch='\(pitch)' rate='\(rate)' volume='+0%'>\(escaped)</prosody></voice></speak>"
    }

    private static func escapeXml(_ input: String) -> String {
        var out = ""
        out.reserveCapacity(input.count + 16)
        for ch in input {
            switch ch {
            case "&": out += "&amp;"
            case "<": out += "&lt;"
            case ">": out += "&gt;"
            case "\"": out += "&quot;"
            case "'": out += "&apos;"
            default: out.append(ch)
            }
        }
        return out
    }

    private static func jsUtcDateString() -> String {
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = TimeZone(secondsFromGMT: 0)
        fmt.dateFormat = "EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'"
        return fmt.string(from: Date())
    }

    private static func randomHex(byteCount: Int) -> String {
        (0..<byteCount).map { _ in String(format: "%02X", UInt8.random(in: 0...255)) }.joined()
    }

    // MARK: - Exact Sec-MS-GEC v2 Token (matching edge-tts 7.3.0 / Android EdgeTtsClient)

    private static let sha256Initial: [UInt32] = [
        0x6A09E667, 0xBB67AE85, 0x3C6EF372, 0xA54FF53A,
        0x510E527F, 0x9B05688C, 0x1F83D9AB, 0x5BE0CD19,
    ]
    private static let sha256State: [UInt32] = [
        0xFD9FBEA2, 0x91243CE7, 0xBE499094, 0xCD2E1E0A,
        0x6C006F49, 0x04BD35AB, 0xFEB0A7E4, 0x03EFFBD2,
    ]
    private static let sha256Schedule: [UInt32] = [
        0xEB24BF9E, 0x1558691F, 0xA0C09EE2, 0x0CFA32BA,
        0xA622EE8C, 0xD1DD9491, 0xC0DD25A0, 0xF9E70AB6,
        0xF0C31573, 0x7058CE4E, 0x7188E606, 0x00E5AB33,
        0xD258B060, 0x72766564,
    ]
    private static let sha256RoundConstants: [UInt32] = [
        0x428A2F98, 0x71374491, 0xB5C0FBCF, 0xE9B5DBA5, 0x3956C25B, 0x59F111F1, 0x923F82A4, 0xAB1C5ED5,
        0xD807AA98, 0x12835B01, 0x243185BE, 0x550C7DC3, 0x72BE5D74, 0x80DEB1FE, 0x9BDC06A7, 0xC19BF174,
        0xE49B69C1, 0xEFBE4786, 0x0FC19DC6, 0x240CA1CC, 0x2DE92C6F, 0x4A7484AA, 0x5CB0A9DC, 0x76F988DA,
        0x983E5152, 0xA831C66D, 0xB00327C8, 0xBF597FC7, 0xC6E00BF3, 0xD5A79147, 0x06CA6351, 0x14292967,
        0x27B70A85, 0x2E1B2138, 0x4D2C6DFC, 0x53380D13, 0x650A7354, 0x766A0ABB, 0x81C2C92E, 0x92722C85,
        0xA2BFE8A1, 0xA81A664B, 0xC24B8B70, 0xC76C51A3, 0xD192E819, 0xD6990624, 0xF40E3585, 0x106AA070,
        0x19A4C116, 0x1E376C08, 0x2748774C, 0x34B0BCB5, 0x391C0CB3, 0x4ED8AA4A, 0x5B9CCA4F, 0x682E6FF3,
        0x748F82EE, 0x78A5636F, 0x84C87814, 0x8CC70208, 0x90BEFFFA, 0xA4506CEB, 0xBEF9A3F7, 0xC67178F2,
    ]
    private static let sha256Adjustment: UInt32 = 0xC9DC06A7
    private static let sha256Sigma0Adj: UInt32 = 0x059C0B80
    private static let sha256Sigma1Adj: UInt32 = 0x000B92C0
    private static let cs64Coefficients: [(UInt32, UInt32)] = [
        (0xE82E91B1, 0xB32700D0), (0x44DE24C6, 0x88DFF51D), (0x3BEB65BC, 0x29514038), (0xC89C5933, 0xB328CBDF),
        (0x8D1EC211, 0xD405B4D5), (0x314EF5D5, 0x26E55F3C), (0xE92491B1, 0x607801C6), (0xF0A5B9D5, 0x82B2C1FB),
        (0x06064CF3, 0xFA51A3DA), (0xDA79FA60, 0x207CC464), (0xBED20560, 0x3C3C74F3), (0x89F9C9F8, 0xD2D14B61),
        (0x35FA38C6, 0xBB04A2C1), (0xCB49E3C6, 0xC5626167),
    ]

    private static func rotr32(_ v: UInt32, _ n: UInt32) -> UInt32 { (v >> n) | (v << (32 - n)) }
    private static func rol16(_ v: UInt32) -> UInt32 { (v << 16) | (v >> 16) }
    private static func sigma0(_ v: UInt32) -> UInt32 { rotr32(v, 7) ^ rotr32(v, 18) ^ (v >> 3) }
    private static func sigma1(_ v: UInt32) -> UInt32 { rotr32(v, 17) ^ rotr32(v, 19) ^ (v >> 10) }
    private static func bigSigma0(_ v: UInt32) -> UInt32 { rotr32(v, 2) ^ rotr32(v, 13) ^ rotr32(v, 22) }
    private static func bigSigma1(_ v: UInt32) -> UInt32 { rotr32(v, 6) ^ rotr32(v, 11) ^ rotr32(v, 25) }

    private static func sha256Rounds(_ stateIn: [UInt32], _ words: [UInt32], firstRound: Int = 0) -> [UInt32] {
        var a = stateIn[0], b = stateIn[1], c = stateIn[2], d = stateIn[3]
        var e = stateIn[4], f = stateIn[5], g = stateIn[6], h = stateIn[7]
        for i in firstRound..<64 {
            let k = (firstRound == 14 && i == 14) ? sha256Adjustment : sha256RoundConstants[i]
            let t1 = h &+ bigSigma1(e) &+ (g ^ (e & (f ^ g))) &+ k &+ words[i]
            let t2 = bigSigma0(a) &+ ((a & b) | (c & (a | b)))
            h = g; g = f; f = e; e = d &+ t1
            d = c; c = b; b = a; a = t1 &+ t2
        }
        return [a, b, c, d, e, f, g, h]
    }

    private static func expandSchedule(_ words: inout [UInt32], from firstWord: Int = 16) {
        for i in firstWord..<64 {
            words[i] = sigma1(words[i - 2]) &+ words[i - 7] &+ sigma0(words[i - 15]) &+ words[i - 16]
        }
    }

    private static func sha256Init(_ prefix7: [UInt8]) -> [UInt32] {
        var words = [UInt32](repeating: 0, count: 64)
        words[14] = (UInt32(prefix7[0]) << 16) | (UInt32(prefix7[1]) << 8) | UInt32(prefix7[2])
        words[15] = (UInt32(prefix7[3]) << 24) | (UInt32(prefix7[4]) << 16) | (UInt32(prefix7[5]) << 8) | UInt32(prefix7[6])
        for i in 16..<30 {
            var value = sha256Schedule[i - 16]
            if i - 2 >= 14 {
                value = value &+ (i == 16 ? (sigma1(words[i - 2]) ^ sha256Sigma1Adj) : sigma1(words[i - 2]))
            }
            if i - 7 >= 14 { value = value &+ words[i - 7] }
            if i - 15 >= 14 {
                value = value &+ (i == 29 ? (sigma0(words[i - 15]) ^ sha256Sigma0Adj) : sigma0(words[i - 15]))
            }
            words[i] = value
        }
        words[30] = sigma1(words[28]) &+ words[23] &+ sigma0(words[15]) &+ words[14] &+ sha256Adjustment &- sha256RoundConstants[14]
        expandSchedule(&words, from: 31)
        let working = sha256Rounds(sha256State, words, firstRound: 14)
        return (0..<8).map { sha256Initial[$0] &+ working[$0] }
    }

    private static func sha256Digest(_ data: [UInt8]) -> [UInt8] {
        let length = UInt64(57 + data.count)
        let tail = Array(data.dropFirst(7))
        let zeroPad = Int((55 - Int64(length % 64) + 64) % 64)
        var padded = tail
        padded.append(0x80)
        padded.append(contentsOf: repeatElement(UInt8(0), count: zeroPad))
        let bitLen = length * 8
        for b in 0..<8 {
            padded.append(UInt8((bitLen >> UInt64(56 - b * 8)) & 0xFF))
        }
        var state = sha256Init(Array(data.prefix(7)))
        var words = [UInt32](repeating: 0, count: 64)
        var offset = 0
        while offset < padded.count {
            for i in 0..<16 {
                let base = offset + i * 4
                words[i] = (UInt32(padded[base]) << 24) | (UInt32(padded[base + 1]) << 16) | (UInt32(padded[base + 2]) << 8) | UInt32(padded[base + 3])
            }
            expandSchedule(&words, from: 16)
            let working = sha256Rounds(state, words, firstRound: 0)
            state = (0..<8).map { state[$0] &+ working[$0] }
            offset += 64
        }
        var out: [UInt8] = []
        out.reserveCapacity(32)
        for w in state {
            out.append(UInt8((w >> 24) & 0xFF))
            out.append(UInt8((w >> 16) & 0xFF))
            out.append(UInt8((w >> 8) & 0xFF))
            out.append(UInt8(w & 0xFF))
        }
        return out
    }

    private static func wordsLe4Even(_ data: [UInt8]) -> [UInt32] {
        let padLen = ((-data.count) % 4 + 4) % 4
        var padded = data
        if padLen > 0 { padded.append(contentsOf: repeatElement(UInt8(0), count: padLen)) }
        var out: [UInt32] = []
        var i = 0
        while i < padded.count {
            let w = UInt32(padded[i]) | (UInt32(padded[i + 1]) << 8) | (UInt32(padded[i + 2]) << 16) | (UInt32(padded[i + 3]) << 24)
            out.append(w)
            i += 4
        }
        if out.count % 2 != 0 { out.append(0) }
        return out
    }

    private static func cs64Digest(_ data: [UInt8], _ digest: [UInt8]) -> (UInt32, UInt32) {
        let keyA = (UInt32(digest[0]) | (UInt32(digest[1]) << 8) | (UInt32(digest[2]) << 16) | (UInt32(digest[3]) << 24)) | 1
        let keyB = (UInt32(digest[4]) | (UInt32(digest[5]) << 8) | (UInt32(digest[6]) << 16) | (UInt32(digest[7]) << 24)) | 1
        let factorA = keyA &* 0x82893933
        let factorB = keyB &* 0x82893933
        var terms: [UInt32] = []
        var offsets: [UInt32] = []
        for (idx, pair) in cs64Coefficients.enumerated() {
            terms.append(pair.0 &* (idx % 2 == 0 ? factorA : factorB))
            offsets.append(pair.1)
        }
        var prefixed: [UInt8] = [0]
        prefixed.append(contentsOf: data)
        for (idx, word) in wordsLe4Even(prefixed).enumerated() {
            var term = word &* (idx % 2 == 0 ? keyA : keyB)
            var off = rol16(word) &* (idx % 2 == 0 ? 0xEF0569FB : 0xC31713DB)
            if idx == 0 {
                term = term &+ (0xF2F90B1A &* factorA)
                off = off &+ 0x0B1A0000
            }
            terms.append(term)
            offsets.append(off)
        }
        var swapAcc: UInt32 = 0, swapLast: UInt32 = 0, state: UInt32 = 0, acc: UInt32 = 0
        var idx = 0
        while idx < terms.count {
            let x = terms[idx], y = terms[idx + 1]
            var t = rol16(offsets[idx] &+ x)
            var q = t &* 0x76F50F34
            swapAcc = swapAcc &+ (rol16(q) &* 0xC3EFEA97 &+ q)
            t = rol16(offsets[idx + 1] &+ y)
            q = t &* 0x1881CE3C
            swapLast = rol16(q) &* 0x35BD1EC9 &+ q
            swapAcc = swapAcc &+ swapLast

            state = state &* keyA &+ x
            state = rol16(state) &* 0xCF98B111
            state = rol16(state) &* 0x87085B9F
            state = rol16(state) &* 0x12CEB96D
            state = rol16(state) &* 0x257E1D83
            acc = acc &+ state
            t = state &* keyB &+ y
            t = rol16(t) &* 0xA27416F5
            t = rol16(t) &* 0xD38396FF
            state = rol16(rol16(t) &* 0x7C932B89) &* 0xBFA49F69
            acc = acc &+ state
            idx += 2
        }
        return (swapLast ^ state, swapAcc ^ acc)
    }

    static func generateSecMsGecV2(unixTimestampSeconds: Double? = nil) -> String {
        var ticks = unixTimestampSeconds ?? Date().timeIntervalSince1970
        ticks += winEpoch
        ticks -= ticks.truncatingRemainder(dividingBy: 300.0)
        let winTicks = Int64((ticks * 10_000_000.0).rounded())
        let raw = Array("\(winTicks)\(trustedClientToken)".utf8)
        let digest = sha256Digest(raw)
        let (c0, c1) = cs64Digest(raw, digest)
        let csBytes: [UInt8] = [
            UInt8(c0 & 0xFF), UInt8((c0 >> 8) & 0xFF), UInt8((c0 >> 16) & 0xFF), UInt8((c0 >> 24) & 0xFF),
            UInt8(c1 & 0xFF), UInt8((c1 >> 8) & 0xFF), UInt8((c1 >> 16) & 0xFF), UInt8((c1 >> 24) & 0xFF),
        ]
        let csHex = csBytes.map { String(format: "%02X", $0) }.joined()
        let shaHex = digest.map { String(format: "%02X", $0) }.joined()
        return "\(csHex)-\(shaHex)"
    }
}
