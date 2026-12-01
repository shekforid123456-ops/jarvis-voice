package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.AssistantMemoryEntity
import com.example.data.local.MemoryCategory
import com.example.ui.JarvisUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MemoryFilter {
    ALL, RULES, FACTS, NOTES
}

@Composable
fun MemoryLearningScreen(
    uiState: JarvisUiState,
    onAddMemory: (MemoryCategory, String) -> Unit,
    onForgetMemory: (Long) -> Unit,
    onClearAllMemories: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBn = uiState.preferences.languageCode.startsWith("bn")
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf(MemoryFilter.ALL) }

    val filteredMemories = remember(uiState.memories, selectedFilter) {
        when (selectedFilter) {
            MemoryFilter.ALL -> uiState.memories
            MemoryFilter.RULES -> uiState.memories.filter { it.memoryCategory == MemoryCategory.CORRECTION_RULE }
            MemoryFilter.FACTS -> uiState.memories.filter { it.memoryCategory == MemoryCategory.USER_FACT }
            MemoryFilter.NOTES -> uiState.memories.filter { it.memoryCategory == MemoryCategory.REMINDER_NOTE }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "স্মৃতি ও আত্ম-উন্নয়ন" else "Memory & Learning",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = if (isBn) {
                        "কমপক্ষে ৩ দিনের কথোপকথন ও আপনার দেওয়া নিয়ম জার্ভিস মনে রাখে"
                    } else {
                        "Remembers ≥3 days of chats plus permanent facts & rules"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (uiState.memories.isNotEmpty()) {
                IconButton(
                    onClick = onClearAllMemories,
                    modifier = Modifier.testTag("clear_memories_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = if (isBn) "সব স্মৃতি মুছুন" else "Clear memories",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "সক্রিয় কথোপকথন স্মৃতি: কমপক্ষে ৩ দিন" else "3-Day Active Chat Recall",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (isBn) {
                            "মোট ${uiState.messages.size}টি বার্তা ও ${uiState.memories.size}টি স্থায়ী নিয়ম/তথ্য সংরক্ষিত আছে।"
                        } else {
                            "${uiState.messages.size} chat turns & ${uiState.memories.size} permanent memories stored."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Button(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("add_memory_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isBn) "নতুন নিয়ম, তথ্য বা নোট শেখান" else "Teach Jarvis a Rule or Fact")
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val filters = listOf(
                MemoryFilter.ALL to (if (isBn) "সব (${uiState.memories.size})" else "All (${uiState.memories.size})"),
                MemoryFilter.RULES to (if (isBn) "শেখা নিয়ম" else "Rules"),
                MemoryFilter.FACTS to (if (isBn) "ব্যক্তিগত তথ্য" else "Facts"),
                MemoryFilter.NOTES to (if (isBn) "নোট" else "Notes")
            )
            filters.forEach { (filter, label) ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(label) },
                    modifier = Modifier.testTag("memory_filter_${filter.name.lowercase()}")
                )
            }
        }

        if (filteredMemories.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                        modifier = Modifier.size(52.dp)
                    )
                    Text(
                        text = if (uiState.memories.isEmpty()) {
                            if (isBn) "এখনো কোনো স্থায়ী নিয়ম শেখানো হয়নি" else "No saved rules or facts yet"
                        } else {
                            if (isBn) "এই বিভাগে এখনো কোনো স্মৃতি নেই" else "No memories in this category yet"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (isBn) {
                            "জার্ভিসকে কথায় বলুন যেমন: \"আমার নাম ফরিদ\", \"পরের বার ছোট করে উত্তর দিবে\" — জার্ভিস স্বয়ংক্রিয়ভাবে শিখে এখানে সংরক্ষণ করবে।"
                        } else {
                            "Tell Jarvis things like \"My name is Farid\" or \"Next time reply shorter\" — Jarvis learns automatically and stores them here."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredMemories, key = { it.id }) { mem ->
                    MemoryItemCard(
                        memory = mem,
                        isBn = isBn,
                        onDelete = { onForgetMemory(mem.id) }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddMemoryDialog(
            isBn = isBn,
            onDismiss = { showAddDialog = false },
            onSave = { category, content ->
                onAddMemory(category, content)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun MemoryItemCard(
    memory: AssistantMemoryEntity,
    isBn: Boolean,
    onDelete: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    val (icon, badgeLabel, badgeColor) = when (memory.memoryCategory) {
        MemoryCategory.CORRECTION_RULE -> Triple(
            Icons.Rounded.AutoFixHigh,
            if (isBn) "শেখা নিয়ম" else "LEARNED RULE",
            MaterialTheme.colorScheme.tertiary
        )
        MemoryCategory.USER_FACT -> Triple(
            Icons.Rounded.Person,
            if (isBn) "ব্যক্তিগত তথ্য" else "USER FACT",
            MaterialTheme.colorScheme.primary
        )
        MemoryCategory.REMINDER_NOTE -> Triple(
            Icons.Rounded.NoteAlt,
            if (isBn) "নোট / রিমাইন্ডার" else "NOTE",
            MaterialTheme.colorScheme.secondary
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("memory_card_${memory.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = badgeColor.copy(alpha = 0.18f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = badgeLabel,
                    tint = badgeColor,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor
                )
                Text(
                    text = memory.content,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = dateFmt.format(Date(memory.createdAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = if (isBn) "মুছুন" else "Forget",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AddMemoryDialog(
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSave: (MemoryCategory, String) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(MemoryCategory.CORRECTION_RULE) }
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (isBn) "জার্ভিসকে নতুন কিছু শেখান" else "Teach Jarvis")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedCategory == MemoryCategory.CORRECTION_RULE,
                        onClick = { selectedCategory = MemoryCategory.CORRECTION_RULE },
                        label = { Text(if (isBn) "নিয়ম" else "Rule") }
                    )
                    FilterChip(
                        selected = selectedCategory == MemoryCategory.USER_FACT,
                        onClick = { selectedCategory = MemoryCategory.USER_FACT },
                        label = { Text(if (isBn) "তথ্য" else "Fact") }
                    )
                    FilterChip(
                        selected = selectedCategory == MemoryCategory.REMINDER_NOTE,
                        onClick = { selectedCategory = MemoryCategory.REMINDER_NOTE },
                        label = { Text(if (isBn) "নোট" else "Note") }
                    )
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(
                            if (isBn) "যেমন: আমাকে সবসময় বস বলে ডাকবে" else "e.g., Always keep replies brief"
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (text.isNotBlank()) onSave(selectedCategory, text) },
                enabled = text.isNotBlank()
            ) {
                Text(if (isBn) "সংরক্ষণ করুন" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}
