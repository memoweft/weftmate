import Foundation

struct PhoneClonedVoiceItem: Identifiable, Hashable, Codable, Sendable {
    let id: String
    let name: String
    let durationSec: Double
}

struct PhoneVoiceCloneListResult: Sendable {
    let ok: Bool
    let voices: [PhoneClonedVoiceItem]
    let modelLoaded: Bool
    let freeVramMb: Int
    let error: String
}

/// Pure-Swift 6 HTTP client for a self-hosted IndexTTS-2.5 zero-shot voice cloning server.
/// Supports Bearer token authentication, importing any audio clip (.wav/.mp3/.m4a), listing/deleting voices,
/// and synthesizing natural cloned WAV audio with instant cancellation on voice call interruption.
actor PhoneVoiceCloneClient {
    static let shared = PhoneVoiceCloneClient()

    private let session: URLSession
    private var activeTasks: [UUID: URLSessionDataTask] = [:]

    init() {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 45
        cfg.timeoutIntervalForResource = 55
        self.session = URLSession(configuration: cfg)
    }

    func cancelAll() {
        let snapshot = activeTasks.values
        activeTasks.removeAll()
        for task in snapshot {
            task.cancel()
        }
    }

    private func normalizedBase(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }

    private func makeRequest(url: URL, method: String, token: String, timeout: TimeInterval = 20) -> URLRequest {
        var req = URLRequest(url: url, timeoutInterval: timeout)
        req.httpMethod = method
        let cleanToken = token.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanToken.isEmpty {
            req.setValue("Bearer \(cleanToken)", forHTTPHeaderField: "Authorization")
        }
        return req
    }

    func fetchVoices(baseURL: String, token: String) async -> PhoneVoiceCloneListResult {
        let base = normalizedBase(baseURL)
        guard !base.isEmpty, let url = URL(string: "\(base)/v1/voices") else {
            return PhoneVoiceCloneListResult(ok: false, voices: [], modelLoaded: false, freeVramMb: 0, error: "未配置克隆服务地址")
        }
        let req = makeRequest(url: url, method: "GET", token: token, timeout: 10)
        do {
            let (data, response) = try await session.data(for: req)
            guard let http = response as? HTTPURLResponse else {
                return PhoneVoiceCloneListResult(ok: false, voices: [], modelLoaded: false, freeVramMb: 0, error: "服务响应异常")
            }
            if http.statusCode == 401 {
                return PhoneVoiceCloneListResult(ok: false, voices: [], modelLoaded: false, freeVramMb: 0, error: "密钥验证失败（401），请核对克隆服务密钥")
            }
            guard (200...299).contains(http.statusCode) else {
                return PhoneVoiceCloneListResult(ok: false, voices: [], modelLoaded: false, freeVramMb: 0, error: "克隆服务暂不可用（HTTP \(http.statusCode)）")
            }
            guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                return PhoneVoiceCloneListResult(ok: false, voices: [], modelLoaded: false, freeVramMb: 0, error: "返回格式异常")
            }
            let rawVoices = obj["voices"] as? [[String: Any]] ?? []
            let items: [PhoneClonedVoiceItem] = rawVoices.compactMap { row in
                guard let id = row["id"] as? String, !id.isEmpty, let name = row["name"] as? String else { return nil }
                let dur = (row["durationSec"] as? NSNumber)?.doubleValue ?? 0
                return PhoneClonedVoiceItem(id: id, name: name, durationSec: dur)
            }
            let modelLoaded = obj["modelLoaded"] as? Bool ?? false
            let freeVramMb = (obj["freeVramMb"] as? NSNumber)?.intValue ?? 0
            let err = obj["error"] as? String ?? ""
            return PhoneVoiceCloneListResult(ok: true, voices: items, modelLoaded: modelLoaded, freeVramMb: freeVramMb, error: err)
        } catch {
            return PhoneVoiceCloneListResult(ok: false, voices: [], modelLoaded: false, freeVramMb: 0, error: "暂时连不上电脑克隆服务（请检查网络或电脑服务状态）")
        }
    }

    func importVoice(
        baseURL: String,
        token: String,
        name: String,
        fileName: String,
        audioData: Data
    ) async -> (ok: Bool, voice: PhoneClonedVoiceItem?, voices: [PhoneClonedVoiceItem], error: String) {
        let base = normalizedBase(baseURL)
        guard !base.isEmpty, let url = URL(string: "\(base)/v1/voices/import") else {
            return (false, nil, [], "未配置克隆服务地址")
        }
        let boundary = "WeftMateBoundary-\(UUID().uuidString)"
        var req = makeRequest(url: url, method: "POST", token: token, timeout: 30)
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")

        var body = Data()
        let safeFile = fileName.isEmpty ? "sample.wav" : fileName
        body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"name\"\r\n\r\n\(name)\r\n".utf8))
        body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"file\"; filename=\"\(safeFile)\"\r\nContent-Type: application/octet-stream\r\n\r\n".utf8))
        body.append(audioData)
        body.append(Data("\r\n--\(boundary)--\r\n".utf8))
        req.httpBody = body

        do {
            let (data, response) = try await session.data(for: req)
            guard let http = response as? HTTPURLResponse else {
                return (false, nil, [], "上传响应异常")
            }
            if http.statusCode == 401 {
                return (false, nil, [], "密钥验证失败（401）")
            }
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            guard (200...299).contains(http.statusCode) else {
                let detail = obj["detail"] as? String ?? "导入失败（HTTP \(http.statusCode)）"
                return (false, nil, [], detail)
            }
            let rawList = obj["voices"] as? [[String: Any]] ?? []
            let list: [PhoneClonedVoiceItem] = rawList.compactMap { row in
                guard let id = row["id"] as? String, !id.isEmpty, let vName = row["name"] as? String else { return nil }
                return PhoneClonedVoiceItem(id: id, name: vName, durationSec: (row["durationSec"] as? NSNumber)?.doubleValue ?? 0)
            }
            let createdRow = obj["voice"] as? [String: Any]
            let created = createdRow.flatMap { row -> PhoneClonedVoiceItem? in
                guard let id = row["id"] as? String, let vName = row["name"] as? String else { return nil }
                return PhoneClonedVoiceItem(id: id, name: vName, durationSec: (row["durationSec"] as? NSNumber)?.doubleValue ?? 0)
            }
            return (true, created, list, "")
        } catch {
            return (false, nil, [], "音频上传失败，请检查网络连接")
        }
    }

    func deleteVoice(baseURL: String, token: String, voiceID: String) async -> (ok: Bool, voices: [PhoneClonedVoiceItem]) {
        let base = normalizedBase(baseURL)
        guard !base.isEmpty, let url = URL(string: "\(base)/v1/voices/\(voiceID)") else { return (false, []) }
        let req = makeRequest(url: url, method: "DELETE", token: token, timeout: 15)
        do {
            let (data, response) = try await session.data(for: req)
            guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode),
                  let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                return (false, [])
            }
            let rawList = obj["voices"] as? [[String: Any]] ?? []
            let list: [PhoneClonedVoiceItem] = rawList.compactMap { row in
                guard let id = row["id"] as? String, !id.isEmpty, let vName = row["name"] as? String else { return nil }
                return PhoneClonedVoiceItem(id: id, name: vName, durationSec: (row["durationSec"] as? NSNumber)?.doubleValue ?? 0)
            }
            return (true, list)
        } catch {
            return (false, [])
        }
    }

    func synthesizeWav(baseURL: String, token: String, voiceID: String, text: String) async -> Data? {
        let base = normalizedBase(baseURL)
        let clean = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !base.isEmpty, !voiceID.isEmpty, !clean.isEmpty, !Task.isCancelled,
              let url = URL(string: "\(base)/v1/audio/speech") else {
            return nil
        }
        var req = makeRequest(url: url, method: "POST", token: token, timeout: 40)
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let payload: [String: Any] = [
            "input": clean,
            "voice": voiceID,
            "emotionAuto": true,
        ]
        guard let body = try? JSONSerialization.data(withJSONObject: payload) else { return nil }
        req.httpBody = body

        let taskID = UUID()
        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                let dataTask = session.dataTask(with: req) { [weak self] data, response, _ in
                    Task { await self?.removeTask(taskID) }
                    guard let http = response as? HTTPURLResponse,
                          (200...299).contains(http.statusCode),
                          let data, data.count > 44 else {
                        continuation.resume(returning: nil)
                        return
                    }
                    continuation.resume(returning: data)
                }
                activeTasks[taskID] = dataTask
                dataTask.resume()
            }
        } onCancel: {
            Task { await self.cancelTask(taskID) }
        }
    }

    private func removeTask(_ id: UUID) {
        activeTasks.removeValue(forKey: id)
    }

    private func cancelTask(_ id: UUID) {
        activeTasks.removeValue(forKey: id)?.cancel()
    }
}
