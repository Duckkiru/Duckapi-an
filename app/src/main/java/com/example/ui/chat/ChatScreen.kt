package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.QuotaEngine
import com.example.ui.components.MarkdownRenderer
import com.example.ui.keys.ApiKeysBottomSheet
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onOpenAdmin: () -> Unit,
    onSignOut: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var inputText by rememberSaveable { mutableStateOf("") }
    var showQuotaSheet by remember { mutableStateOf(false) }
    var showCompressionDialog by remember { mutableStateOf(false) }
    var showApiKeysSheet by remember { mutableStateOf(false) }

    val configuredGatewaysCount = state.gateways.count { it.hasConfiguredKey && it.enabled }

    // Auto-scroll when messages arrive or stream updates
    LaunchedEffect(state.messages.size, state.streamingText.length) {
        val totalItems = state.messages.size + if (state.isStreaming) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatDrawerContent(
                user = state.user,
                conversations = state.conversations,
                activeConversationId = state.activeConversation?.id,
                darkMode = state.settings.darkMode,
                autoSpeakTts = state.settings.autoSpeakTts,
                onNewChat = {
                    viewModel.startNewConversation()
                    scope.launch { drawerState.close() }
                },
                onSelectConversation = { convId ->
                    viewModel.selectConversation(convId)
                    scope.launch { drawerState.close() }
                },
                onDeleteConversation = viewModel::deleteConversation,
                onToggleDarkMode = viewModel::toggleDarkMode,
                onToggleAutoSpeak = viewModel::toggleAutoSpeakTts,
                onOpenAdmin = {
                    scope.launch { drawerState.close() }
                    onOpenAdmin()
                },
                onSignOut = {
                    scope.launch { drawerState.close() }
                    onSignOut()
                }
            )
        }
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                ChatTopHeader(
                    activeGatewayLabel = state.gateways
                        .firstOrNull { it.enabled && (!it.requiresKey || it.hasConfiguredKey) }
                        ?.name ?: "Chưa gắn API Key",
                    contextPercent = state.contextMetrics.percentInt,
                    configuredKeysCount = configuredGatewaysCount,
                    rpmRemaining = state.quota?.rpmRemaining,
                    autoSpeakTts = state.settings.autoSpeakTts,
                    isAdmin = state.user?.isAdmin == true,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenCompression = { showCompressionDialog = true },
                    onOpenApiKeys = { showApiKeysSheet = true },
                    onOpenQuota = { showQuotaSheet = true },
                    onToggleAutoSpeak = { viewModel.toggleAutoSpeakTts(!state.settings.autoSpeakTts) },
                    onOpenAdmin = onOpenAdmin
                )
            },
            bottomBar = {
                ChatComposerBar(
                    value = inputText,
                    onValueChange = { inputText = it },
                    isStreaming = state.isStreaming,
                    quota = state.quota,
                    onSend = {
                        if (inputText.isNotBlank()) {
                            val toSend = inputText
                            inputText = ""
                            viewModel.sendMessage(toSend)
                        }
                    },
                    onStop = viewModel::stopGeneration,
                    onOpenQuota = { showQuotaSheet = true }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize()
                ) {
                    // Interactive API key status strip (1-tap to attach Google Gemini & other API keys)
                    Surface(
                        color = if (configuredGatewaysCount > 0) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showApiKeysSheet = true }
                            .testTag("api_key_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = if (configuredGatewaysCount > 0) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (configuredGatewaysCount > 0) {
                                    "Đang bật $configuredGatewaysCount cổng API • Chạm để thêm/đổi key Google, OpenAI, Claude, DeepSeek…"
                                } else {
                                    "Không cần đăng nhập — Chạm đây để gắn API Key (Google Gemini, OpenAI, Claude, DeepSeek, Groq…)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // GĐ4 Compression status banner
                    AnimatedVisibility(visible = state.compressionBanner != null) {
                        state.compressionBanner?.let { banner ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Compress,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = banner,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = viewModel::dismissCompressionBanner,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Đóng", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Error / Quota / Exhausted Gateways banner
                    AnimatedVisibility(visible = state.errorBanner != null) {
                        state.errorBanner?.let { error ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = error,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = viewModel::dismissError,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Đóng", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (state.messages.isEmpty() && !state.isStreaming) {
                        EmptyWelcomeArea(
                            userName = state.user?.displayName ?: "bạn",
                            onPromptClick = { prompt -> viewModel.sendMessage(prompt) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(items = state.messages, key = { it.id }) { message ->
                                MessageItemCard(
                                    message = message,
                                    isSpeaking = state.ttsState.speakingMessageId == message.id,
                                    onTogglePin = { viewModel.togglePin(message) },
                                    onToggleSpeak = { viewModel.speakMessage(message) }
                                )
                            }

                            if (state.isStreaming) {
                                item(key = "streaming_bubble") {
                                    StreamingBubbleCard(
                                        gatewayName = state.streamingGatewayName,
                                        modelName = state.streamingModelName,
                                        failoverNotice = state.streamingFailoverNotice,
                                        text = state.streamingText
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQuotaSheet) {
        QuotaDetailsBottomSheet(
            quota = state.quota,
            gatewayStatuses = state.gatewayStatuses,
            onDismiss = { showQuotaSheet = false }
        )
    }

    if (showCompressionDialog) {
        ContextCompressionDialog(
            metrics = state.contextMetrics,
            summaryText = state.activeConversation?.contextSummary.orEmpty(),
            onCompressNow = viewModel::triggerManualCompression,
            onDismiss = { showCompressionDialog = false }
        )
    }

    if (showApiKeysSheet) {
        ApiKeysBottomSheet(
            savedKeys = state.settings.userApiKeys,
            onSaveProviderKey = viewModel::saveProviderApiKey,
            onAddCustomGateway = viewModel::addCustomGatewayWithKey,
            onDismiss = { showApiKeysSheet = false }
        )
    }
}

@Composable
private fun ChatTopHeader(
    activeGatewayLabel: String,
    contextPercent: Int,
    configuredKeysCount: Int,
    rpmRemaining: Int?,
    autoSpeakTts: Boolean,
    isAdmin: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenCompression: () -> Unit,
    onOpenApiKeys: () -> Unit,
    onOpenQuota: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onOpenAdmin: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.testTag("open_drawer_button")
            ) {
                Icon(Icons.Filled.Menu, contentDescription = "Mở lịch sử trò chuyện")
            }

            // Active model & Context % pill
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenCompression)
                    .testTag("context_status_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = activeGatewayLabel,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (contextPercent >= 70) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = "CTX $contextPercent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (contextPercent >= 70) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(4.dp))

            // 1-tap Gắn API Key button
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (configuredKeysCount > 0) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenApiKeys)
                    .testTag("top_api_keys_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = "Gắn API Key",
                        tint = if (configuredKeysCount > 0) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (configuredKeysCount > 0) "$configuredKeysCount" else "API",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (configuredKeysCount > 0) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onPrimary
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            // GĐ2 Quota badge
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenQuota)
                    .testTag("quota_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = "Xem hạn mức",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${rpmRemaining ?: "--"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            IconButton(
                onClick = onToggleAutoSpeak,
                modifier = Modifier.size(40.dp).testTag("auto_tts_toggle")
            ) {
                Icon(
                    imageVector = if (autoSpeakTts) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                    contentDescription = if (autoSpeakTts) "Tắt tự động đọc giọng nói" else "Bật tự động đọc giọng nói",
                    tint = if (autoSpeakTts) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (isAdmin) {
                IconButton(
                    onClick = onOpenAdmin,
                    modifier = Modifier.size(40.dp).testTag("top_admin_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AdminPanelSettings,
                        contentDescription = "Trang quản trị Admin",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyWelcomeArea(
    userName: String,
    onPromptClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val quickPrompts = listOf(
        "Viết hàm Kotlin xử lý failover đa cổng API khi gặp lỗi 429 và timeout",
        "Lập kế hoạch 7 ngày học Jetpack Compose cho người mới",
        "Dịch tự nhiên sang tiếng Anh: Hệ thống tự nén ngữ cảnh nhưng giữ nguyên tin gốc",
        "Tóm tắt kiến trúc sạch cho ứng dụng chat AI trên di động"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().height(138.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_welcome_art_1796955680299),
                contentDescription = "Nghệ thuật trang chào Duck API",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Xin chào, $userName",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Tôi có thể giúp gì cho bạn hôm nay? Chọn gợi ý nhanh hoặc nhập câu hỏi bên dưới.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            quickPrompts.forEachIndexed { idx, prompt ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPromptClick(prompt) }
                        .testTag("quick_prompt_$idx")
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingBubbleCard(
    gatewayName: String,
    modelName: String,
    failoverNotice: String,
    text: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = if (gatewayName.isNotBlank()) "Đang trả lời qua $gatewayName ($modelName)…" else "Đang chọn cổng API tối ưu…",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (failoverNotice.isNotBlank()) {
            Text(
                text = failoverNotice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        if (text.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    MarkdownRenderer(markdown = "$text ▌")
                }
            }
        }
    }
}

@Composable
private fun ChatComposerBar(
    value: String,
    onValueChange: (String) -> Unit,
    isStreaming: Boolean,
    quota: com.example.domain.QuotaSnapshot?,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onOpenQuota: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (quota != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenQuota)
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Còn ${quota.rpmRemaining}/${quota.rpmLimit} lượt/phút • ${quota.rpdRemaining}/${quota.rpdLimit} lượt/ngày",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (quota.rpmRemaining <= 2 || quota.rpdRemaining <= 5) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = "Reset ${QuotaEngine.formatTime(quota.minuteResetAtMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    placeholder = {
                        Text(
                            "Nhập câu hỏi tiếng Việt hoặc dán mã nguồn…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    maxLines = 5,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (!isStreaming) onSend() }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_input_field")
                )

                Surface(
                    shape = CircleShape,
                    color = if (isStreaming) MaterialTheme.colorScheme.error
                    else if (value.isNotBlank()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (isStreaming) onStop() else if (value.isNotBlank()) onSend()
                        }
                        .testTag(if (isStreaming) "stop_button" else "send_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (isStreaming) "Dừng trả lời" else "Gửi tin nhắn",
                            tint = if (isStreaming) MaterialTheme.colorScheme.onError
                            else if (value.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
