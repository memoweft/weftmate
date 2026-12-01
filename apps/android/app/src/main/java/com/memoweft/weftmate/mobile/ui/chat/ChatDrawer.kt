package com.memoweft.weftmate.mobile.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.memoweft.weftmate.mobile.R
import com.memoweft.weftmate.mobile.core.AppTab
import com.memoweft.weftmate.mobile.core.ChatConversation
import com.memoweft.weftmate.mobile.core.WeftAppState
import com.memoweft.weftmate.mobile.ui.components.WeftActionPill
import com.memoweft.weftmate.mobile.ui.components.WeftStatusDot

@Composable
fun ChatDrawerSheet(
    state: WeftAppState,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var search by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("all") } // all, computer, phone
    var renameTarget by remember { mutableStateOf<ChatConversation?>(null) }
    var renameText by remember { mutableStateOf("") }

    val filtered = remember(state.conversations, search, filterMode) {
        state.conversations.filter { conv ->
            val modeOk = when (filterMode) {
                "computer" -> !conv.isPhone
                "phone" -> conv.isPhone
                else -> true
            }
            val searchOk = search.isBlank() ||
                conv.title.contains(search, ignoreCase = true) ||
                conv.preview.contains(search, ignoreCase = true)
            modeOk && searchOk
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = 0.42f))
                .clickable(onClick = onClose),
        )

        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .width(312.dp),
            color = scheme.surface,
            shape = RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                // Top Search + New Chat row (ChatGPT / Claude mobile pattern)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = scheme.surfaceVariant.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.wm_search),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = scheme.onSurfaceVariant,
                            )
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (search.isEmpty()) {
                                    Text(
                                        text = "搜索对话…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                BasicTextField(
                                    value = search,
                                    onValueChange = { search = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = scheme.onSurface,
                                        fontSize = 14.sp,
                                    ),
                                    cursorBrush = SolidColor(scheme.secondary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable {
                                state.createNewChat()
                                onClose()
                            },
                        shape = CircleShape,
                        color = scheme.secondaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.wm_plus),
                                contentDescription = "新建对话",
                                modifier = Modifier.size(20.dp),
                                tint = scheme.secondary,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Agent Workspace Navigation Entries (replaces cluttered bottom 5-tab bar)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    DrawerModuleRow(
                        iconRes = R.drawable.wm_bell,
                        label = "动态",
                        badgeCount = state.unreadFeedCount,
                        onClick = {
                            onClose()
                            state.currentTab = AppTab.Feed
                            state.refreshFeed(force = false)
                        },
                    )
                    DrawerModuleRow(
                        iconRes = R.drawable.wm_goal,
                        label = "目标与计划",
                        trailingText = if (state.goals.isNotEmpty()) "${state.goals.size}" else "",
                        onClick = {
                            onClose()
                            state.currentTab = AppTab.Goals
                            state.refreshGoals(force = false)
                        },
                    )
                    DrawerModuleRow(
                        iconRes = R.drawable.wm_folder,
                        label = "资料库",
                        trailingText = if (state.libraryItems.isNotEmpty()) "${state.libraryItems.size}" else "",
                        onClick = {
                            onClose()
                            state.currentTab = AppTab.Library
                            state.refreshLibrary(force = false)
                        },
                    )
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = scheme.outlineVariant)
                Spacer(Modifier.height(10.dp))

                // Conversations header + mode filter
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "最近对话",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.connection.isComputerConnected || state.conversations.any { !it.isPhone }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("all" to "全部", "computer" to "电脑", "phone" to "手机").forEach { (key, label) ->
                                WeftActionPill(
                                    label = label,
                                    selected = filterMode == key,
                                    onClick = { filterMode = key },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (search.isBlank()) "还没有对话，点右上角 + 开始" else "没有匹配的对话",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(filtered, key = { it.id }) { conv ->
                            DrawerConversationRow(
                                conv = conv,
                                selected = state.activeConversation?.id == conv.id,
                                onSelect = {
                                    state.currentTab = AppTab.Chat
                                    state.openConversation(conv)
                                },
                                onRename = {
                                    renameTarget = conv
                                    renameText = conv.title
                                },
                                onArchive = { state.archiveConversation(conv) },
                                onDelete = { state.deleteConversation(conv) },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = scheme.outlineVariant)
                Spacer(Modifier.height(10.dp))

                // Pinned bottom Account / Host / Settings footer (Claude / ChatGPT mobile pattern)
                val preferredName = state.personalizationSettings.optString("preferredName").trim()
                val avatarChar = preferredName.firstOrNull()?.toString()
                    ?: state.cloudSession?.email?.firstOrNull()?.uppercaseChar()?.toString()
                    ?: "W"
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onClose()
                            state.currentTab = AppTab.Settings
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(scheme.secondary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = avatarChar,
                                color = scheme.onSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = state.connection.hostName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                WeftStatusDot(online = state.connection.isOnline)
                            }
                            Text(
                                text = when {
                                    state.connection.isComputerConnected -> {
                                        val email = state.cloudSession?.email?.takeIf { it.isNotBlank() }
                                        when {
                                            email != null -> "$email · 已连接"
                                            state.connection.hostOrigin.contains("weftmate.com", ignoreCase = true) -> "云端加密中继 · 已连接"
                                            else -> state.connection.hostOrigin
                                        }
                                    }
                                    state.cloudSession != null -> "已登录 ${state.cloudSession!!.email}"
                                    else -> "点击连接 WeftMate 电脑"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.wm_settings),
                            contentDescription = "设置",
                            modifier = Modifier.size(18.dp),
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名对话") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        state.renameConversation(target, renameText)
                        renameTarget = null
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DrawerModuleRow(
    iconRes: Int,
    label: String,
    badgeCount: Int = 0,
    trailingText: String = "",
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = scheme.onSurfaceVariant,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 22.dp, minHeight = 20.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(scheme.secondary)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else "$badgeCount",
                    color = scheme.onSecondary,
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else if (trailingText.isNotBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DrawerConversationRow(
    conv: ChatConversation,
    selected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) scheme.primaryContainer else scheme.surface)
            .clickable(onClick = onSelect)
            .padding(start = 10.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(if (conv.isPhone) R.drawable.wm_phone else R.drawable.wm_pc),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = if (selected) scheme.secondary else scheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = conv.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (conv.preview.isNotBlank()) {
                Text(
                    text = conv.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (conv.isPhone || conv.sessionId.isNotBlank()) {
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.wm_more),
                        contentDescription = "更多",
                        modifier = Modifier.size(15.dp),
                        tint = scheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = scheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    DropdownMenuItem(
                        text = { Text("重命名") },
                        onClick = { menuOpen = false; onRename() },
                    )
                    if (!conv.isPhone) {
                        DropdownMenuItem(
                            text = { Text("归档") },
                            onClick = { menuOpen = false; onArchive() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("删除", color = scheme.error) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}
