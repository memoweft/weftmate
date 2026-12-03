import Foundation
import WeftMateCore

/// Bridges PhoneVoiceCallEngine to either Phone-Direct chat (PhoneStandaloneModel)
/// or Computer Host chat (MainChatModel / AppleAppModel) without duplicating UI logic.
@MainActor enum PhoneVoiceChatBridge {
    static func startCall(phone: PhoneStandaloneModel) {
        let engine = PhoneVoiceCallEngine.shared
        engine.startCall(
            modelName: phone.activeModelDisplayName,
            sendUtterance: { [weak phone, weak engine] text in
                guard let phone else { return nil }
                if phone.currentModel == nil {
                    engine?.notice = "请先配置一个手机直连模型，或切换到电脑端"
                    return nil
                }
                let beforeCount = phone.messages.count
                phone.draft = text
                phone.send()

                // Wait for streaming reply to start and finish
                let deadline = Date().addingTimeInterval(90)
                while !Task.isCancelled && Date() < deadline {
                    try? await Task.sleep(for: .milliseconds(160))
                    let msgs = phone.messages
                    if msgs.count > beforeCount,
                       let lastAI = msgs.last(where: { $0.role == "assistant" }) {
                        if !lastAI.text.isEmpty {
                            engine?.aiSubtitle = PhoneSpeechText.stripMarkdown(lastAI.text)
                        }
                        if !phone.busy && lastAI.replyStatus != .replying && lastAI.replyStatus != .queued {
                            return lastAI.text
                        }
                    } else if !phone.busy && Date() > deadline.addingTimeInterval(-85) {
                        // Model failed immediately without appending
                        if let notice = phone.notice { engine?.notice = notice }
                        return nil
                    }
                }
                return phone.messages.last(where: { $0.role == "assistant" })?.text
            },
            stopReply: { [weak phone] in
                phone?.stop()
            }
        )
    }

    static func startCall(app: AppleAppModel, mainChat: MainChatModel) {
        let engine = PhoneVoiceCallEngine.shared
        let modelLabel: String = {
            let id = mainChat.modelID
            if let svc = app.modelServices.flatMap(\.models).first(where: { $0.matches(id) || $0.modelId == id }) {
                return svc.name
            }
            if let legacy = mainChat.models.first(where: { $0.id == id }) {
                return legacy.name
            }
            return app.cloudLogin.selectedComputerName
        }()

        engine.startCall(
            modelName: modelLabel,
            sendUtterance: { [weak app, weak mainChat, weak engine] text in
                guard let app, let mainChat else { return nil }
                if mainChat.chat == nil {
                    await mainChat.configure()
                }
                let baselineIDs = Set(mainChat.window.displayEvents.filter { $0.type == "assistant.message" }.map(\.id))
                mainChat.setDraft(text)
                await mainChat.send()

                let deadline = Date().addingTimeInterval(90)
                var sawRunning = false
                while !Task.isCancelled && Date() < deadline {
                    try? await Task.sleep(for: .milliseconds(450))
                    await mainChat.changes()
                    if mainChat.chat?.running == true {
                        sawRunning = true
                    }
                    if let replyEvent = mainChat.window.displayEvents.last(where: {
                        $0.type == "assistant.message" && !baselineIDs.contains($0.id)
                    }) {
                        let content = replyEvent.text
                        if !content.isEmpty {
                            engine?.aiSubtitle = PhoneSpeechText.stripMarkdown(content)
                        }
                        if mainChat.chat?.running != true && !content.isEmpty {
                            return content
                        }
                    } else if sawRunning && mainChat.chat?.running != true {
                        break
                    }
                    if let err = mainChat.error, !err.isEmpty {
                        engine?.notice = err
                        return nil
                    }
                }
                let latest = mainChat.window.displayEvents.last(where: {
                    $0.type == "assistant.message" && !baselineIDs.contains($0.id)
                })?.text
                if latest == nil, app.offline.hostOffline {
                    engine?.notice = "电脑暂时离线，可切换到手机直连继续对话"
                }
                return latest
            },
            stopReply: { [weak app, weak mainChat] in
                guard let app, let sessionID = mainChat?.chat?.activeSessionId else { return }
                Task { @MainActor in
                    guard let page = try? await app.assistantClient.taskCommands(sessionID: sessionID, before: nil) else { return }
                    for root in page.rootCommands {
                        let task = TaskWorkspaceModel(
                            client: app.assistantClient,
                            taskId: root.commandId,
                            expectedHostId: root.targetDeviceId,
                            expectedSessionId: sessionID,
                            expectedRequestId: root.requestId,
                            accountEpoch: app.accountEpoch,
                            stateDirectory: app.assistantStateDirectory,
                            currentEpoch: { app.accountEpoch },
                            currentSession: { app.session }
                        )
                        await task.refresh()
                        if task.snapshot?.control.canStop == true {
                            await task.requestStop()
                            return
                        }
                    }
                }
            }
        )
    }
}
