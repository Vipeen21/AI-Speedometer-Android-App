package com.example

import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.BorderStroke
import kotlinx.coroutines.delay
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedometerScreen(
    viewModel: SpeedometerViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Gather states
    val isMph by viewModel.isMphUnit.collectAsState()
    val isSimulating by viewModel.isSimulating.collectAsState()
    val simulatedSpeedMph by viewModel.simulatedSpeedMph.collectAsState()
    val rawSpeedMs by viewModel.currentSpeedRawMs.collectAsState()
    val latitude by viewModel.latitude.collectAsState()
    val longitude by viewModel.longitude.collectAsState()
    val altitude by viewModel.altitude.collectAsState()
    val accuracy by viewModel.gpsAccuracy.collectAsState()
    val isGpsConnected by viewModel.isGpsConnected.collectAsState()
    val isGpsHardwareEnabled by viewModel.isGpsHardwareEnabled.collectAsState()
    val permissionGranted by viewModel.permissionGranted.collectAsState()

    val currentSpeedDisplay = viewModel.currentSpeedDisplay
    val maxSpeedDisplay = viewModel.maxSpeedDisplay
    val tripDistanceDisplay = viewModel.tripDistanceDisplay
    val alertStatus = viewModel.alertStatus

    // Check permission launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.setPermissionGranted(fineGranted || coarseGranted)
    }

    // Refresh permission status on startup
    LaunchedEffect(Unit) {
        val fineLocationPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseLocationPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.setPermissionGranted(fineLocationPermission || coarseLocationPermission)
    }

    // Continuously check GPS hardware state
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.checkGpsHardwareEnabled()
            delay(3000)
        }
    }

    // Animated Background Shift Color (Green, Yellow, Red) based on speed limits
    // Green: up to 60 mph, Yellow: up to 80 mph, Red: over 80 mph
    val alertBgColor1 by animateColorAsState(
        targetValue = when (alertStatus) {
            SpeedAlert.GREEN -> Color(0xFF047857)  // Deep rich emerald
            SpeedAlert.YELLOW -> Color(0xFFD97706) // Rich amber warning gold
            SpeedAlert.RED -> Color(0xFFB91C1C)    // Saturated warning crimson red
        },
        animationSpec = tween(500, easing = LinearEasing),
        label = "alert_bg_1"
    )

    val alertBgColor2 by animateColorAsState(
        targetValue = when (alertStatus) {
            SpeedAlert.GREEN -> Color(0xFF065F46)  // Midnight emerald
            SpeedAlert.YELLOW -> Color(0xFF92400E) // Midnight amber gold
            SpeedAlert.RED -> Color(0xFF7F1D1D)    // Deep blood red
        },
        animationSpec = tween(500, easing = LinearEasing),
        label = "alert_bg_2"
    )

    // Animated warning overlay flashing for SpeedAlert.RED
    val infiniteTransition = rememberInfiniteTransition(label = "flashing_warning")
    val redWarningAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "red_warning_flashing"
    )

    // Layout
    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent // drawn by container Box gradient
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(alertBgColor1, alertBgColor2, Color(0xFF111827))
                    )
                )
        ) {
            // Flashing Red Warning Overlay Vignette
            if (alertStatus == SpeedAlert.RED) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color.Transparent, Color(0xAAEF4444).copy(alpha = redWarningAlpha)),
                                radius = 2000f
                            )
                        )
                )
            }

            // Scrollable Content layer
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header (App Name + Connection Badge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "SPEEDOMETER",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            letterSpacing = 1.5.sp
                        )
                        Text(
                            text = if (isSimulating) "SANDBOX SIM DEMO" else "REAL GPS ACTIVE",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.7f),
                            letterSpacing = 0.5.sp
                        )
                    }

                    // Connection Badge
                    StatusBadge(
                        isSimulating = isSimulating,
                        isGpsConnected = isGpsConnected,
                        isGpsHardwareEnabled = isGpsHardwareEnabled,
                        permissionGranted = permissionGranted
                    )
                }

                // If hardware GPS disabled, show alert bar
                if (!isSimulating && !isGpsHardwareEnabled) {
                    GpsDisabledAlertBanner(onFixClicked = { viewModel.openLocationSettings() })
                }

                // If permission is not granted, show request card
                if (!isSimulating && !permissionGranted) {
                    PermissionRequestCard(
                        onRequestPermission = {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    )
                }

                // SPEED ALERT BANNER
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.15f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val alertIcon = when (alertStatus) {
                                SpeedAlert.GREEN -> Icons.Default.CheckCircle
                                SpeedAlert.YELLOW -> Icons.Default.Warning
                                SpeedAlert.RED -> Icons.Default.Warning
                            }
                            val alertIconColor = when (alertStatus) {
                                SpeedAlert.GREEN -> Color(0xFF34D399) // light emerald
                                SpeedAlert.YELLOW -> Color(0xFFFBBF24) // light amber
                                SpeedAlert.RED -> Color(0xFFF87171) // light coral
                            }
                            Icon(
                                imageVector = alertIcon,
                                contentDescription = "Alert status",
                                tint = alertIconColor
                            )
                            Column {
                                val statusText = when (alertStatus) {
                                    SpeedAlert.GREEN -> "Safe Speed Segment"
                                    SpeedAlert.YELLOW -> "Warning Velocity"
                                    SpeedAlert.RED -> "CRITICAL: SLOW DOWN!"
                                }
                                val subText = when (alertStatus) {
                                    SpeedAlert.GREEN -> "Up to 60 mph (Eco Driving)"
                                    SpeedAlert.YELLOW -> "Up to 80 mph (High Speed)"
                                    SpeedAlert.RED -> "Exceeding 80 mph! Pull back"
                                }
                                Text(statusText, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(subText, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                            }
                        }

                        // Blink if speeding heavily
                        if (alertStatus == SpeedAlert.RED) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color.Red)
                            )
                        }
                    }
                }

                // GAUGE DISPLAY VIEW
                Box(
                    modifier = Modifier
                        .size(290.dp)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Custom Draw Canvas Gauge Radial sweep
                    SpeedometerGaugeCanvas(
                        speed = currentSpeedDisplay,
                        maxSpeed = if (isMph) 120f else 120f * 1.60934f, // 120 mph or equiv kmh
                        alertStatus = alertStatus,
                        isMph = isMph
                    )

                    // Central Column Overlay with Digital Digits
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(top = 28.dp)
                    ) {
                        // Digital Reading Text
                        Text(
                            text = String.format("%.0f", currentSpeedDisplay),
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 72.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.SansSerif,
                                color = Color.White,
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.4f),
                                    offset = Offset(2f, 4f),
                                    blurRadius = 8f
                                )
                            ),
                            modifier = Modifier.testTag("current_speed_read_text")
                        )

                        Text(
                            text = if (isMph) "MPH" else "KM/H",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.9f),
                            letterSpacing = 1.sp
                        )

                        // GPS accuracy floating hint
                        if (!isSimulating && isGpsConnected) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Accuracy: ±${String.format("%.1f", accuracy)}m",
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // TRIP STATS STATS PANEL (Row of MAX and DISTANCE)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Maximum speed card
                    TripStatCard(
                        title = "PERSONAL MAX",
                        value = String.format("%.1f", maxSpeedDisplay),
                        unit = if (isMph) "MPH" else "KM/H",
                        icon = Icons.Default.Star,
                        modifier = Modifier.weight(1f)
                    )

                    // Traveled distance card
                    TripStatCard(
                        title = "TOTAL TRIP",
                        value = String.format("%.2f", tripDistanceDisplay),
                        unit = if (isMph) "MILES" else "KMS",
                        icon = Icons.Default.Info,
                        modifier = Modifier.weight(1f)
                    )
                }

                // CONTROLS CARD (ALERT SOUND, HAP-VIBRATION, SELECT UNIT, RESET TRIP STATS)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                        .padding(16.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            "DASHBOARD PREFERENCES",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.6f)
                        )

                        HorizontalDivider(color = Color.White.copy(alpha = 0.1f), thickness = 1.dp)

                        // ROW 1: ALERT SOUND SETTING
                        val alertSound by viewModel.alertSoundEnabled.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (alertSound) Icons.Default.PlayArrow else Icons.Default.Close,
                                    contentDescription = "Alert Sound",
                                    tint = if (alertStatus == SpeedAlert.RED) Color.Red else Color.White
                                )
                                Column {
                                    Text("Buzzer Tone Alert", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text("Beeps twice/sec in overspeed limit", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                                }
                            }
                            Switch(
                                checked = alertSound,
                                onCheckedChange = { viewModel.toggleAlertSound() },
                                modifier = Modifier.testTag("sound_toggle")
                            )
                        }

                        // ROW 2: VIBRATION SETTING
                        val alertVibrate by viewModel.alertVibrateEnabled.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Alert Vibration",
                                    tint = Color.White
                                )
                                Column {
                                    Text("Haptic Pulsation", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text("Vibrates phone in Red speed zone", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                                }
                            }
                            Switch(
                                checked = alertVibrate,
                                onCheckedChange = { viewModel.toggleAlertVibrate() },
                                modifier = Modifier.testTag("vibrate_toggle")
                            )
                        }

                        // ROW 3: MEASURE COMPASS UNIT
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Measurement Unit",
                                    tint = Color.White
                                )
                                Column {
                                    Text("Velocity Metric Unit", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(if (isMph) "Imperial system (MPH)" else "Metric system (KM/H)", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                                }
                            }
                            OutlinedButton(
                                onClick = { viewModel.toggleSpeedUnit() },
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier.testTag("unit_toggle")
                            ) {
                                Text(
                                    text = if (isMph) "Switch KM/H" else "Switch MPH",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.1f), thickness = 1.dp)

                        // STEP 4: RESET ACTION
                        Button(
                            onClick = { viewModel.resetTripStats() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.15f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reset_stats_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Reset trip session stats"
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Reset Trip Statistics", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }

                // SANDBOX SIMULATOR PANEL (Very important for easy browser emulator testing!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.15f))
                        .border(
                            2.dp,
                            if (isSimulating) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.15f),
                            RoundedCornerShape(16.dp)
                        )
                        .padding(16.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "SIMULATION WRAPPER HANDLER",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFFFBBF24),
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    "Allows testing threshold colors & alert beepers safely indoors!",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                            }
                            Switch(
                                checked = isSimulating,
                                onCheckedChange = { viewModel.setSimulationMode(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFFFBBF24),
                                    checkedTrackColor = Color(0xFFD97706).copy(alpha = 0.5f)
                                ),
                                modifier = Modifier.testTag("simulation_toggle")
                            )
                        }

                        if (isSimulating) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Sim Velocity: ${simulatedSpeedMph.toInt()} MPH",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.width(130.dp)
                                )

                                Slider(
                                    value = simulatedSpeedMph,
                                    onValueChange = { viewModel.setSimulatedSpeedMph(it) },
                                    valueRange = 0f..120f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("speed_slider")
                                )
                            }

                            // Preset simulation speed buttons
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(0f, 45f, 65f, 85f, 110f).forEach { s ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    s <= 60f -> Color(0xFF10B981).copy(alpha = 0.25f)
                                                    s <= 80f -> Color(0xFFFBBF24).copy(alpha = 0.25f)
                                                    else -> Color(0xFFEF4444).copy(alpha = 0.25f)
                                                }
                                            )
                                            .border(
                                                1.dp,
                                                if (simulatedSpeedMph.toInt() == s.toInt()) Color.White else Color.Transparent,
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable { viewModel.setSimulatedSpeedMph(s) }
                                            .padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "${s.toInt()} mph",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // GEOLOCATION TELEMETRY BOARD
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.2f))
                        .padding(14.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "GEOLOCATION TELEMETRY METRIC LOGGER",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.5f)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TelemetryCell(label = "LATITUDE", value = if (isSimulating) "N/A (Sim)" else String.format("%.6f", latitude))
                            TelemetryCell(label = "LONGITUDE", value = if (isSimulating) "N/A (Sim)" else String.format("%.6f", longitude))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val elevationText = if (isSimulating) {
                                "N/A (Sim)"
                            } else {
                                if (isMph) "${(altitude * 3.28084).toInt()} ft" else "${altitude.toInt()} m"
                            }
                            TelemetryCell(label = "ALTITUDE", value = elevationText)

                            val providerText = if (isSimulating) "Sim Engine" else if (isGpsConnected) "Hardware GPS" else "Searching..."
                            TelemetryCell(label = "SAT DATA PROVIDER", value = providerText)
                        }
                    }
                }

                // Footnote
                Text(
                    text = "Requires active outdoor sky view for real-time accuracy under motion physics. Speed limit warning thresholds are strictly configured at 60 mph and 80 mph. Please drive safely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.4f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
fun StatusBadge(
    isSimulating: Boolean,
    isGpsConnected: Boolean,
    isGpsHardwareEnabled: Boolean,
    permissionGranted: Boolean
) {
    val text: String
    val bgColor: Color
    val textColor: Color

    when {
        isSimulating -> {
            text = "SANDBOX DEMO"
            bgColor = Color(0xAAFFFFFF)
            textColor = Color(0xFF1E293B)
        }
        !permissionGranted -> {
            text = "PERMISSION REQ"
            bgColor = Color(0xAAEF4444)
            textColor = Color.White
        }
        !isGpsHardwareEnabled -> {
            text = "GPS SILENT"
            bgColor = Color(0xAAF59E0B)
            textColor = Color.White
        }
        !isGpsConnected -> {
            text = "HOOKING..."
            bgColor = Color(0xAA3B82F6)
            textColor = Color.White
        }
        else -> {
            text = "GPS STABLE"
            bgColor = Color(0xAA10B981)
            textColor = Color.White
        }
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bgColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

@Composable
fun TelemetryCell(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun GpsDisabledAlertBanner(onFixClicked: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF7F1D1D).copy(alpha = 0.8f))
            .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Hardware Location Services Disabled", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("GPS chip reporting turned off. Go to settings to restore lock.", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
            }
            TextButton(
                onClick = onFixClicked,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
            ) {
                Text("ENABLE GPS", fontWeight = FontWeight.Black, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun PermissionRequestCard(onRequestPermission: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0F172A).copy(alpha = 0.8f))
            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
            .padding(16.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "GEO LOCATION PERMISSION REQUIRED",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                "Speedometer calculates velocity in real time using your phone's receiver components. Please grant fine location access.",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 12.sp
            )
            Button(
                onClick = onRequestPermission,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Grant GPS Location Permission", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun TripStatCard(
    title: String,
    value: String,
    unit: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.5f),
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Black,
                color = Color.White
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun SpeedometerGaugeCanvas(
    speed: Float,
    maxSpeed: Float,
    alertStatus: SpeedAlert,
    isMph: Boolean,
    modifier: Modifier = Modifier
) {
    val speedDegreesAnimate by animateFloatAsState(
        targetValue = speed,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "pointer_needle_rotation"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .aspectRatio(1f)
    ) {
        val width = size.width
        val height = size.height
        val center = Offset(width / 2f, height / 2f)
        val radius = min(width, height) / 2f - 24.dp.toPx()

        // 1. Draw base shadow arc contour (Track BG ring)
        drawArc(
            color = Color.White.copy(alpha = 0.12f),
            startAngle = 135f,
            sweepAngle = 270f,
            useCenter = false,
            style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round)
        )

        // 2. Draw Safety Zone Arcs (Calibrated limits: 60/80/120 representing segments)
        // Green segment: 0-60 MPH (0 to 50% of the 120 MPH sweep)
        val greenSweep = segmentSweepAngle(maxSpeed, 60f)
        drawArc(
            color = Color(0xBB10B981), // semi-trans emerald
            startAngle = 135f,
            sweepAngle = greenSweep,
            useCenter = false,
            style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Butt)
        )

        // Yellow segment: 60-80 MPH (covers 50% to 66.6% of scale)
        val yellowSweep = segmentSweepAngle(maxSpeed, 20f)
        drawArc(
            color = Color(0xBBF59E0B), // semi-trans amber
            startAngle = 135f + greenSweep,
            sweepAngle = yellowSweep,
            useCenter = false,
            style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Butt)
        )

        // Red segment: 80 to Max MPH (covers 66.6% of scale to end)
        val limitRemainder = maxSpeed - 80f
        val redSweep = segmentSweepAngle(maxSpeed, limitRemainder)
        drawArc(
            color = Color(0xBBEF4444), // semi-trans red
            startAngle = 135f + greenSweep + yellowSweep,
            sweepAngle = redSweep,
            useCenter = false,
            style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Butt)
        )

        // 3. Draw tick indicators & labels
        // We will insert 10 major ticks on the dial
        val tickCount = 12
        for (i in 0..tickCount) {
            val progressFraction = i.toFloat() / tickCount.toFloat()
            val tickAngleDegrees = 135f + (progressFraction * 270f)
            val tickAngleRad = Math.toRadians(tickAngleDegrees.toDouble())

            val tickStart = Offset(
                center.x + ((radius - 6.dp.toPx()) * cos(tickAngleRad)).toFloat(),
                center.y + ((radius - 6.dp.toPx()) * sin(tickAngleRad)).toFloat()
            )
            val tickEnd = Offset(
                center.x + ((radius + 8.dp.toPx()) * cos(tickAngleRad)).toFloat(),
                center.y + ((radius + 8.dp.toPx()) * sin(tickAngleRad)).toFloat()
            )

            // Dynamic color for ticks
            val tickColor = when {
                progressFraction <= segmentRatio(maxSpeed, 60f) -> Color.White.copy(alpha = 0.6f)
                progressFraction <= segmentRatio(maxSpeed, 80f) -> Color(0xFFFBBF24).copy(alpha = 0.8f)
                else -> Color(0xFFEF4444).copy(alpha = 0.8f)
            }

            drawLine(
                color = tickColor,
                start = tickStart,
                end = tickEnd,
                strokeWidth = if (i % 2 == 0) 3.dp.toPx() else 1.5.dp.toPx()
            )
        }

        // 4. Draw pointer needle (Angle calculated based on speed)
        val speedFraction = if (maxSpeed > 0f) speedDegreesAnimate / maxSpeed else 0f
        val safeSpeedFraction = speedFraction.coerceIn(0f, 1f)
        val needleAngleDegrees = 135f + (safeSpeedFraction * 270f)
        val needleAngleRad = Math.toRadians(needleAngleDegrees.toDouble())

        val needleLength = radius - 15.dp.toPx()
        val needleColor = when (alertStatus) {
            SpeedAlert.GREEN -> Color(0xFF34D399) // glowing emerald pointer
            SpeedAlert.YELLOW -> Color(0xFFFBBF24) // golden pointer
            SpeedAlert.RED -> Color.White // striking contrast white on red warning
        }

        // Draw elegant triangular needle
        val perpAngleRad1 = needleAngleRad + Math.toRadians(90.0)
        val perpAngleRad2 = needleAngleRad - Math.toRadians(90.0)

        val NeedleBaseWidth = 7.dp.toPx()
        val needleBase1 = Offset(
            center.x + (NeedleBaseWidth * cos(perpAngleRad1)).toFloat(),
            center.y + (NeedleBaseWidth * sin(perpAngleRad1)).toFloat()
        )
        val needleBase2 = Offset(
            center.x + (NeedleBaseWidth * cos(perpAngleRad2)).toFloat(),
            center.y + (NeedleBaseWidth * sin(perpAngleRad2)).toFloat()
        )
        val needleTip = Offset(
            center.x + (needleLength * cos(needleAngleRad)).toFloat(),
            center.y + (needleLength * sin(needleAngleRad)).toFloat()
        )

        val needlePath = Path().apply {
            moveTo(needleBase1.x, needleBase1.y)
            lineTo(needleBase2.x, needleBase2.y)
            lineTo(needleTip.x, needleTip.y)
            close()
        }

        drawPath(
            path = needlePath,
            color = needleColor
        )

        // Draw Center Pin Cap Circle (Silver metallic center pin)
        drawCircle(
            color = Color.White,
            radius = 12.dp.toPx(),
            center = center,
            style = Stroke(width = 3.dp.toPx())
        )
        drawCircle(
            color = needleColor,
            radius = 9.dp.toPx(),
            center = center
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.5f),
            radius = 3.dp.toPx(),
            center = center
        )
    }
}

// Helpers
private fun segmentSweepAngle(maxSpeedValue: Float, segmentValue: Float): Float {
    if (maxSpeedValue <= 0f) return 0f
    return 270f * (segmentValue / maxSpeedValue)
}

private fun segmentRatio(maxSpeedValue: Float, limitValue: Float): Float {
    if (maxSpeedValue <= 0f) return 0f
    return limitValue / maxSpeedValue
}
