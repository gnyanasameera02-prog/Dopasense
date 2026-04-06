package com.example.dopasense

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.dopasense.data.AppUsageLog
import com.example.dopasense.data.DailyReport
import com.patrykandpatrick.vico.compose.axis.horizontal.rememberBottomAxis
import com.patrykandpatrick.vico.compose.axis.vertical.rememberStartAxis
import com.patrykandpatrick.vico.compose.chart.Chart
import com.patrykandpatrick.vico.compose.chart.line.lineChart
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.dopasense.service.AccessibilityHelper
import androidx.compose.material.icons.filled.Info

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val viewModel: MainViewModel by viewModels()

        scheduleMidnightRewards(this)
        // Starts the countdown for the Sunday Evening notification for weekly Report
        //com.example.dopasense.worker.scheduleWeeklyReport(this)
        com.example.dopasense.receiver.AlarmScheduler.scheduleNextWeeklyReport(this)
        // --- NEW: Start the Health Check Monitor ---
        // This checks every 15 minutes to make sure the OS hasn't killed the Accessibility Service
        val healthCheckRequest = androidx.work.PeriodicWorkRequestBuilder<com.example.dopasense.worker.HealthCheckWorker>(
            15, java.util.concurrent.TimeUnit.MINUTES
        ).build()

        androidx.work.WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "HealthCheckWorker",
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            healthCheckRequest
        )
        setContent {
            DopaSenseTheme {
                val context = LocalContext.current
                val prefs = context.getSharedPreferences("DopaSensePrefs", Context.MODE_PRIVATE)

                // === NEW: Check if it's their first time opening the app ===
                var hasCompletedOnboarding by remember {
                    mutableStateOf(prefs.getBoolean("hasCompletedOnboarding", false))
                }

                if (!hasCompletedOnboarding) {
                    // Show the Swipeable Onboarding sequence first
                    OnboardingScreen(
                        onFinish = {
                            hasCompletedOnboarding = true
                        }
                    )
                } else {
                    // === YOUR EXISTING APP LOGIC STARTS HERE ===
                    val lifecycleOwner = LocalLifecycleOwner.current
                    var hasPermission by remember { mutableStateOf(checkUsagePermission(context)) }

                    // 1. Create the Notification Permission Launcher
                    val notificationPermissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission(),
                        onResult = { isGranted ->
                            // Android handles the result automatically
                        }
                    )

                    // 2. Check and request Notification Permission when the app launches
                    LaunchedEffect(Unit) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }

                    val reports by viewModel.recentReports.collectAsState()
                    val appList by viewModel.displayUsage.collectAsState()
                    val displayReport by viewModel.displayReport.collectAsState()
                    val isViewingPast by viewModel.isViewingPast.collectAsState()

                    val totalZenPoints by viewModel.totalZenPoints.collectAsState()
                    val yesterdayTargetScore by viewModel.yesterdayTargetScore.collectAsState()

                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                hasPermission = checkUsagePermission(context)
                                if (hasPermission) viewModel.refreshRealData()

                                // Calling WorkManager UsageWorker to check and give alerts
                                //scheduleBackgroundChecks(context)

                                // NEW: Start the Foreground Service seamlessly!
                                //val serviceIntent = Intent(context, com.example.dopasense.service.UsageForegroundService::class.java)
                                //ContextCompat.startForegroundService(context, serviceIntent)
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    // Show Dashboard or Fallback Permission Screen
                    if (hasPermission) {
                        val currentReport = displayReport ?: reports.firstOrNull() ?: DailyReport(
                            date = "Today", totalScreenTime = 0, dopamineScore = 0,
                            addictionScore = 0, mostUsedApp = "Scanning..."
                        )
                        // Check if they tapped the weekly report notification
                        val showWeeklyReport = intent.getBooleanExtra("SHOW_WEEKLY_REPORT", false)
                        DashboardScreen(
                            report = currentReport,
                            appList = appList,
                            reportsList = reports,
                            isPast = isViewingPast,
                            showWeeklyReportDialog = showWeeklyReport,
                            totalZenPoints = totalZenPoints,
                            onDateClick = { date -> viewModel.loadPastData(date) },
                            onRefresh = { viewModel.refreshRealData() }
                        )
                    } else {
                        PermissionScreen { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    }
                }
            }
        }
    }

    //For workManager to check risk and send alerts
    /*private fun scheduleBackgroundChecks(context: Context) {
        // BATTERY PROTECTION: Abort if battery is low to prevent drain
        val constraints = androidx.work.Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        // BATCHING & DOZE MODE: Set to exactly 60 minutes
        val workRequest = androidx.work.PeriodicWorkRequestBuilder<com.example.dopasense.worker.UsageWorker>(
            60, java.util.concurrent.TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        androidx.work.WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "DopaSenseUsageCheck",
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }*/
}

@Composable
fun DashboardScreen(
    report: DailyReport,
    appList: List<AppUsageLog>,
    reportsList: List<DailyReport>,
    isPast: Boolean,
    showWeeklyReportDialog: Boolean = false,
    totalZenPoints: Int,
    onDateClick: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("DopaSensePrefs", Context.MODE_PRIVATE)


    /* 2. NEW: Force it to refresh every time the screen becomes active
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                totalZenPoints = prefs.getInt("totalZenPoints", 0)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }*/
    var showReportPopup by remember { mutableStateOf(showWeeklyReportDialog) }

    // --- NEW: State to control the Help Dialog ---
    var showHelpDialog by remember { mutableStateOf(false) }

    // --- NEW: The Permission Help Guide Dialog ---
    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🛠️ ", fontSize = 24.sp)
                    Text("Permission Guide", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        "If you skipped setup or your background tracker stopped working, follow these steps to make DopaSense immortal:",
                        color = Color.LightGray,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )

                    PermissionHelpSection(
                        title = "📊 Usage Access (Required)",
                        description = "Required to calculate your daily dopamine score.",
                        steps = "Settings > Apps > Special App Access > Usage Access > DopaSense > Allow."
                    )

                    PermissionHelpSection(
                        title = "🛡️ Accessibility Shield",
                        description = "Keeps your timers running reliably in the background.",
                        steps = "Settings > Accessibility > DopaSense > Turn ON."
                    )

                    PermissionHelpSection(
                        title = "🔋 Battery Unrestricted",
                        description = "Prevents Android from pausing the app to save power.",
                        steps = "Settings > Apps > DopaSense > Battery > Set to 'Unrestricted'."
                    )

                    PermissionHelpSection(
                        title = "🚀 Auto-Start",
                        description = "Automatically restarts the tracker if you reboot your phone.",
                        steps = "Settings > Apps > DopaSense > Turn ON 'Auto-start' (or Allow Background Activity)."
                    )

                    PermissionHelpSection(
                        title = "🔒 Lock in Recents",
                        description = "Prevents you from accidentally killing the app when swiping away.",
                        steps = "Swipe up for Recent Apps > Tap the DopaSense icon > Select 'Lock'."
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text("Got it", color = Color(0xFF14B8A6), fontWeight = FontWeight.Bold)
                }
            },
            containerColor = Color(0xFF1E1E2E),
            titleContentColor = Color.White,
            textContentColor = Color.LightGray
        )
    }

    // THE SMART WEEKLY REPORT POPUP
    if (showReportPopup) {
        val thisWeek = reportsList.take(7)
        val lastWeek = reportsList.drop(7).take(7)

        //Now uses addictionScore so it perfectly caps at 100%
        val weeklyAvgScore = if (thisWeek.isNotEmpty()) thisWeek.map { it.addictionScore }.average().toInt() else 0

        val weeklyAvgTime = if (thisWeek.isNotEmpty()) thisWeek.map { it.totalScreenTime }.average().toLong() else 0L

        val weeklyCulprit = if (thisWeek.isNotEmpty()) {
            thisWeek.groupingBy { it.mostUsedApp }
                .eachCount()
                .maxByOrNull { it.value }?.key ?: "Unknown"
        } else "Not enough data"

        //Now uses addictionScore to accurately compare with this week
        val lastWeekScore = if (lastWeek.isNotEmpty()) lastWeek.map { it.addictionScore }.average().toInt() else 0

        val progressMessage = if (lastWeek.isEmpty()) {
            "Keep using DopaSense! We'll compare your progress next week once we have more data."
        } else if (weeklyAvgScore < lastWeekScore) {
            "🎉 Fantastic job! Your average dopamine risk dropped by ${lastWeekScore - weeklyAvgScore}% compared to last week. You are reclaiming your time!"
        } else if (weeklyAvgScore > lastWeekScore) {
            "⚠️ Your risk increased by ${weeklyAvgScore - lastWeekScore}% compared to last week. Let's try to be more mindful in the coming days."
        } else {
            "⚖️ You maintained the exact same dopamine risk as last week. Steady progress!"
        }

        val scoreColor = if (weeklyAvgScore > 50) Color(0xFFF87171) else Color(0xFF14B8A6)

        AlertDialog(
            onDismissRequest = { showReportPopup = false },
            title = { Text("📊 Your 7-Day Synthesis", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(progressMessage, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.height(20.dp))

                    Text("• Avg Addiction Risk: $weeklyAvgScore%", color = scoreColor, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(modifier = Modifier.height(8.dp))

                    Text("• Avg Daily Screen Time: ${formatTime(weeklyAvgTime)}", color = Color.LightGray)
                    Spacer(modifier = Modifier.height(8.dp))

                    Text("• Top Weekly Distraction: $weeklyCulprit", color = Color.LightGray)

                    Spacer(modifier = Modifier.height(20.dp))
                    Text("Check your Dual Trend chart below to see your daily breakdowns.", color = Color.DarkGray, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { showReportPopup = false }) {
                    Text("Got it", color = Color(0xFF14B8A6))
                }
            },
            containerColor = Color(0xFF1E1E2E),
            titleContentColor = Color.White,
            textContentColor = Color.LightGray
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("DopaSense", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (isPast) {
                    Text("Viewing History: ${report.date}", fontSize = 14.sp, color = Color(0xFFFF9800))
                } else {
                    Text("Digital Wellbeing Dashboard", fontSize = 14.sp, color = Color.Gray)
                }
            }
            // --- NEW: Header Buttons (Help & Refresh) ---
            Row {
                IconButton(onClick = { showHelpDialog = true }) {
                    Icon(Icons.Default.Info, contentDescription = "Help Guide", tint = Color.Gray)
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Refresh",
                        tint = Color(0xFF14B8A6)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        TrackingToggleCard()

        Spacer(modifier = Modifier.height(16.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Screen Time", formatTime(report.totalScreenTime), Modifier.weight(1f))
            StatCard("Average Dopamine", report.dopamineScore.toString(), Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Addiction Risk", "${report.addictionScore}%", Modifier.weight(1f))
            StatCard("Total Sessions", appList.size.toString(), Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(16.dp))

        val currentIndex = reportsList.indexOf(report)
        val yesterdayReport = if (currentIndex != -1 && currentIndex + 1 < reportsList.size) {
            reportsList[currentIndex + 1]
        } else {
            null
        }
        GamificationProgressCard(
            totalPoints = totalZenPoints,
            todayDopamine = report.dopamineScore,
            yesterdayDopamine = yesterdayReport?.dopamineScore ?: 0
        )

        Spacer(modifier = Modifier.height(16.dp))

        WellbeingRecommendationCard(appList = appList)

        Spacer(modifier = Modifier.height(16.dp))

        if (reportsList.isNotEmpty()) {
            DualTrendChart(reportsList, onDateClick)
        }

        Spacer(modifier = Modifier.height(16.dp))
        PieChartSection(appList)
        Spacer(modifier = Modifier.height(16.dp))
        PersonalizedRemedies(appList)
        Spacer(modifier = Modifier.height(16.dp))

        Text("All Apps", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Spacer(modifier = Modifier.height(16.dp))

        Column {
            appList.forEach { app ->
                val barColor = getCategoryColor(app.category)
                if (app.durationMinutes > 0) {
                    AppUsageRow(
                        appName = app.appName,
                        score = app.durationMinutes.toInt().coerceAtMost(100),
                        displayValue = formatTime(app.durationMinutes),
                        color = barColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        androidx.compose.material3.Button(
            onClick = { showReportPopup = true },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = Color(0xFF1E1E2E)
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("📊 View Latest Weekly Report", color = Color(0xFF14B8A6), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun TrackingToggleCard() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // State driven by the ACTUAL system setting
    var isServiceRunning by remember {
        mutableStateOf(AccessibilityHelper.isAccessibilityServiceEnabled(context))
    }

    // Forces the toggle to update the second the user comes back from Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isServiceRunning = AccessibilityHelper.isAccessibilityServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2E)), // Matches Gamification Card
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🛡️", fontSize = 28.sp) // Shield Icon

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Background Tracking",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Persistent screen time monitor",
                        color = Color.LightGray,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isServiceRunning) "Actively protecting your focus." else "Service Killed! Tap to fix.",
                        color = if (isServiceRunning) Color(0xFF14B8A6) else Color(0xFFF87171),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Switch(
                    checked = isServiceRunning,
                    onCheckedChange = {
                        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        context.startActivity(intent)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF14B8A6), // Matches the Gamification Green/Teal
                        uncheckedThumbColor = Color.Gray,
                        uncheckedTrackColor = Color.DarkGray
                    )
                )
            }

            // The Padlock Boot Instructions
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = Color.DarkGray, thickness = 1.dp)
            Spacer(modifier = Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.Top) {
                Text("💡", fontSize = 14.sp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "To survive reboots: Lock this app in your Recent Apps menu. If already locked, unlock and lock it again after a reboot.",
                    color = Color.Gray,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
fun PermissionHelpSection(title: String, description: String, steps: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF282C37), RoundedCornerShape(8.dp))
            .padding(12.dp)
    ) {
        Text(title, color = Color(0xFF14B8A6), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(modifier = Modifier.height(4.dp))
        Text(description, color = Color.White, fontSize = 13.sp)
        Spacer(modifier = Modifier.height(8.dp))
        Text("How to find it:", color = Color.Gray, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(steps, color = Color.LightGray, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
fun DualTrendChart(reports: List<DailyReport>, onDateClick: (String) -> Unit) {
    val calendar = java.util.Calendar.getInstance()
    val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
    val full7Days = mutableListOf<DailyReport>()

    for (i in 0..6) {
        val dateStr = format.format(calendar.time)
        val existing = reports.find { it.date == dateStr }
        if (existing != null) {
            full7Days.add(existing)
        } else {
            full7Days.add(DailyReport(dateStr, 0, 0, 0, ""))
        }
        calendar.add(java.util.Calendar.DAY_OF_YEAR, -1)
    }

    val reversedReports = full7Days.reversed()

    val dopamineEntries = reversedReports.mapIndexed { index, report -> com.patrykandpatrick.vico.core.entry.FloatEntry(x = index.toFloat(), y = report.dopamineScore.toFloat()) }
    val addictionEntries = reversedReports.mapIndexed { index, report -> com.patrykandpatrick.vico.core.entry.FloatEntry(x = index.toFloat(), y = report.addictionScore.toFloat()) }
    val chartEntryModel = com.patrykandpatrick.vico.core.entry.entryModelOf(dopamineEntries, addictionEntries)

    val bluePoint = com.patrykandpatrick.vico.compose.component.shapeComponent(shape = com.patrykandpatrick.vico.core.component.shape.Shapes.pillShape, color = DarkBg, strokeWidth = 2.dp, strokeColor = PrimaryBlue)
    val purplePoint = com.patrykandpatrick.vico.compose.component.shapeComponent(shape = com.patrykandpatrick.vico.core.component.shape.Shapes.pillShape, color = DarkBg, strokeWidth = 2.dp, strokeColor = SecondaryPurple)

    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Daily Score Trends", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(12.dp))

            Chart(
                chart = lineChart(
                    lines = listOf(
                        com.patrykandpatrick.vico.compose.chart.line.lineSpec(lineColor = PrimaryBlue, point = bluePoint,pointSize = 6.dp),
                        com.patrykandpatrick.vico.compose.chart.line.lineSpec(lineColor = SecondaryPurple, point = purplePoint,pointSize = 6.dp)
                    )
                ),
                model = chartEntryModel,
                startAxis = rememberStartAxis(valueFormatter = { value, _ -> value.toInt().toString() }),
                bottomAxis = rememberBottomAxis(
                    valueFormatter = { value, _ ->
                        val index = value.toInt()
                        if (index in reversedReports.indices) {
                            val parts = reversedReports[index].date.split("-")
                            if (parts.size == 3) {
                                val month = when(parts[1]) {
                                    "01" -> "Jan"
                                    "02" -> "Feb"
                                    "03" -> "Mar"
                                    "04" -> "Apr"
                                    "05" -> "May"
                                    "06" -> "Jun"
                                    "07" -> "Jul"
                                    "08" -> "Aug"
                                    "09" -> "Sep"
                                    "10" -> "Oct"
                                    "11" -> "Nov"
                                    "12" -> "Dec"
                                    else -> ""
                                }
                                "$month ${parts[2]}"
                            } else ""
                        } else ""
                    }
                ),
                modifier = Modifier.height(160.dp)
            )

            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
                LegendItem("Dopamine", PrimaryBlue)
                Spacer(modifier = Modifier.width(16.dp))
                LegendItem("Addiction", SecondaryPurple)
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text("Select Date to View History:", color = Color.Gray, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                reversedReports.forEach { report ->
                    val parts = report.date.split("-")
                    val displayDate = if(parts.size == 3) "${parts[1]}/${parts[2]}" else report.date
                    Button(
                        onClick = { onDateClick(report.date) },
                        colors = ButtonDefaults.buttonColors(containerColor = DarkBg),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(displayDate, color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun PieChartSection(appList: List<AppUsageLog>) {
    val categoryTimes = appList.groupBy { it.category }.mapValues { entry -> entry.value.sumOf { it.durationMinutes }.toFloat() }
    val totalTime = categoryTimes.values.sum().coerceAtLeast(1f)

    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Time by Category", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(24.dp))

            Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(160.dp)) {
                    var startAngle = 0f
                    categoryTimes.forEach { (category, time) ->
                        val sweepAngle = (time / totalTime) * 360f
                        drawArc(color = getCategoryColor(category), startAngle = startAngle, sweepAngle = sweepAngle, useCenter = false, style = Stroke(width = 60f))
                        startAngle += sweepAngle
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            val categories = categoryTimes.keys.toList()
            val chunked = categories.chunked(3)
            chunked.forEach { rowCats ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    rowCats.forEach { cat -> LegendItem(cat, getCategoryColor(cat)) }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

fun generateTop3Recommendations(topApps: List<com.example.dopasense.data.AppUsageLog>): String {
    val activeApps = topApps.filter { it.durationMinutes > 0 }

    if (activeApps.isEmpty()) {
        return "Great job today! Your screen time is looking incredibly healthy. Keep up the good work!"
    }

    val targetApps = activeApps.sortedByDescending { it.durationMinutes }.take(3)
    val categories = targetApps.map { it.category }.distinct()

    var advice = "You've spent the most time today on ${targetApps.joinToString(", ") { it.appName }}. "

    if (categories.contains("Social") || categories.contains("Entertainment")) {
        advice += "Social and entertainment apps are designed to create endless loops. Try setting a 15-minute physical timer before opening them next. "
    }

    if (categories.contains("Gaming")) {
        advice += "Gaming is great for winding down, but it spikes dopamine fast. Consider a 'cool down' activity like reading before bed. "
    }

    if (categories.contains("Productivity") || categories.contains("Education") || categories.contains("Wellbeing")) {
        advice += "Looks like you were highly productive today! Just make sure to take occasional breaks to rest your eyes. "
    }

    return advice.trim()
}

@Composable
fun WellbeingRecommendationCard(appList: List<AppUsageLog>) {
    // This automatically recalculates if the appList changes
    val recommendation = remember(appList) { generateTop3Recommendations(appList) }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2E)), // Dark dashboard theme
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("💡 ", fontSize = 24.sp)
                Text("Daily Insights", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = recommendation,
                color = Color.LightGray,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
fun PersonalizedRemedies(appList: List<AppUsageLog>) {
    val excessiveApps = appList
        .filter { it.durationMinutes > 0 && it.category != "Utilities" && it.category != "Productivity" }
        .sortedByDescending { it.durationMinutes }
        .take(3)

    if (excessiveApps.isNotEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Personalized Remedies", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(12.dp))

                excessiveApps.forEach { app ->
                    val estimatedSessions = (app.durationMinutes / 5) + (app.notificationCount / 2)

                    val baseDopamine = when(app.category) { "Gaming" -> 75; "Social" -> 70; "Entertainment" -> 60; "Communication" -> 50; else -> 30 }
                    val dopamineScore = com.example.dopasense.ml.ScoringEngine.calculateDopamineScore(
                        durationMinutes = app.durationMinutes,
                        notifications = app.notificationCount,
                        category = app.category
                    )
                    val riskScore = ((app.durationMinutes / 1.5) + (estimatedSessions * 2) + (app.notificationCount * 1.2) + (if(app.category == "Social" || app.category == "Gaming") 20 else 0)).toInt().coerceAtMost(100)

                    val remedies = mutableListOf<String>()

                    if (app.category == "Social" || app.category == "Gaming" || app.category == "Entertainment") {
                        val pages = app.durationMinutes / 2
                        val km = String.format(java.util.Locale.US, "%.1f", app.durationMinutes / 12.0)
                        val impactQuote = "You spent ${formatTime(app.durationMinutes)} on ${app.appName} today. In that time, you could have read $pages pages of a book or walked ${km}km."
                        remedies.add(impactQuote)
                    }

                    when (app.category) {
                        "Social" -> {
                            remedies.add("Set a 15–20 min timer before opening this app.")
                            remedies.add("Move the app off your home screen to a folder.")
                        }
                        "Communication" -> {
                            remedies.add("Mute noisy groups and check messages in batches 2-3 times per day.")
                        }
                        "Gaming" -> {
                            remedies.add("Avoid playing immediately after waking up or before bed.")
                            remedies.add("Set a strict daily screen time limit in Android settings.")
                        }
                        "Entertainment" -> {
                            remedies.add("Turn off auto-play to prevent continuous binge-watching.")
                            remedies.add("Try watching on a larger screen instead of your phone.")
                        }
                        else -> {
                            remedies.add("Move the app off your home screen to a folder.")
                        }
                    }

                    if (app.durationMinutes > 120) {
                        remedies.add("You've spent over 2 hours here. Consider a 24-hour detox.")
                    } else if (app.durationMinutes > 45) {
                        remedies.add("Try the Pomodoro technique: use the app only during breaks.")
                    }

                    if (app.notificationCount > 30) {
                        remedies.add("You received ${app.notificationCount} notifications. Disable non-essential alerts.")
                    } else if (app.notificationCount > 10) {
                        remedies.add("Turn off sound and vibration for this app's notifications.")
                    }

                    if (estimatedSessions > 20) {
                        remedies.add("High open-rate detected. Enable grayscale mode to make it less appealing.")
                    }

                    Column(modifier = Modifier.background(DarkBg, RoundedCornerShape(8.dp)).padding(12.dp).fillMaxWidth()) {
                        Text(app.appName, color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Dopamine: $dopamineScore/100, Risk: $riskScore/100", color = Color.Gray, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(8.dp))

                        remedies.distinct().take(4).forEach { remedy ->
                            Row(modifier = Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.Top) {
                                val isQuote = remedy.startsWith("You spent")
                                Text(if (isQuote) "⏱️ " else "💡 ", fontSize = 12.sp)
                                Text(
                                    text = remedy,
                                    color = if (isQuote) PrimaryBlue else WarningOrange,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(start = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun LegendItem(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(10.dp).background(color, RoundedCornerShape(50)))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text, color = Color.LightGray, fontSize = 12.sp)
    }
}

@Composable
fun PermissionScreen(onGrantClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(DarkBg).padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Permission Needed", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onGrantClick, colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)) { Text("Grant Usage Access", color = Color.Black) }
    }
}

@Composable
fun StatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(12.dp), modifier = modifier.height(100.dp)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center) {
            Text(title, color = Color.Gray, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun AppUsageRow(appName: String, score: Int, displayValue: String, color: Color) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(appName, color = Color.White)
            Text(displayValue, color = Color.Gray)
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(progress = { score / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = color, trackColor = Color.DarkGray)
    }
}

val DarkBg = Color(0xFF1E212B)
val CardBg = Color(0xFF282C37)
val PrimaryBlue = Color(0xFF38BDF8)
val SecondaryPurple = Color(0xFFA78BFA)
val WarningOrange = Color(0xFFF97316)
val Pink = Color(0xFFF472B6)
val Yellow = Color(0xFFFBBF24)
val Teal = Color(0xFF14B8A6)
val Indigo = Color(0xFF6366F1)
val Red = Color(0xFFEF4444)
val LightGreen = Color(0xFF84CC16)
val Violet = Color(0xFF8B5CF6)

fun getCategoryColor(category: String): Color {
    return when(category) {
        "Social" -> PrimaryBlue
        "Gaming" -> Pink
        "Productivity" -> WarningOrange
        "Communication" -> SecondaryPurple
        "Entertainment" -> Color(0xFF10B981)
        "Utilities" -> Yellow
        "News" -> Red
        "Navigation" -> Teal
        "Photography" -> Indigo
        "Unknown" -> LightGreen
        else -> Violet
    }
}

@Composable
fun DopaSenseTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(background = DarkBg, surface = CardBg), content = content)
}

fun formatTime(minutes: Long): String {
    val h = minutes / 60
    val m = minutes % 60
    if (h > 0) return "${h}h ${m}m"
    return "${m}m"
}

fun checkUsagePermission(context: android.content.Context): Boolean {
    val appOps = context.getSystemService(android.content.Context.APP_OPS_SERVICE) as android.app.AppOpsManager
    val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        )
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        )
    }
    return mode == android.app.AppOpsManager.MODE_ALLOWED
}

fun calculateGamificationStats(totalPoints: Int): Pair<Int, Float> {
    val pointsPerLevel = 100
    val currentLevel = (totalPoints / pointsPerLevel) + 1

    val pointsInCurrentLevel = totalPoints % pointsPerLevel
    val progressToNextLevel = pointsInCurrentLevel.toFloat() / pointsPerLevel.toFloat()

    return Pair(currentLevel, progressToNextLevel)
}

@Composable
fun GamificationProgressCard(
    totalPoints: Int,
    todayDopamine: Int,
    yesterdayDopamine: Int
) {
    val (currentLevel, progress) = calculateGamificationStats(totalPoints)

    // --- THE FIX: The Day 1 Fallback Target ---
    // If they have no history, set a default target of 60 so the UI reacts immediately!
    val targetScore = if (yesterdayDopamine > 0) yesterdayDopamine else 60
    val isDayOne = yesterdayDopamine == 0

    val isWinningToday = todayDopamine <= targetScore
    val isDangerZone = todayDopamine >= (targetScore * 0.8) && todayDopamine <= targetScore

    // Dynamic messaging based on real-time usage vs target
    val statusMessage = when {
        todayDopamine > targetScore -> "⚠️ You crossed your dopamine limit. Try to unplug!"
        isDangerZone -> "Careful! You're very close to your limit. (+15 XP at risk)"
        isDayOne -> "Day 1! Keep your score below 60 today for +15 XP tonight."
        else -> "🔥 Great focus! Keep it below $targetScore for +15 XP tonight."
    }

    // Color shifts dynamically based on risk
    val statusColor = when {
        todayDopamine > targetScore -> Color(0xFFF87171) // Red (Lost)
        isDangerZone -> Color(0xFFFBBF24) // Yellow/Warning (Close to losing)
        else -> Color(0xFF14B8A6) // Teal (Winning safely)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2E)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🏆 ", fontSize = 24.sp)
                    Text(
                        "Level $currentLevel: Mindful Master",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "${totalPoints % 100} / 100 XP",
                    color = Color.LightGray,
                    fontSize = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = Color(0xFF14B8A6),
                trackColor = Color.DarkGray,
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = statusMessage,
                color = statusColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}