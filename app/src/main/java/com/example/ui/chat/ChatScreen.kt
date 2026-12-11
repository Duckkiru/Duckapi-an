package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.rotate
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
@OptIn(ExperimentalMaterial3Api::class)
fun ChatScreen(
    viewModel: ChatViewModel,
    onOpenAdmin: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var inputText by rememberSaveable { mutableStateOf("") }
    var showQuotaSheet by remember { mutableStateOf(false) }
    var showCompressionDialog by remember { mutableStateOf(false) }
    var showApiKeysSheet by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }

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
                pinnedConversationIds = state.settings.pinnedConversationIds,
                archivedConversationIds = state.settings.archivedConversationIds,
                themeMode = state.settings.themeMode,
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
                onTogglePinConversation = viewModel::toggleConversationPinned,
                onArchiveConversation = { viewModel.setConversationArchived(it, true) },
                onUnarchiveConversation = { viewModel.setConversationArchived(it, false) },
                onRenameConversation = viewModel::renameConversation,
                onSetThemeMode = viewModel::setThemeMode,
                onToggleAutoSpeak = viewModel::toggleAutoSpeakTts,
                onOpenAdmin = {
                    scope.launch { drawerState.close() }
                    onOpenAdmin()
                },
                onOpenStats = {
                    scope.launch { drawerState.close() }
                    showQuotaSheet = true
                }
            )
        }
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                ChatTopHeader(
                    activeGatewayLabel = state.gateways.firstOrNull {
                        it.id == state.activeConversation?.activeGatewayId && it.enabled && (!it.requiresKey || it.hasConfiguredKey)
                    }?.name ?: state.gateways.firstOrNull { it.enabled && (!it.requiresKey || it.hasConfiguredKey) }?.name ?: "Chưa kết nối",
                    contextPercent = state.contextMetrics.percentInt.takeIf {
                        state.gateways.any { gateway -> gateway.enabled && (!gateway.requiresKey || gateway.hasConfiguredKey) }
                    },
                    configuredKeysCount = configuredGatewaysCount,
                    rpmRemaining = state.quota?.rpmRemaining,
                    isAdmin = state.user?.isAdmin == true,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenCompression = { showCompressionDialog = true },
                    onOpenApiKeys = { showApiKeysSheet = true },
                    onOpenQuota = { showQuotaSheet = true },
                    onOpenModelPicker = { showModelPicker = true },
                    onOpenAdmin = onOpenAdmin
                )
            },
            bottomBar = {
                ChatComposerBar(
                    value = inputText,
                    onValueChange = { inputText = it },
                    isStreaming = state.isStreaming,
                    onSend = {
                        if (inputText.isNotBlank()) {
                            val toSend = inputText
                            inputText = ""
                            viewModel.sendMessage(toSend)
                        }
                    },
                    onStop = viewModel::stopGeneration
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
                                    "Đã kết nối $configuredGatewaysCount dịch vụ AI • Chạm để quản lý"
                                } else {
                                    "Chọn dịch vụ AI để kết nối"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    state.quota?.let { quota ->
                        val requestProgress = quota.rpdUsed.toFloat() / quota.rpdLimit.coerceAtLeast(1)
                        val tokenProgress = quota.totalTokensToday.toFloat() / quota.dailyTokenLimit.coerceAtLeast(1)
                        val limitProgress = maxOf(requestProgress, tokenProgress).coerceIn(0f, 1f)
                        val estimatedLimitAt = quota.estimatedLimitAtMs()
                        Surface(
                            color = if (limitProgress >= 0.85f || !quota.canSendRequest) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .clickable { showQuotaSheet = true }
                                .testTag("quota_summary")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Hôm nay ${quota.rpdUsed}/${quota.rpdLimit} lượt · còn ${QuotaEngine.formatCompactTokens(quota.tokensRemaining)} token",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Xem",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { limitProgress },
                                    modifier = Modifier.fillMaxWidth().height(4.dp),
                                    color = if (limitProgress >= 0.85f || !quota.canSendRequest) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = when {
                                        !quota.canSendRequest -> quota.limitRejectionReason().orEmpty()
                                        estimatedLimitAt != null -> "Theo tốc độ hiện tại, có thể chạm giới hạn lúc ${QuotaEngine.formatTime(estimatedLimitAt)} · đặt lại 00:00"
                                        else -> "Làm mới lúc 00:00 · chưa đủ dữ liệu để dự báo thời điểm đạt giới hạn"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (!quota.canSendRequest) MaterialTheme.colorScheme.onErrorContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Compression status banner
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
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (configuredGatewaysCount > 0) "Bắt đầu cuộc trò chuyện" else "Kết nối AI để bắt đầu",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (configuredGatewaysCount > 0) "Nhập câu hỏi bên dưới để trò chuyện." else "Thêm API key của provider bạn muốn sử dụng.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (configuredGatewaysCount == 0) {
                                    Button(onClick = { showApiKeysSheet = true }) {
                                        Icon(Icons.Filled.Key, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Thêm API key")
                                    }
                                }
                            }
                        }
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

    if (showModelPicker) {
        val availableModels = state.gateways.filter { it.enabled && (!it.requiresKey || it.hasConfiguredKey) }
        ModalBottomSheet(onDismissRequest = { showModelPicker = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Chọn model", style = MaterialTheme.typography.titleLarge)
                Text("Model được chọn sẽ ưu tiên xử lý cuộc trò chuyện này.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (availableModels.isEmpty()) {
                    Text("Chưa có model khả dụng. Hãy kết nối dịch vụ AI trước.", style = MaterialTheme.typography.bodyMedium)
                }
                availableModels.forEach { gateway ->
                    val selected = state.activeConversation?.activeGatewayId == gateway.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().clickable {
                            viewModel.selectGateway(gateway.id)
                            showModelPicker = false
                        }
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(gateway.name, style = MaterialTheme.typography.titleSmall)
                            Text("${gateway.providerType} · ${gateway.modelId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatTopHeader(
    activeGatewayLabel: String,
    contextPercent: Int?,
    configuredKeysCount: Int,
    rpmRemaining: Int?,
    isAdmin: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenCompression: () -> Unit,
    onOpenApiKeys: () -> Unit,
    onOpenQuota: () -> Unit,
    onOpenModelPicker: () -> Unit,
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
                    if (contextPercent != null) Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (contextPercent >= 70) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = "Ngữ cảnh $contextPercent%",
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
            if (rpmRemaining != null) Surface(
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
                        text = "$rpmRemaining/ph",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            IconButton(onClick = onOpenModelPicker, modifier = Modifier.size(40.dp).testTag("model_picker_button")) {
                Icon(Icons.Filled.Tune, contentDescription = "Chọn model", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (isAdmin) {
                IconButton(
                    onClick = onOpenAdmin,
                    modifier = Modifier.size(40.dp).testTag("top_admin_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AdminPanelSettings,
                        contentDescription = "Quản lý Cổng API",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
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
    val animation = rememberInfiniteTransition(label = "thinking_sparkle")
    val sparkleRotation by animation.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "sparkle_rotation"
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = "Đang suy nghĩ",
                modifier = Modifier.size(20.dp).rotate(sparkleRotation),
                tint = MaterialTheme.colorScheme.primary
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
    onSend: () -> Unit,
    onStop: () -> Unit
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    placeholder = {
                        Text(
                            "Nhắn tin cho Duck API…",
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
