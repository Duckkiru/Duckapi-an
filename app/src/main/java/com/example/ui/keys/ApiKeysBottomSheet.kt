package com.example.ui.keys

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.SecretsProvider
import com.example.domain.ProviderCatalog
import com.example.domain.ProviderSpec

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ApiKeysBottomSheet(
    savedKeys: Map<String, String>,
    onSaveProviderKey: (providerType: String, apiKey: String) -> Unit,
    onAddCustomGateway: (name: String, providerType: String, modelId: String, baseUrl: String, apiKey: String) -> Unit,
    onDismiss: () -> Unit
) {
    var editingSpec by remember { mutableStateOf<ProviderSpec?>(null) }
    var showCustomForm by remember { mutableStateOf(false) }
    var customInitialProvider by remember { mutableStateOf("CUSTOM") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp).size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "Kết nối dịch vụ AI",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Thêm khóa API để kết nối Gemini, OpenAI, Claude hoặc các dịch vụ tương thích. Khóa được lưu trên thiết bị này.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (editingSpec != null) {
                val spec = editingSpec!!
                ProviderKeyEditorCard(
                    spec = spec,
                    existingKey = savedKeys[spec.type].orEmpty(),
                    onSave = { newKey ->
                        onSaveProviderKey(spec.type, newKey)
                        editingSpec = null
                    },
                    onClear = {
                        onSaveProviderKey(spec.type, "")
                        editingSpec = null
                    },
                    onCancel = { editingSpec = null }
                )
            } else if (showCustomForm) {
                CustomEndpointCard(
                    initialProvider = customInitialProvider,
                    onAdd = { name, provider, model, baseUrl, key ->
                        onAddCustomGateway(name, provider, model, baseUrl, key)
                        showCustomForm = false
                    },
                    onCancel = { showCustomForm = false }
                )
            } else {
                Text("Dịch vụ có sẵn", style = MaterialTheme.typography.titleMedium)
                ProviderCatalog.providers.filter { it.type != "CUSTOM" && it.type != "LOCAL" }.forEach { spec ->
                val userKey = savedKeys[spec.type].orEmpty()
                val hasSecretKey = SecretsProvider.hasKeyForProvider(spec.type)
                val isConfigured = userKey.isNotBlank() || hasSecretKey

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (isConfigured) 1.2.dp else 1.dp,
                        color = if (isConfigured) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(spec.displayName, style = MaterialTheme.typography.titleSmall)
                                if (isConfigured) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Đã gắn key",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = when {
                                    userKey.isNotBlank() -> "Key: ${maskKey(userKey)} • Model: ${spec.defaultModel}"
                                    hasSecretKey -> "Đã kết nối • Model: ${spec.defaultModel}"
                                    else -> "Chưa kết nối • Model: ${spec.defaultModel}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        OutlinedButton(
                            onClick = {
                                showCustomForm = false
                                editingSpec = spec
                            },
                            modifier = Modifier.testTag("configure_key_${spec.type.lowercase()}")
                        ) {
                            Text(if (isConfigured) "Chỉnh sửa" else "Kết nối")
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            customInitialProvider = "CUSTOM"
                            showCustomForm = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("add_custom_api_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Dịch vụ khác")
                    }
                    OutlinedButton(
                        onClick = {
                            customInitialProvider = "LOCAL"
                            showCustomForm = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("add_local_api_button")
                    ) {
                        Text("AI cục bộ")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderKeyEditorCard(
    spec: ProviderSpec,
    existingKey: String,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit
) {
    var keyInput by remember(spec.type) { mutableStateOf(existingKey) }
    var visible by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Gắn API Key: ${spec.displayName}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text("API Key (${spec.keyHint})") },
                singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (visible) "Ẩn key" else "Hiện key"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("api_key_input_field")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (existingKey.isNotBlank()) {
                    TextButton(onClick = onClear) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Xóa key", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    TextButton(onClick = onCancel) { Text("Hủy") }
                }

                Button(
                    onClick = { onSave(keyInput) },
                    enabled = keyInput.isNotBlank(),
                    modifier = Modifier.testTag("save_api_key_button")
                ) {
                    Text("Lưu & Bật cổng")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomEndpointCard(
    initialProvider: String,
    onAdd: (name: String, provider: String, model: String, baseUrl: String, apiKey: String) -> Unit,
    onCancel: () -> Unit
) {
    var provider by remember(initialProvider) { mutableStateOf(initialProvider) }
    var name by remember(initialProvider) {
        mutableStateOf(if (initialProvider == "LOCAL") "AI cục bộ" else "Custom AI")
    }
    var baseUrl by remember(initialProvider) {
        mutableStateOf(ProviderCatalog.specFor(initialProvider).defaultBaseUrl)
    }
    var modelId by remember(initialProvider) {
        mutableStateOf(ProviderCatalog.specFor(initialProvider).defaultModel)
    }
    var apiKey by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Thêm dịch vụ AI tùy chỉnh", style = MaterialTheme.typography.titleMedium)
            if (provider == "LOCAL") {
                Text(
                    "Địa chỉ này chỉ dùng được khi máy chủ AI tương thích OpenAI đang chạy. Form này không tự khởi động model.\n\n" +
                        "• Server trên cùng điện thoại: dùng 127.0.0.1 và đúng cổng của server.\n" +
                        "• Server trên máy tính khi chạy app trong Android Emulator: thường dùng 10.0.2.2 thay cho 127.0.0.1.\n" +
                        "• Google AI Edge Gallery bản thông thường chưa cung cấp endpoint chat OpenAI-compatible ổn định; cần một server/API riêng.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("GOOGLE", "OPENAI", "CLAUDE", "LOCAL", "CUSTOM").forEach { p ->
                    FilterChip(
                        selected = provider == p,
                        onClick = {
                            provider = p
                            val spec = ProviderCatalog.specFor(p)
                            name = if (p == "CUSTOM") "Custom AI" else "${spec.displayName} (Phụ)"
                            baseUrl = spec.defaultBaseUrl
                            modelId = spec.defaultModel
                        },
                        label = { Text(p, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên hiển thị") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Địa chỉ API") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text(if (provider == "LOCAL") "API key (nếu máy chủ yêu cầu)" else "API Key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onCancel) { Text("Hủy") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (name.isNotBlank() && modelId.isNotBlank() && (provider == "LOCAL" || apiKey.isNotBlank())) {
                            onAdd(name.trim(), provider, modelId.trim(), baseUrl.trim(), apiKey.trim())
                        }
                    },
                    enabled = name.isNotBlank() && modelId.isNotBlank() && (provider == "LOCAL" || apiKey.isNotBlank())
                ) {
                    Text("Thêm & Bật")
                }
            }
        }
    }
}

private fun maskKey(raw: String): String {
    val t = raw.trim()
    if (t.length <= 8) return "••••••"
    return "${t.take(4)}••••${t.takeLast(4)}"
}
