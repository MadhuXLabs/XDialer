package com.madhu.xdialer

import android.Manifest
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ContactItem(val name: String, val number: String)
data class CallItem(val name: String, val number: String, val type: Int, val date: Long, val duration: Long)
data class DetailTarget(
    val name: String,
    val number: String,
    val subtitle: String? = null
)

private enum class AppTab(val label: String, val icon: ImageVector) {
    Recents("Recents", Icons.Default.History),
    Contacts("Contacts", Icons.Default.Contacts),
    Keypad("Keypad", Icons.Default.Dialpad),
    Favorites("Favorites", Icons.Default.Star)
}

private enum class CallFilter(val label: String) {
    All("All"),
    Missed("Missed"),
    Incoming("Incoming"),
    Outgoing("Outgoing"),
    Unknown("Unknown"),
    Blocked("Blocked")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { XDialerApp() }
    }
}

private enum class AppTheme(val label: String, val primary: Color, val secondary: Color) {
    Sunset("Sunset Pink", Color(0xFFFF4FA3), Color(0xFF72A7FF)),
    Neon("Neon Purple", Color(0xFFA855F7), Color(0xFF22D3EE)),
    Emerald("Ocean Emerald", Color(0xFF10B981), Color(0xFF38BDF8)),
    Amber("Amber Glow", Color(0xFFF59E0B), Color(0xFFFB7185))
}

private val Bg = Color(0xFF080A12)
private val Glass = Color(0x22FFFFFF)
private val GlassStrong = Color(0xFF151929)
private var Pink by mutableStateOf(Color(0xFFFF4FA3))
private var Blue by mutableStateOf(Color(0xFF72A7FF))
private val Green = Color(0xFF7CE7B2)
private val WhatsAppGreen = Color(0xFF25D366)
private val Muted = Color(0xFF9AA3B8)

private const val PREFS_NAME = "xdialer_prefs"
private const val KEY_FAVORITES = "favorite_numbers"
private const val KEY_BLOCKED = "blocked_numbers"
private const val KEY_NOTE_PREFIX = "note_"
private const val KEY_THEME = "app_theme"
private const val KEY_SIM_SLOT = "preferred_sim_slot"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XDialerApp() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(AppTab.Recents) }
    var query by remember { mutableStateOf("") }
    var callFilter by remember { mutableStateOf(CallFilter.All) }
    var dialNumber by remember { mutableStateOf("") }
    var contacts by remember { mutableStateOf(emptyList<ContactItem>()) }
    var calls by remember { mutableStateOf(emptyList<CallItem>()) }
    var favorites by remember { mutableStateOf(loadFavorites(context)) }
    var blocked by remember { mutableStateOf(loadBlocked(context)) }
    var notes by remember { mutableStateOf(loadNotes(context)) }
    var currentTheme by remember { mutableStateOf(loadTheme(context)) }
    var preferredSimSlot by remember { mutableStateOf(loadPreferredSim(context)) }
    var showSettings by remember { mutableStateOf(false) }
    var hasContactsPermission by remember { mutableStateOf(false) }
    var hasCallPermission by remember { mutableStateOf(false) }
    var selectedDetail by remember { mutableStateOf<DetailTarget?>(null) }

    LaunchedEffect(currentTheme) {
        Pink = currentTheme.primary
        Blue = currentTheme.secondary
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = buildBackupJson(favorites, blocked, notes, currentTheme, preferredSimSlot)
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                Toast.makeText(context, "Backup exported", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Empty file")
                val restored = parseBackupJson(raw)
                favorites = restored.favorites
                blocked = restored.blocked
                notes = restored.notes
                currentTheme = restored.theme
                preferredSimSlot = restored.simSlot
                saveFavorites(context, favorites)
                saveBlocked(context, blocked)
                replaceAllNotes(context, notes)
                saveTheme(context, currentTheme)
                savePreferredSim(context, preferredSimSlot)
                Toast.makeText(context, "Backup restored", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Invalid backup file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun toggleFavorite(number: String) {
        val clean = number.trim()
        val updated = favorites.toMutableSet().apply {
            if (contains(clean)) remove(clean) else add(clean)
        }
        favorites = updated
        saveFavorites(context, updated)
    }

    fun toggleBlocked(number: String) {
        val clean = number.trim()
        val updated = blocked.toMutableSet().apply {
            if (contains(clean)) remove(clean) else add(clean)
        }
        blocked = updated
        saveBlocked(context, updated)
        val msg = if (updated.contains(clean)) "Blocked $clean" else "Unblocked $clean"
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun updateNote(number: String, noteText: String) {
        val clean = number.trim()
        val trimmed = noteText.trim()
        val updated = notes.toMutableMap().apply {
            if (trimmed.isEmpty()) remove(clean) else put(clean, trimmed)
        }
        notes = updated
        saveNote(context, clean, trimmed)
        Toast.makeText(context, if (trimmed.isEmpty()) "Note removed" else "Note saved", Toast.LENGTH_SHORT).show()
    }

    fun refreshData() {
        hasContactsPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        hasCallPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        if (hasContactsPermission) contacts = loadContacts(context)
        if (hasCallPermission) calls = loadCalls(context)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshData() }

    LaunchedEffect(Unit) { refreshData() }

    val savedNumbers = remember(contacts) { contacts.map { it.number.trim() }.toSet() }

    val filteredContacts = remember(contacts, query) {
        contacts.filter {
            it.name.contains(query, true) || it.number.contains(query)
        }
    }

    val filteredCalls = remember(calls, query, callFilter, savedNumbers, blocked) {
        calls.filter { item ->
            val num = item.number.trim()
            val matchesQuery = item.name.contains(query, true) || item.number.contains(query)
            val isUnknown = !savedNumbers.contains(num) && (item.name == item.number || item.name.isBlank())
            val isBlocked = blocked.contains(num)
            val matchesFilter = when (callFilter) {
                CallFilter.All -> true
                CallFilter.Missed -> item.type == CallLog.Calls.MISSED_TYPE || item.type == CallLog.Calls.REJECTED_TYPE
                CallFilter.Incoming -> item.type == CallLog.Calls.INCOMING_TYPE
                CallFilter.Outgoing -> item.type == CallLog.Calls.OUTGOING_TYPE
                CallFilter.Unknown -> isUnknown
                CallFilter.Blocked -> isBlocked
            }
            matchesQuery && matchesFilter
        }
    }

    val favoriteContacts = remember(contacts, calls, favorites, query) {
        val contactMap = contacts.associateBy { it.number.trim() }
        val callMap = calls.associateBy { it.number.trim() }
        favorites.map { num ->
            val name = contactMap[num]?.name ?: callMap[num]?.name ?: num
            ContactItem(name, num)
        }.filter {
            it.name.contains(query, true) || it.number.contains(query)
        }.sortedBy { it.name.lowercase(Locale.getDefault()) }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        // Soft ambient glows behind translucent surfaces.
        Box(
            Modifier.size(260.dp).offset(x = (-90).dp, y = 90.dp)
                .blur(70.dp).background(Pink.copy(alpha = .23f), CircleShape)
        )
        Box(
            Modifier.size(260.dp).align(Alignment.BottomEnd).offset(x = 90.dp, y = 40.dp)
                .blur(75.dp).background(Blue.copy(alpha = .22f), CircleShape)
        )

        Column(
            Modifier.fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("X dailer", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("Your calls, beautifully simple", color = Muted, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = Glass,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, Color.White.copy(.12f))
                    ) {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Palette, contentDescription = "Themes & Settings", tint = Pink)
                        }
                    }
                    Surface(
                        color = Glass,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, Color.White.copy(.12f))
                    ) {
                        IconButton(onClick = { refreshData() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                        }
                    }
                }
            }

            if (tab != AppTab.Keypad) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search name or number", color = Muted) },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = Muted)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Pink.copy(.65f),
                        unfocusedBorderColor = Color.White.copy(.13f),
                        cursorColor = Pink,
                        focusedContainerColor = Glass,
                        unfocusedContainerColor = Glass
                    )
                )
                Spacer(Modifier.height(12.dp))
            }

            Box(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tab"
                ) { selected ->
                    when (selected) {
                        AppTab.Recents -> CallHistoryScreen(
                            items = filteredCalls,
                            allowed = hasCallPermission,
                            activeFilter = callFilter,
                            savedNumbers = savedNumbers,
                            blocked = blocked,
                            notes = notes,
                            onFilterChange = { callFilter = it },
                            request = {
                                permissionLauncher.launch(
                                    arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS)
                                )
                            },
                            onCall = { dial(context, it, preferredSimSlot) },
                            onSelect = { item ->
                                selectedDetail = DetailTarget(
                                    name = item.name,
                                    number = item.number,
                                    subtitle = "${formatDate(item.date)}  ·  ${formatDuration(item.duration)}"
                                )
                            }
                        )
                        AppTab.Contacts -> ContactsScreen(
                            items = filteredContacts,
                            favorites = favorites,
                            allowed = hasContactsPermission,
                            request = {
                                permissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                            },
                            onCall = { dial(context, it, preferredSimSlot) },
                            onSms = { sms(context, it) },
                            onWhatsApp = { whatsApp(context, it) },
                            onToggleFavorite = { toggleFavorite(it) },
                            onSelect = { contact ->
                                selectedDetail = DetailTarget(name = contact.name, number = contact.number)
                            }
                        )
                        AppTab.Keypad -> KeypadScreen(
                            number = dialNumber,
                            onNumberChange = { dialNumber = it },
                            onCall = { if (dialNumber.isNotBlank()) dial(context, dialNumber, preferredSimSlot) },
                            onSms = { if (dialNumber.isNotBlank()) sms(context, dialNumber) },
                            onWhatsApp = { if (dialNumber.isNotBlank()) whatsApp(context, dialNumber) }
                        )
                        AppTab.Favorites -> FavoritesScreen(
                            items = favoriteContacts,
                            onCall = { dial(context, it, preferredSimSlot) },
                            onSms = { sms(context, it) },
                            onWhatsApp = { whatsApp(context, it) },
                            onRemoveFavorite = { toggleFavorite(it) },
                            onSelect = { contact ->
                                selectedDetail = DetailTarget(name = contact.name, number = contact.number)
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            FloatingBottomBar(selected = tab) { newTab ->
                tab = newTab
                if (newTab == AppTab.Keypad) query = ""
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    selectedDetail?.let { target ->
        val cleanNum = target.number.trim()
        val isFav = favorites.contains(cleanNum)
        val isBlocked = blocked.contains(cleanNum)
        val currentNote = notes[cleanNum].orEmpty()
        ModalBottomSheet(
            onDismissRequest = { selectedDetail = null },
            containerColor = GlassStrong,
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            DetailSheetContent(
                target = target,
                isFavorite = isFav,
                isBlocked = isBlocked,
                note = currentNote,
                onCall = {
                    dial(context, target.number, preferredSimSlot)
                    selectedDetail = null
                },
                onSms = {
                    sms(context, target.number)
                    selectedDetail = null
                },
                onWhatsApp = {
                    whatsApp(context, target.number)
                    selectedDetail = null
                },
                onCopy = {
                    copyNumber(context, target.number)
                    selectedDetail = null
                },
                onToggleFavorite = {
                    toggleFavorite(target.number)
                },
                onToggleBlocked = {
                    toggleBlocked(target.number)
                },
                onSaveNote = { newNote ->
                    updateNote(target.number, newNote)
                }
            )
        }
    }

    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            containerColor = GlassStrong,
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            SettingsSheetContent(
                currentTheme = currentTheme,
                preferredSimSlot = preferredSimSlot,
                onThemeChange = {
                    currentTheme = it
                    saveTheme(context, it)
                },
                onSimChange = {
                    preferredSimSlot = it
                    savePreferredSim(context, it)
                },
                onExportBackup = {
                    exportLauncher.launch("xdialer-backup.json")
                },
                onImportBackup = {
                    importLauncher.launch(arrayOf("application/json"))
                }
            )
        }
    }
}

@Composable
private fun FloatingBottomBar(selected: AppTab, onSelect: (AppTab) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = Color.White.copy(.09f),
        border = BorderStroke(1.dp, Color.White.copy(.14f)),
        shadowElevation = 8.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            AppTab.entries.forEach { tab ->
                val isSelected = tab == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (isSelected) Color.White.copy(.14f) else Color.Transparent)
                        .clickable { onSelect(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        tab.icon,
                        contentDescription = tab.label,
                        tint = if (isSelected) Pink else Muted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tab.label,
                        color = if (isSelected) Color.White else Muted,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CallHistoryScreen(
    items: List<CallItem>,
    allowed: Boolean,
    activeFilter: CallFilter,
    savedNumbers: Set<String>,
    blocked: Set<String>,
    notes: Map<String, String>,
    onFilterChange: (CallFilter) -> Unit,
    request: () -> Unit,
    onCall: (String) -> Unit,
    onSelect: (CallItem) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CallFilter.entries.forEach { filter ->
                val selected = filter == activeFilter
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) Pink else Color.White.copy(.08f),
                    border = BorderStroke(1.dp, if (selected) Pink else Color.White.copy(.12f)),
                    modifier = Modifier.clickable { onFilterChange(filter) }
                ) {
                    Text(
                        filter.label,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Recent activity", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${items.size} calls", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        if (!allowed) {
            PermissionCard(
                "Call history permission",
                "Allow access to show your recent incoming, outgoing and missed calls.",
                "Allow access",
                request
            )
        } else if (items.isEmpty()) {
            EmptyCard("No recent calls", "Matching call history will appear here.")
        } else {
            val grouped = remember(items) {
                items.groupBy { dateGroupLabel(it.date) }
            }
            val groupOrder = listOf("Today", "Yesterday", "Earlier")
            LazyColumn(
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                item(key = "stats_card") {
                    CallStatsCard(items, savedNumbers, blocked)
                }
                groupOrder.forEach { label ->
                    val groupItems = grouped[label].orEmpty()
                    if (groupItems.isNotEmpty()) {
                        item(key = "header_$label") {
                            Text(
                                label,
                                color = Muted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                            )
                        }
                        items(groupItems) { item ->
                            val num = item.number.trim()
                            val isUnknown = !savedNumbers.contains(num) && (item.name == item.number || item.name.isBlank())
                            val isBlocked = blocked.contains(num)
                            CallRow(
                                item = item,
                                isUnknown = isUnknown,
                                isBlocked = isBlocked,
                                note = notes[num],
                                onCall = { onCall(item.number) },
                                onClick = { onSelect(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallStatsCard(
    items: List<CallItem>,
    savedNumbers: Set<String>,
    blocked: Set<String>
) {
    val weekAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
    val recent = items.filter { it.date >= weekAgo }
    val today = items.filter { dateGroupLabel(it.date) == "Today" }
    val incoming = recent.count { it.type == CallLog.Calls.INCOMING_TYPE }
    val outgoing = recent.count { it.type == CallLog.Calls.OUTGOING_TYPE }
    val missed = recent.count { it.type == CallLog.Calls.MISSED_TYPE || it.type == CallLog.Calls.REJECTED_TYPE }
    val unknown = recent.count { item ->
        val num = item.number.trim()
        !savedNumbers.contains(num) && (item.name == item.number || item.name.isBlank())
    }
    val blockedCount = recent.count { blocked.contains(it.number.trim()) }
    val totalSec = recent.sumOf { it.duration }

    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("This week stats", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${today.size} today · ${formatDuration(totalSec)}", color = Muted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill("Incoming", incoming.toString(), Blue, Modifier.weight(1f))
            StatPill("Outgoing", outgoing.toString(), Green, Modifier.weight(1f))
            StatPill("Missed", missed.toString(), Pink, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill("Unknown", unknown.toString(), Color(0xFFFFC857), Modifier.weight(1f))
            StatPill("Blocked", blockedCount.toString(), Color(0xFFFF6B81), Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(.12f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun SettingsSheetContent(
    currentTheme: AppTheme,
    preferredSimSlot: Int,
    onThemeChange: (AppTheme) -> Unit,
    onSimChange: (Int) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Themes & Settings", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)

        Text("Accent Theme", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTheme.entries.forEach { theme ->
                val selected = theme == currentTheme
                Surface(
                    modifier = Modifier.weight(1f).clickable { onThemeChange(theme) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) theme.primary.copy(.25f) else Color.White.copy(.06f),
                    border = BorderStroke(1.dp, if (selected) theme.primary else Color.White.copy(.12f))
                ) {
                    Column(
                        Modifier.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.size(20.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(theme.primary, theme.secondary)))
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            theme.label.substringBefore(" "),
                            color = Color.White,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Text("Preferred SIM for Calling", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(-1 to "Default", 0 to "SIM 1", 1 to "SIM 2").forEach { (slot, label) ->
                val selected = slot == preferredSimSlot
                Surface(
                    modifier = Modifier.weight(1f).clickable { onSimChange(slot) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) Blue.copy(.25f) else Color.White.copy(.06f),
                    border = BorderStroke(1.dp, if (selected) Blue else Color.White.copy(.12f))
                ) {
                    Row(
                        Modifier.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.SimCard, contentDescription = null, tint = if (selected) Blue else Muted, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(label, color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }

        Text("Backup & Restore", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onExportBackup,
                colors = ButtonDefaults.buttonColors(containerColor = Pink),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Upload, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export JSON", color = Color.White, fontSize = 12.sp)
            }
            Button(
                onClick = onImportBackup,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(.14f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import JSON", color = Color.White, fontSize = 12.sp)
            }
        }

        val ctx = LocalContext.current
        Button(
            onClick = { requestDefaultDialer(ctx) },
            colors = ButtonDefaults.buttonColors(containerColor = Blue.copy(.85f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.PhoneInTalk, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Set as Default Dialer App", color = Color.White, fontSize = 13.sp)
        }

        GlassCard(
            Modifier.fillMaxWidth().clickable { openInstagram(ctx, "____madhu_patel____") }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, contentDescription = null, tint = Pink, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("About Developer", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("Madhu Patel · X dailer v1.0", color = Muted, fontSize = 11.sp)
                    Text("Instagram: @____madhu_patel____", color = Pink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ContactsScreen(
    items: List<ContactItem>,
    favorites: Set<String>,
    allowed: Boolean,
    request: () -> Unit,
    onCall: (String) -> Unit,
    onSms: (String) -> Unit,
    onWhatsApp: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSelect: (ContactItem) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Your contacts", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${items.size} people", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        if (!allowed) {
            PermissionCard(
                "Contacts permission",
                "Allow access to browse and search contacts saved on this device.",
                "Allow access",
                request
            )
        } else if (items.isEmpty()) {
            EmptyCard("No contacts found", "Contacts saved on your phone will appear here.")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(items) { contact ->
                    ContactRow(
                        item = contact,
                        isFavorite = favorites.contains(contact.number.trim()),
                        onCall = { onCall(contact.number) },
                        onSms = { onSms(contact.number) },
                        onWhatsApp = { onWhatsApp(contact.number) },
                        onToggleFavorite = { onToggleFavorite(contact.number) },
                        onClick = { onSelect(contact) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoritesScreen(
    items: List<ContactItem>,
    onCall: (String) -> Unit,
    onSms: (String) -> Unit,
    onWhatsApp: (String) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onSelect: (ContactItem) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Speed dial & favorites", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${items.size} starred", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        if (items.isEmpty()) {
            EmptyCard("No favorites yet", "Tap the star icon on any contact or call detail sheet to add it here.")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(items) { contact ->
                    ContactRow(
                        item = contact,
                        isFavorite = true,
                        onCall = { onCall(contact.number) },
                        onSms = { onSms(contact.number) },
                        onWhatsApp = { onWhatsApp(contact.number) },
                        onToggleFavorite = { onRemoveFavorite(contact.number) },
                        onClick = { onSelect(contact) }
                    )
                }
            }
        }
    }
}

@Composable
private fun KeypadScreen(
    number: String,
    onNumberChange: (String) -> Unit,
    onCall: () -> Unit,
    onSms: () -> Unit,
    onWhatsApp: () -> Unit
) {
    val keys = listOf(
        "1" to "", "2" to "ABC", "3" to "DEF",
        "4" to "GHI", "5" to "JKL", "6" to "MNO",
        "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
        "*" to "", "0" to "+", "#" to ""
    )
    Column(
        Modifier.fillMaxSize().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (number.isEmpty()) "Enter number" else number,
                    color = if (number.isEmpty()) Muted else Color.White,
                    fontSize = if (number.length > 12) 22.sp else 28.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                if (number.isNotEmpty()) {
                    IconButton(onClick = { onNumberChange(number.dropLast(1)) }) {
                        Icon(Icons.Default.Backspace, contentDescription = "Backspace", tint = Muted)
                    }
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
        ) {
            items(keys) { (digit, letters) ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.White.copy(.085f),
                    border = BorderStroke(1.dp, Color.White.copy(.12f)),
                    modifier = Modifier
                        .height(68.dp)
                        .clickable { onNumberChange(number + digit) }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(digit, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                        if (letters.isNotEmpty()) {
                            Text(letters, color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                        }
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundActionButton(Icons.Default.Sms, "SMS", Blue, onSms)
            Surface(
                shape = CircleShape,
                color = Green,
                shadowElevation = 6.dp,
                modifier = Modifier.size(66.dp).clickable(onClick = onCall)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Call, contentDescription = "Call", tint = Color(0xFF062116), modifier = Modifier.size(30.dp))
                }
            }
            RoundActionButton(Icons.Default.Chat, "WhatsApp", WhatsAppGreen, onWhatsApp)
        }
    }
}

@Composable
private fun DetailSheetContent(
    target: DetailTarget,
    isFavorite: Boolean,
    isBlocked: Boolean,
    note: String,
    onCall: () -> Unit,
    onSms: () -> Unit,
    onWhatsApp: () -> Unit,
    onCopy: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleBlocked: () -> Unit,
    onSaveNote: (String) -> Unit
) {
    var draftNote by remember(target.number, note) { mutableStateOf(note) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Avatar(target.name, size = 64)
        Spacer(Modifier.height(12.dp))
        Text(target.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(target.number, color = Muted, fontSize = 14.sp)
        target.subtitle?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = Muted.copy(.85f), fontSize = 12.sp)
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            SheetAction(Icons.Default.Call, "Call", Green, onCall)
            SheetAction(Icons.Default.Sms, "SMS", Blue, onSms)
            SheetAction(Icons.Default.Chat, "WhatsApp", WhatsAppGreen, onWhatsApp)
            SheetAction(Icons.Default.ContentCopy, "Copy", Color.White, onCopy)
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = draftNote,
            onValueChange = { draftNote = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Call note", color = Muted) },
            placeholder = { Text("Add a note for this number", color = Muted.copy(.7f)) },
            leadingIcon = { Icon(Icons.Default.EditNote, contentDescription = null, tint = Blue) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Blue.copy(.75f),
                unfocusedBorderColor = Color.White.copy(.14f),
                cursorColor = Blue,
                focusedContainerColor = Color.White.copy(.06f),
                unfocusedContainerColor = Color.White.copy(.06f)
            )
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onSaveNote(draftNote) },
            colors = ButtonDefaults.buttonColors(containerColor = Blue.copy(.85f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.EditNote, contentDescription = null, tint = Color.White)
            Spacer(Modifier.width(6.dp))
            Text(if (note.isEmpty()) "Save Note" else "Update Note", color = Color.White)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onToggleFavorite,
                colors = ButtonDefaults.buttonColors(containerColor = if (isFavorite) Color.White.copy(.14f) else Pink),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = null,
                    tint = if (isFavorite) Pink else Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isFavorite) "Unstar" else "Favorite", color = Color.White, fontSize = 13.sp)
            }
            Button(
                onClick = onToggleBlocked,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isBlocked) Green.copy(.2f) else Color(0xFFFF4D6D).copy(.25f)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    Icons.Default.Block,
                    contentDescription = null,
                    tint = if (isBlocked) Green else Color(0xFFFF6B81),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isBlocked) "Unblock" else "Block",
                    color = if (isBlocked) Green else Color(0xFFFF6B81),
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick).padding(8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = Color.White.copy(.09f),
            border = BorderStroke(1.dp, Color.White.copy(.12f)),
            modifier = Modifier.size(50.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun RoundActionButton(icon: ImageVector, desc: String, tint: Color, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = Color.White.copy(.09f),
        border = BorderStroke(1.dp, Color.White.copy(.14f)),
        modifier = Modifier.size(52.dp).clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun PermissionCard(title: String, body: String, action: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = Pink), shape = RoundedCornerShape(14.dp)) {
            Text(action, color = Color.White)
        }
    }
}

@Composable
private fun EmptyCard(title: String, body: String) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(5.dp))
        Text(body, color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun CallRow(
    item: CallItem,
    isUnknown: Boolean,
    isBlocked: Boolean,
    note: String?,
    onCall: () -> Unit,
    onClick: () -> Unit
) {
    val (label, icon, tint) = when (item.type) {
        CallLog.Calls.INCOMING_TYPE -> Triple("Incoming", Icons.AutoMirrored.Filled.CallReceived, Blue)
        CallLog.Calls.OUTGOING_TYPE -> Triple("Outgoing", Icons.AutoMirrored.Filled.CallMade, Green)
        CallLog.Calls.MISSED_TYPE -> Triple("Missed", Icons.AutoMirrored.Filled.CallMissed, Pink)
        CallLog.Calls.REJECTED_TYPE -> Triple("Rejected", Icons.AutoMirrored.Filled.CallMissed, Pink)
        else -> Triple("Call", Icons.Default.Call, Muted)
    }
    GlassCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(item.name)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        item.name,
                        color = if (isBlocked) Color(0xFFFF6B81) else if (item.type == CallLog.Calls.MISSED_TYPE) Pink else Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isBlocked) {
                        SmallBadge("Blocked", Color(0xFFFF6B81))
                    } else if (isUnknown) {
                        SmallBadge("Unknown", Blue)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("$label  ·  ${item.number}", color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("${formatDate(item.date)}  ·  ${formatDuration(item.duration)}", color = Muted.copy(.8f), fontSize = 10.sp)
                if (!note.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.EditNote, contentDescription = "Note", tint = Blue, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(note, color = Blue.copy(.9f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            IconButton(onClick = onCall) {
                Icon(Icons.Default.Call, contentDescription = "Call", tint = Green)
            }
        }
    }
}

@Composable
private fun SmallBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(.18f),
        border = BorderStroke(1.dp, color.copy(.35f))
    ) {
        Text(
            text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ContactRow(
    item: ContactItem,
    isFavorite: Boolean,
    onCall: () -> Unit,
    onSms: () -> Unit,
    onWhatsApp: () -> Unit,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit
) {
    GlassCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(item.name)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(item.number, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) Pink else Muted,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = onWhatsApp, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Chat, contentDescription = "WhatsApp", tint = WhatsAppGreen, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onSms, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Sms, contentDescription = "Message", tint = Blue, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onCall, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Call, contentDescription = "Call", tint = Green, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun Avatar(name: String, size: Int = 42) {
    val letter = name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .background(Brush.linearGradient(listOf(Pink.copy(.85f), Blue.copy(.85f)))),
        contentAlignment = Alignment.Center
    ) {
        Text(letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size * 0.4).sp)
    }
}

@Composable
private fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = Color.White.copy(.075f),
        border = BorderStroke(1.dp, Color.White.copy(.12f)),
        shadowElevation = 5.dp
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), content = content)
    }
}

private fun loadContacts(context: Context): List<ContactItem> {
    val result = mutableListOf<ContactItem>()
    val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
    val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER
    )
    context.contentResolver.query(
        uri, projection, null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
    )?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
        val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
        while (cursor.moveToNext()) {
            val name = cursor.getString(nameIndex) ?: "Unknown"
            val number = cursor.getString(numberIndex) ?: continue
            result.add(ContactItem(name, number))
        }
    }
    return result.distinctBy { it.number }
}

private fun loadCalls(context: Context): List<CallItem> {
    val result = mutableListOf<CallItem>()
    val projection = arrayOf(
        CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE,
        CallLog.Calls.DATE, CallLog.Calls.DURATION
    )
    context.contentResolver.query(
        CallLog.Calls.CONTENT_URI, projection, null, null, CallLog.Calls.DATE + " DESC"
    )?.use { cursor ->
        while (cursor.moveToNext()) {
            val number = cursor.getString(1) ?: "Unknown number"
            val name = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: number
            result.add(CallItem(name, number, cursor.getInt(2), cursor.getLong(3), cursor.getLong(4)))
        }
    }
    return result
}

private fun loadFavorites(context: Context): Set<String> =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getStringSet(KEY_FAVORITES, emptySet())
        ?.toSet() ?: emptySet()

private fun saveFavorites(context: Context, favorites: Set<String>) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putStringSet(KEY_FAVORITES, favorites)
        .apply()
}

private fun loadBlocked(context: Context): Set<String> =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getStringSet(KEY_BLOCKED, emptySet())
        ?.toSet() ?: emptySet()

private fun saveBlocked(context: Context, blocked: Set<String>) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putStringSet(KEY_BLOCKED, blocked)
        .apply()
}

private fun loadNotes(context: Context): Map<String, String> {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val result = mutableMapOf<String, String>()
    prefs.all.forEach { (key, value) ->
        if (key.startsWith(KEY_NOTE_PREFIX) && value is String && value.isNotBlank()) {
            result[key.removePrefix(KEY_NOTE_PREFIX)] = value
        }
    }
    return result
}

private fun saveNote(context: Context, number: String, note: String) {
    val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
    if (note.isBlank()) {
        editor.remove(KEY_NOTE_PREFIX + number)
    } else {
        editor.putString(KEY_NOTE_PREFIX + number, note)
    }
    editor.apply()
}

private fun replaceAllNotes(context: Context, notes: Map<String, String>) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val editor = prefs.edit()
    prefs.all.keys.filter { it.startsWith(KEY_NOTE_PREFIX) }.forEach { editor.remove(it) }
    notes.forEach { (num, text) -> editor.putString(KEY_NOTE_PREFIX + num, text) }
    editor.apply()
}

private fun loadTheme(context: Context): AppTheme {
    val name = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_THEME, null)
    return AppTheme.entries.firstOrNull { it.name == name } ?: AppTheme.Sunset
}

private fun saveTheme(context: Context, theme: AppTheme) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_THEME, theme.name).apply()
}

private fun loadPreferredSim(context: Context): Int =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt(KEY_SIM_SLOT, -1)

private fun savePreferredSim(context: Context, slot: Int) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putInt(KEY_SIM_SLOT, slot).apply()
}

private data class BackupData(
    val favorites: Set<String>,
    val blocked: Set<String>,
    val notes: Map<String, String>,
    val theme: AppTheme,
    val simSlot: Int
)

private fun buildBackupJson(
    favorites: Set<String>,
    blocked: Set<String>,
    notes: Map<String, String>,
    theme: AppTheme,
    simSlot: Int
): String {
    val root = JSONObject()
    root.put("favorites", JSONArray(favorites.toList()))
    root.put("blocked", JSONArray(blocked.toList()))
    val notesObj = JSONObject()
    notes.forEach { (k, v) -> notesObj.put(k, v) }
    root.put("notes", notesObj)
    root.put("theme", theme.name)
    root.put("simSlot", simSlot)
    return root.toString(2)
}

private fun parseBackupJson(raw: String): BackupData {
    val root = JSONObject(raw)
    val favArr = root.optJSONArray("favorites") ?: JSONArray()
    val favorites = buildSet {
        for (i in 0 until favArr.length()) add(favArr.getString(i))
    }
    val blkArr = root.optJSONArray("blocked") ?: JSONArray()
    val blocked = buildSet {
        for (i in 0 until blkArr.length()) add(blkArr.getString(i))
    }
    val notesObj = root.optJSONObject("notes") ?: JSONObject()
    val notes = buildMap {
        val keys = notesObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            put(k, notesObj.getString(k))
        }
    }
    val themeName = root.optString("theme", AppTheme.Sunset.name)
    val theme = AppTheme.entries.firstOrNull { it.name == themeName } ?: AppTheme.Sunset
    val simSlot = root.optInt("simSlot", -1).coerceIn(-1, 1)
    return BackupData(favorites, blocked, notes, theme, simSlot)
}

private fun dial(context: Context, number: String, preferredSimSlot: Int = -1) {
    // ACTION_DIAL opens the system dialer; this app does not place calls directly.
    runCatching {
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (preferredSimSlot in 0..1) {
            intent.putExtra("com.android.phone.extra.slot", preferredSimSlot)
            intent.putExtra("simSlot", preferredSimSlot)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Unable to open dialer", Toast.LENGTH_SHORT).show()
    }
}

private fun sms(context: Context, number: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        Toast.makeText(context, "Unable to open messages", Toast.LENGTH_SHORT).show()
    }
}

private fun whatsApp(context: Context, number: String) {
    val digits = number.filter { it.isDigit() }
    if (digits.isEmpty()) {
        Toast.makeText(context, "Invalid phone number", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "WhatsApp not available", Toast.LENGTH_SHORT).show()
    }
}

private fun copyNumber(context: Context, number: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Phone Number", number))
    Toast.makeText(context, "Copied: $number", Toast.LENGTH_SHORT).show()
}

private fun dateGroupLabel(time: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = time }
    val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "Today"
        sameYear && dayDiff == 1 -> "Yesterday"
        else -> "Earlier"
    }
}

private fun formatDate(time: Long): String =
    SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(time))

private fun formatDuration(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return if (m > 0) "${m}m ${s}s" else "${s}s"
}

private fun requestDefaultDialer(context: Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                if (roleManager.isRoleHeld(RoleManager.ROLE_DIALER)) {
                    Toast.makeText(context, "X dailer is already your default dialer", Toast.LENGTH_SHORT).show()
                } else {
                    val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            } else {
                Toast.makeText(context, "Default dialer role not available on this device", Toast.LENGTH_SHORT).show()
            }
        } else {
            val intent = Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }.onFailure {
        Toast.makeText(context, "Unable to open default dialer settings", Toast.LENGTH_SHORT).show()
    }
}

private fun openInstagram(context: Context, handle: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/$handle"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Unable to open Instagram", Toast.LENGTH_SHORT).show()
    }
}
