package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.GatewayEntity
import com.example.data.local.UserAccountEntity
import com.example.domain.ProviderCatalog
import com.example.domain.QuotaEngine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    viewModel: AdminViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showAddGatewayDialog by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<UserAccountEntity?>(null) }
    var keyEditingGateway by remember { mutableStateOf<GatewayEntity?>(null) }

    LaunchedEffect(state.feedbackMessage) {
        state.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Quản trị Admin (GĐ5)") },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("admin_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại")
                    }
                }
            )
        },
        floatingActionButton = {
            if (state.isAuthorized && selectedTab == 0) {
                FloatingActionButton(
                    onClick = { showAddGatewayDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_gateway_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Thêm cổng API mới")
                }
            }
        }
    ) { innerPadding ->
        if (!state.isAuthorized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp)
                    )
                    Text("Truy cập bị từ chối", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Tài khoản hiện tại không có quyền Quản trị viên (Admin).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onNavigateBack) { Text("Quay lại Chat") }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Cổng API") },
                    modifier = Modifier.testTag("admin_tab_gateways")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Limit User") },
                    modifier = Modifier.testTag("admin_tab_users")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Thống kê") },
                    modifier = Modifier.testTag("admin_tab_stats")
                )
            }

            when (selectedTab) {
                0 -> GatewaysTab(
                    gateways = state.gateways,
                    onToggle = viewModel::toggleGateway,
                    onMove = viewModel::moveGateway,
                    onAssignKey = { keyEditingGateway = it },
                    onSimulateFailure = viewModel::setSimulateFailure,
                    onClearCooldown = viewModel::clearCooldown,
                    onDelete = viewModel::deleteGateway
                )

                1 -> UsersLimitTab(
                    users = state.usersWithUsage,
                    onEditUser = { editingUser = it }
                )

                2 -> StatisticsTab(
                    selectedPeriod = state.selectedPeriod,
                    stats = state.stats,
                    onSelectPeriod = viewModel::selectPeriod
                )
            }
        }
    }

    if (showAddGatewayDialog) {
        AddGatewayDialog(
            onConfirm = { name, provider, model, baseUrl, apiKey, ctx, rpm, rpd, inCost, outCost ->
                viewModel.addGateway(name, provider, model, baseUrl, apiKey, ctx, rpm, rpd, inCost, outCost)
                showAddGatewayDialog = false
            },
            onDismiss = { showAddGatewayDialog = false }
        )
    }

    keyEditingGateway?.let { gw ->
        AssignGatewayKeyDialog(
            gateway = gw,
            onSave = { newKey ->
                viewModel.assignKeyToGateway(gw, newKey)
                keyEditingGateway = null
            },
            onDismiss = { keyEditingGateway = null }
        )
    }

    editingUser?.let { targetUser ->
        EditUserLimitDialog(
            user = targetUser,
            onConfirm = { rpm, rpd, dailyTokens, blocked ->
                viewModel.updateUserLimits(targetUser.userId, rpm, rpd, dailyTokens, blocked)
                editingUser = null
            },
            onDismiss = { editingUser = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GatewaysTab(
    gateways: List<GatewayEntity>,
    onToggle: (String, Boolean) -> Unit,
    onMove: (String, Boolean) -> Unit,
    onAssignKey: (GatewayEntity) -> Unit,
    onSimulateFailure: (String, String) -> Unit,
    onClearCooldown: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    val now = System.currentTimeMillis()
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(gateways, key = { it.id }) { gw ->
            val inCooldown = gw.cooldownUntilMs > now
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "#${gw.priority} • ${gw.name}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${gw.providerType} • ${gw.modelId}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = gw.enabled,
                            onCheckedChange = { onToggle(gw.id, it) },
                            modifier = Modifier.testTag("toggle_gateway_${gw.id}")
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusChip(
                            text = when {
                                !gw.requiresKey -> "Không cần key riêng"
                                gw.hasConfiguredKey -> "Secrets Key: Sẵn sàng"
                                else -> "Chưa có key — Tự tắt"
                            },
                            isPositive = !gw.requiresKey || gw.hasConfiguredKey
                        )
                        StatusChip(
                            text = "CTX ${QuotaEngine.formatCompactTokens(gw.contextWindowTokens)}",
                            isPositive = true
                        )
                        StatusChip(
                            text = "RPM ${gw.rpmLimit} • RPD ${gw.rpdLimit}",
                            isPositive = true
                        )
                        StatusChip(
                            text = "$${gw.inputCostPer1M}/$${gw.outputCostPer1M} per 1M",
                            isPositive = true
                        )
                    }

                    if (inCooldown) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Tạm nghỉ tới ${QuotaEngine.formatTime(gw.cooldownUntilMs)} (${gw.lastError})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onClearCooldown(gw.id) }) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Mở lại")
                                }
                            }
                        }
                    }

                    // GĐ3 Failover test simulator controls
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Kiểm thử chuyển cổng tự động (GĐ3):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("" to "Bình thường", "429" to "Giả lập 429", "TIMEOUT" to "Timeout", "503" to "Lỗi 503")
                                .forEach { (mode, label) ->
                                    FilterChip(
                                        selected = gw.simulateFailureMode == mode,
                                        onClick = { onSimulateFailure(gw.id, mode) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                onClick = { onAssignKey(gw) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.Key, contentDescription = "Gắn API Key", modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (gw.hasConfiguredKey) "Đổi key" else "Gắn key", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { onMove(gw.id, true) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.ArrowUpward, contentDescription = "Tăng ưu tiên", modifier = Modifier.size(15.dp))
                            }
                            OutlinedButton(
                                onClick = { onMove(gw.id, false) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.ArrowDownward, contentDescription = "Giảm ưu tiên", modifier = Modifier.size(15.dp))
                            }
                        }

                        if (gateways.size > 1) {
                            IconButton(onClick = { onDelete(gw.id) }) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "Xóa cổng API",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun StatusChip(text: String, isPositive: Boolean) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isPositive) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.errorContainer
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (isPositive) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun UsersLimitTab(
    users: List<UserWithUsage>,
    onEditUser: (UserAccountEntity) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(users, key = { it.user.userId }) { item ->
            val u = item.user
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(u.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                u.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { onEditUser(u) },
                            modifier = Modifier.testTag("edit_user_${u.userId}")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sửa limit")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "RPM: ${item.rpmUsed}/${u.rpmLimit} • RPD: ${item.rpdUsed}/${u.rpdLimit}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            QuotaEngine.formatVnd(item.costUsdToday),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        "Token hôm nay: ${QuotaEngine.formatCompactTokens(item.tokensToday)} / ${QuotaEngine.formatCompactTokens(u.dailyTokenLimit)}" +
                            if (u.isBlocked) " • ĐANG KHÓA" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (u.isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StatisticsTab(
    selectedPeriod: StatsPeriod,
    stats: AdminStats,
    onSelectPeriod: (StatsPeriod) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatsPeriod.entries.forEach { period ->
                FilterChip(
                    selected = selectedPeriod == period,
                    onClick = { onSelectPeriod(period) },
                    label = { Text(period.labelVi) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatKpiCard(
                title = "Tổng Request",
                value = "${stats.totalRequests}",
                subtext = "Failover: ${stats.failoverEvents}",
                modifier = Modifier.weight(1f)
            )
            StatKpiCard(
                title = "Chi phí ước tính",
                value = QuotaEngine.formatUsd(stats.totalCostUsd),
                subtext = QuotaEngine.formatVnd(stats.totalCostUsd),
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatKpiCard(
                title = "Token đầu vào",
                value = QuotaEngine.formatCompactTokens(stats.totalInputTokens),
                subtext = "${stats.totalInputTokens} tok",
                modifier = Modifier.weight(1f)
            )
            StatKpiCard(
                title = "Token đầu ra",
                value = QuotaEngine.formatCompactTokens(stats.totalOutputTokens),
                subtext = "${stats.totalOutputTokens} tok",
                modifier = Modifier.weight(1f)
            )
        }

        BreakdownSection(title = "Thống kê theo Cổng API", rows = stats.byGateway)
        BreakdownSection(title = "Thống kê theo Model", rows = stats.byModel)
    }
}

@Composable
private fun StatKpiCard(
    title: String,
    value: String,
    subtext: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(subtext, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BreakdownSection(title: String, rows: List<BreakdownRow>) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (rows.isEmpty()) {
                Text(
                    "Chưa có dữ liệu sử dụng trong khoảng thời gian này.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val maxTokens = rows.maxOf { it.totalTokens }.coerceAtLeast(1)
                rows.forEach { row ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(row.label, style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${row.requests} lượt • ${QuotaEngine.formatUsd(row.costUsd)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { row.totalTokens.toFloat() / maxTokens.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(999.dp))
                        )
                        Text(
                            "Vào: ${row.inputTokens} • Ra: ${row.outputTokens} token",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddGatewayDialog(
    onConfirm: (String, String, String, String, String, Int, Int, Int, Double, Double) -> Unit,
    onDismiss: () -> Unit
) {
    var provider by remember { mutableStateOf("GOOGLE") }
    var name by remember { mutableStateOf("Google Gemini 2.5 Pro") }
    var modelId by remember { mutableStateOf("gemini-2.5-pro") }
    var baseUrl by remember { mutableStateOf(ProviderCatalog.specFor("GOOGLE").defaultBaseUrl) }
    var apiKey by remember { mutableStateOf("") }
    var contextWindow by remember { mutableStateOf("32000") }
    var rpm by remember { mutableStateOf("15") }
    var rpd by remember { mutableStateOf("300") }
    var inCost by remember { mutableStateOf("1.25") }
    var outCost by remember { mutableStateOf("5.00") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm cổng API mới") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ProviderCatalog.providers.forEach { spec ->
                        FilterChip(
                            selected = provider == spec.type,
                            onClick = {
                                provider = spec.type
                                name = spec.displayName
                                modelId = spec.defaultModel
                                baseUrl = spec.defaultBaseUrl
                                inCost = spec.defaultInCost.toString()
                                outCost = spec.defaultOutCost.toString()
                            },
                            label = { Text(spec.type, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên hiển thị") }, singleLine = true)
                OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID") }, singleLine = true)
                OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Base URL / Endpoint") }, singleLine = true)
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key riêng (tùy chọn)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = contextWindow,
                    onValueChange = { contextWindow = it },
                    label = { Text("Cửa sổ ngữ cảnh (token)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rpm,
                        onValueChange = { rpm = it },
                        label = { Text("RPM") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = rpd,
                        onValueChange = { rpd = it },
                        label = { Text("RPD") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inCost,
                        onValueChange = { inCost = it },
                        label = { Text("Giá In $/1M") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = outCost,
                        onValueChange = { outCost = it },
                        label = { Text("Giá Out $/1M") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && modelId.isNotBlank()) {
                        onConfirm(
                            name,
                            provider,
                            modelId,
                            baseUrl,
                            apiKey,
                            contextWindow.toIntOrNull() ?: 32_000,
                            rpm.toIntOrNull() ?: 15,
                            rpd.toIntOrNull() ?: 300,
                            inCost.toDoubleOrNull() ?: 0.15,
                            outCost.toDoubleOrNull() ?: 0.60
                        )
                    }
                }
            ) { Text("Thêm cổng") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
private fun AssignGatewayKeyDialog(
    gateway: GatewayEntity,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var keyText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gắn API Key: ${gateway.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Model: ${gateway.modelId}\nĐể trống và lưu nếu muốn gỡ key riêng của cổng này.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    label = { Text("Dán API Key mới") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(keyText.trim()) }) { Text("Lưu & Bật") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
private fun EditUserLimitDialog(
    user: UserAccountEntity,
    onConfirm: (Int, Int, Int, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var rpm by remember { mutableStateOf(user.rpmLimit.toString()) }
    var rpd by remember { mutableStateOf(user.rpdLimit.toString()) }
    var dailyTokens by remember { mutableStateOf(user.dailyTokenLimit.toString()) }
    var isBlocked by remember { mutableStateOf(user.isBlocked) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chỉnh hạn mức: ${user.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rpm,
                    onValueChange = { rpm = it },
                    label = { Text("Request / phút (RPM)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = rpd,
                    onValueChange = { rpd = it },
                    label = { Text("Request / ngày (RPD)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = dailyTokens,
                    onValueChange = { dailyTokens = it },
                    label = { Text("Giới hạn Token / ngày") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tạm khóa tài khoản")
                    Switch(checked = isBlocked, onCheckedChange = { isBlocked = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        rpm.toIntOrNull() ?: user.rpmLimit,
                        rpd.toIntOrNull() ?: user.rpdLimit,
                        dailyTokens.toIntOrNull() ?: user.dailyTokenLimit,
                        isBlocked
                    )
                }
            ) { Text("Lưu hạn mức") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}
