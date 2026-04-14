package com.translator.wechat.ui.main

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.translator.wechat.data.TranslationRepository
import com.translator.wechat.data.db.ConversationEntity
import com.translator.wechat.data.db.TranslationEntity
import com.translator.wechat.service.FloatingWindowService
import com.translator.wechat.ui.theme.ChineseRed
import com.translator.wechat.ui.theme.RussianBlue
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen() {
    val repository = remember { TranslationRepository() }
    val scope = rememberCoroutineScope()
    var selectedConversationId by remember { mutableStateOf<Long?>(null) }
    var showNewDialog by remember { mutableStateOf(false) }

    if (selectedConversationId != null) {
        ConversationDetailScreen(
            conversationId = selectedConversationId!!,
            repository = repository,
            onBack = { selectedConversationId = null }
        )
    } else {
        ConversationListScreen(
            repository = repository,
            onSelectConversation = { selectedConversationId = it },
            onNewConversation = { showNewDialog = true }
        )
    }

    if (showNewDialog) {
        NewConversationDialog(
            onDismiss = { showNewDialog = false },
            onCreate = { title ->
                scope.launch {
                    val id = repository.createConversation(title)
                    selectedConversationId = id
                }
                showNewDialog = false
            }
        )
    }
}

@Composable
private fun ConversationListScreen(
    repository: TranslationRepository,
    onSelectConversation: (Long) -> Unit,
    onNewConversation: () -> Unit
) {
    val conversations by repository.getAllConversations().collectAsState(initial = emptyList())
    val allTranslations by repository.getAllTranslations().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val dateFormat = remember { SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()) }
    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Text(
                text = "对话记录",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (conversations.isEmpty() && allTranslations.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无记录\n点击右下角 + 新建对话",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        fontSize = 16.sp
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(conversations, key = { it.id }) { conv ->
                        ConversationCard(
                            conversation = conv,
                            dateFormat = dateFormat,
                            onClick = { onSelectConversation(conv.id) },
                            onDelete = { scope.launch { repository.deleteConversation(conv.id) } },
                            onBind = { bindConversationToService(context, conv.id, conv.title) }
                        )
                    }
                    val standaloneItems = allTranslations.filter { it.conversationId == 0L }
                    if (standaloneItems.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "独立翻译（无上下文）",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                        items(standaloneItems.take(20), key = { it.id }) { item ->
                            MessageItem(item = item, repository = repository, scope = scope)
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onNewConversation,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            containerColor = MaterialTheme.colorScheme.primary
        ) {
            Icon(Icons.Default.Add, contentDescription = "新建对话")
        }
    }
}

@Composable
private fun ConversationCard(
    conversation: ConversationEntity,
    dateFormat: SimpleDateFormat,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onBind: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = conversation.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = dateFormat.format(Date(conversation.updatedAt)),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )
            }
            IconButton(onClick = onBind, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Link, "关联到悬浮窗", Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Delete, "删除", Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            }
        }
    }
}

private fun bindConversationToService(context: Context, id: Long, title: String) {
    if (!FloatingWindowService.isRunning) return
    val intent = Intent(context, FloatingWindowService::class.java).apply {
        action = FloatingWindowService.ACTION_SET_CONVERSATION
        putExtra(FloatingWindowService.EXTRA_CONVERSATION_ID, id)
        putExtra(FloatingWindowService.EXTRA_CONVERSATION_TITLE, title)
    }
    context.startService(intent)
}

@Composable
private fun ConversationDetailScreen(
    conversationId: Long,
    repository: TranslationRepository,
    onBack: () -> Unit
) {
    val messages by repository.getConversationMessages(conversationId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val dateFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回")
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "对话详情",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "（${messages.size} 条）",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (messages.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无消息", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(messages, key = { it.id }) { msg ->
                    val langColor = if (msg.sourceLanguage == "ru") RussianBlue else ChineseRed
                    val langLabel = if (msg.sourceLanguage == "ru") "俄→中" else "中→俄"
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(langLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = langColor)
                                Text(dateFormat.format(Date(msg.timestamp)), fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(msg.sourceText, fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(msg.translatedText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                IconButton(onClick = {
                                    clipboardManager.setText(AnnotatedString(msg.translatedText))
                                }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.ContentCopy, "复制", Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = {
                                    scope.launch { repository.delete(msg.id) }
                                }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Delete, "删除", Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageItem(
    item: TranslationEntity,
    repository: TranslationRepository,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val clipboardManager = LocalClipboardManager.current
    val langColor = if (item.sourceLanguage == "ru") RussianBlue else ChineseRed
    val langLabel = if (item.sourceLanguage == "ru") "俄→中" else "中→俄"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(langLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = langColor)
            Spacer(modifier = Modifier.height(4.dp))
            Text(item.sourceText, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(2.dp))
            Text(item.translatedText, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = {
                    clipboardManager.setText(AnnotatedString(item.translatedText))
                }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ContentCopy, "复制", Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = {
                    scope.launch { repository.toggleFavorite(item.id, !item.isFavorite) }
                }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        if (item.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        "收藏", Modifier.size(14.dp),
                        tint = if (item.isFavorite) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    )
                }
                IconButton(onClick = {
                    scope.launch { repository.delete(item.id) }
                }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Delete, "删除", Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun NewConversationDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建对话") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("对话名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(title.ifBlank { "新对话" }) },
            ) { Text("创建") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
