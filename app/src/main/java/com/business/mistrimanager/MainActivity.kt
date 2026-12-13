package com.business.mistrimanager

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = AppDatabase.getDatabase(this)
        val prefs = getSharedPreferences("mistri_prefs", Context.MODE_PRIVATE)

        setContent {
            MaterialTheme {
                MistriManagerApp(db = db, prefs = prefs)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MistriManagerApp(db: AppDatabase, prefs: SharedPreferences) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workers by db.workerDao().getAllWorkers().collectAsState(initial = emptyList())

    val permissionsToRequest = remember {
        buildList {
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {}

    LaunchedEffect(Unit) {
        permissionLauncher.launch(permissionsToRequest)
    }

    var blueLockedPhone by remember {
        mutableStateOf(prefs.getString("blue_locked_phone", null))
    }

    var activePostCallWorker by remember { mutableStateOf<WorkerEntity?>(null) }
    var pendingCallPhone by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        var wasOffHook = false
        val listener = object : PhoneStateListener() {
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
                    wasOffHook = true
                } else if (state == TelephonyManager.CALL_STATE_IDLE && wasOffHook) {
                    wasOffHook = false
                    pendingCallPhone?.let { dialedPhone ->
                        scope.launch {
                            activePostCallWorker = db.workerDao().getWorkerByPhone(dialedPhone)
                        }
                    }
                }
            }
        }
        @Suppress("DEPRECATION")
        telephonyManager.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
        onDispose {
            @Suppress("DEPRECATION")
            telephonyManager.listen(listener, PhoneStateListener.LISTEN_NONE)
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("ALL") }
    var showBulkPasteDialog by remember { mutableStateOf(false) }
    var showAiConfigDialog by remember { mutableStateOf(false) }

    val filteredWorkers = remember(workers, searchQuery, selectedFilter) {
        workers.filter { w ->
            val matchesSearch = searchQuery.isBlank() ||
                w.phone.contains(searchQuery) ||
                (w.name?.contains(searchQuery, ignoreCase = true) == true) ||
                (w.location?.contains(searchQuery, ignoreCase = true) == true)

            val matchesFilter = when (selectedFilter) {
                "ALL" -> true
                "TEAM_LEADER" -> w.isTeamLeader
                "TODAY_FOLLOWUP" -> {
                    val f = w.followUpMillis ?: 0L
                    f > 0L && android.text.format.DateUtils.isToday(f)
                }
                else -> w.category.name == selectedFilter
            }
            matchesSearch && matchesFilter
        }
    }

    fun initiateCall(worker: WorkerEntity) {
        blueLockedPhone = worker.phone
        prefs.edit().putString("blue_locked_phone", worker.phone).apply()
        pendingCallPhone = worker.phone

        val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${worker.phone}"))
        try {
            context.startActivity(callIntent)
        } catch (e: SecurityException) {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${worker.phone}")))
        }
    }

    Scaffold(
        topBar = {
            Column(modifier = Modifier.background(Color(0xFF0D47A1))) {
                TopAppBar(
                    title = { Text("মিস্ত্রি ও লেবার ম্যানেজার", color = Color.White, fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF0D47A1)),
                    actions = {
                        IconButton(onClick = { showAiConfigDialog = true }) {
                            Icon(Icons.Default.SmartToy, contentDescription = "AI Call Config", tint = Color.White)
                        }
                    }
                )

                val lockedWorker = workers.find { it.phone == blueLockedPhone }
                if (lockedWorker != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1976D2))
                            .clickable { activePostCallWorker = lockedWorker }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PhoneInTalk, contentDescription = null, tint = Color.Cyan)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    "LAST CALLED (BLUE LOCK): ${lockedWorker.name ?: lockedWorker.phone}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    "নোট বা স্ট্যাটাস আপডেট করতে এখানে ট্যাপ করুন",
                                    color = Color(0xFFBBDEFB),
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Icon(Icons.Default.EditNote, contentDescription = null, tint = Color.White)
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showBulkPasteDialog = true },
                containerColor = Color(0xFF0D47A1),
                contentColor = Color.White,
                icon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                text = { Text("বাল্ক নম্বর পেস্ট") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(Color(0xFFF5F7FA))
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                placeholder = { Text("নাম, ফোন নম্বর বা ঠিকানা খুঁজুন...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )

            val filters = listOf(
                "ALL" to "সব (${workers.size})",
                "TEAM_LEADER" to "টিম লিডার (${workers.count { it.isTeamLeader }})",
                "TODAY_FOLLOWUP" to "আজকের ফলো-আপ",
                TradeCategory.RAJ_MISTRI.name to "রাজমিস্ত্রি",
                TradeCategory.ROD_MISTRI.name to "রড মিস্ত্রি",
                TradeCategory.KATH_MISTRI.name to "কাঠমিস্ত্রি",
                TradeCategory.ELECTRICIAN.name to "ইলেকট্রিশিয়ান",
                TradeCategory.PLUMBER.name to "প্লাম্বার",
                TradeCategory.PAINTER.name to "পেইন্টার",
                TradeCategory.LABORER.name to "লেবার"
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filters) { (key, label) ->
                    FilterChip(
                        selected = selectedFilter == key,
                        onClick = { selectedFilter = key },
                        label = { Text(label) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredWorkers, key = { it.phone }) { worker ->
                    val isBlueLocked = (worker.phone == blueLockedPhone)
                    WorkerCard(
                        worker = worker,
                        isBlueLocked = isBlueLocked,
                        onCallClick = { initiateCall(worker) },
                        onFormClick = { activePostCallWorker = worker },
                        onWhatsAppClick = {
                            val msg = "নমস্কার ${worker.name ?: ""}, সাইটের ঠিকানা ও কাজের সময় জানানো হলো।"
                            val url = "https://wa.me/91${worker.phone}?text=${Uri.encode(msg)}"
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    )
                }
            }
        }
    }

    if (showBulkPasteDialog) {
        BulkPasteDialog(
            onDismiss = { showBulkPasteDialog = false },
            onSaveNumbers = { validList ->
                scope.launch {
                    val entities = validList.map { WorkerEntity(phone = it) }
                    db.workerDao().insertAllIgnoreDuplicates(entities)
                    showBulkPasteDialog = false
                }
            }
        )
    }

    activePostCallWorker?.let { worker ->
        PostCallVoiceFormDialog(
            worker = worker,
            onDismiss = { activePostCallWorker = null },
            onSave = { updatedWorker ->
                scope.launch {
                    db.workerDao().updateWorker(updatedWorker)
                    if (updatedWorker.followUpMillis != null) {
                        FollowUpScheduler.scheduleExactReminder(context, updatedWorker)
                    }
                    activePostCallWorker = null
                }
            }
        )
    }

    if (showAiConfigDialog) {
        AiCallingConfigDialog(prefs = prefs, onDismiss = { showAiConfigDialog = false })
    }
}

@Composable
fun WorkerCard(
    worker: WorkerEntity,
    isBlueLocked: Boolean,
    onCallClick: () -> Unit,
    onFormClick: () -> Unit,
    onWhatsAppClick: () -> Unit
) {
    val statusColor = when (worker.callStatus) {
        CallStatus.CONNECTED -> Color(0xFF2E7D32)
        CallStatus.NO_ANSWER -> Color(0xFFC62828)
        CallStatus.PENDING -> Color(0xFF757575)
    }
    val statusLabel = when (worker.callStatus) {
        CallStatus.CONNECTED -> "কথা হয়েছে"
        CallStatus.NO_ANSWER -> "ধরেনি / ব্যস্ত"
        CallStatus.PENDING -> "পেন্ডিং"
    }

    val borderStroke = if (isBlueLocked) BorderStroke(3.dp, Color(0xFF1565C0)) else BorderStroke(1.dp, Color(0xFFE0E0E0))
    val cardBg = if (isBlueLocked) Color(0xFFE3F2FD) else Color.White

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onFormClick() },
        shape = RoundedCornerShape(14.dp),
        border = borderStroke,
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (isBlueLocked) {
                        Surface(
                            color = Color(0xFF1565C0),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.padding(bottom = 4.dp)
                        ) {
                            Text(
                                "★ LAST CALLED (BLUE LOCK)",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = worker.name ?: "নাম যোগ করা হয়নি",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        text = worker.phone,
                        color = Color.DarkGray,
                        fontSize = 14.sp
                    )
                }

                Surface(
                    color = statusColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = statusLabel,
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onFormClick,
                    label = { Text(worker.category.bnTitle, fontWeight = FontWeight.SemiBold) }
                )

                if (worker.isTeamLeader) {
                    AssistChip(
                        onClick = onFormClick,
                        label = {
                            Text(
                                "টিম লিডার: ${worker.mistriCount} মিস্ত্রি + ${worker.laborCount} লেবার (মোট ${worker.totalTeamSize})",
                                color = Color(0xFF0D47A1),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    )
                } else if (worker.category != TradeCategory.UNASSIGNED) {
                    AssistChip(
                        onClick = onFormClick,
                        label = { Text("একক কর্মী (Solo)") }
                    )
                }
            }

            if (!worker.location.isNullOrBlank() || !worker.dailyWage.isNullOrBlank()) {
                Text(
                    text = "ঠিকানা: ${worker.location ?: "-"} | হাজিরা: ${worker.dailyWage ?: "-"}",
                    fontSize = 13.sp,
                    color = Color.DarkGray
                )
            }

            if (!worker.notes.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(text = worker.notes, fontSize = 12.sp, color = Color(0xFF37474F))
            }

            if (worker.followUpMillis != null) {
                val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
                Text(
                    text = "⏰ ফলো-আপ: ${sdf.format(Date(worker.followUpMillis))}",
                    color = Color(0xFFE65100),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCallClick,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1565C0))
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Call")
                }

                OutlinedButton(
                    onClick = onFormClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("নোট/ভয়েস")
                }

                OutlinedButton(
                    onClick = onWhatsAppClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("WhatsApp", color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun BulkPasteDialog(onDismiss: () -> Unit, onSaveNumbers: (List<String>) -> Unit) {
    var rawText by remember { mutableStateOf("") }
    val preview = remember(rawText) { NumberCleaner.parseBulkNumbers(rawText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("একসাথে অনেক নম্বর পেস্ট করুন") },
        text = {
            Column {
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    placeholder = { Text("এখানে একসাথে অনেক নম্বর পেস্ট করুন...\nযেমন: +91 98300-12345, 9830012345...") }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "বৈধ ইউনিক নম্বর: ${preview.validNumbers.size} টি | ডুপ্লিকেট বাদ: ${preview.duplicateCount} টি | ভুল নম্বর: ${preview.invalidNumbers.size} টি",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0D47A1)
                )
            }
        },
        confirmButton =
