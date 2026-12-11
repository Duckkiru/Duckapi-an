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
                        text = "Gắn API Key (Không cần đăng nhập)",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Dán key Google Gemini, OpenAI, Claude, DeepSeek, Groq, OpenRouter hoặc Custom API. Lưu cục bộ trên thiết bị.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            editingSpec?.let { spec ->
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
            }

            if (showCustomForm) {
                CustomEndpointCard(
                    onAdd = { name, provider, model, baseUrl, key ->
                        onAddCustomGateway(name, provider, model, baseUrl, key)
                        showCustomForm = false
                    },
                    onCancel = { showCustomForm = false }
                )
            }

            ProviderCatalog.providers.filter { it.type != "CUSTOM" }.forEach { spec ->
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
                                    hasSecretKey -> "Đang dùng Secrets Key • Model: ${spec.defaultModel}"
                                    else -> "Chưa gắn key (đang tắt) • ${spec.defaultModel}"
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
                            Text(if (isConfigured) "Sửa key" else "Gắn key")
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Button(
                onClick = {
                    editingSpec = null
                    showCustomForm = !showCustomForm
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_custom_api_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Thêm cổng Custom (Base URL / Key phụ)")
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
    onAdd: (name: String, provider: String, model: String, baseUrl: String, apiKey: String) -> Unit,
    onCancel: () -> Unit
) {
    var provider by remember { mutableStateOf("CUSTOM") }
    var name by remember { mutableStateOf("Custom AI") }
    var baseUrl by remember { mutableStateOf("https://api.together.xyz/v1/chat/completions") }
    var modelId by remember { mutableStateOf("meta-llama/Llama-3.3-70B-Instruct-Turbo") }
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
            Text("Thêm cổng API mới / Key phụ", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("GOOGLE", "OPENAI", "CLAUDE", "CUSTOM").forEach { p ->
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
            OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Base URL / Endpoint") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key") },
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
                        if (name.isNotBlank() && modelId.isNotBlank() && apiKey.isNotBlank()) {
                            onAdd(name.trim(), provider, modelId.trim(), baseUrl.trim(), apiKey.trim())
                        }
                    },
                    enabled = name.isNotBlank() && modelId.isNotBlank() && apiKey.isNotBlank()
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
