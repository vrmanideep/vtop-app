@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.auth

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vtop.core.SharedVaultBridge
import com.vtop.ui.theme.AccentColors
import com.vtop.ui.theme.AppThemeMode
import com.vtop.ui.theme.ThemeManager
import com.vtop.utils.Vault
import java.util.Locale

@Composable
fun OnboardingScreen(
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    onContinueToApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedSemester = remember { Vault.getSelectedSemester(context)[1].orEmpty() }
    val currentTheme by ThemeManager.themeMode
    var useDynamic by remember { mutableStateOf(ThemeManager.useDynamicColor.value) }
    var selectedAccent by remember { mutableStateOf(ThemeManager.customAccent.value) }
    var selectedNavStyle by remember {
        mutableStateOf(
            SharedVaultBridge.getString(context, "VTOP_PREFS", "NAV_STYLE", "DOCK") ?: "DOCK"
        )
    }
    var showColorPickerDialog by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        onContinueToApp()
    }

    Box(modifier = modifier.fillMaxSize()) {
        AuthAmbientBackdrop()

        AuthFrame(modifier = modifier) { contentModifier ->
            Column(
                modifier = contentModifier,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AuthHeader(
                        title = "Ready to sync",
                        subtitle = "Customize your look and navigation before entering.",
                        isDark = isDark,
                        onToggleTheme = onToggleTheme
                    )
                    if (selectedSemester.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Text(
                                    text = selectedSemester,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Navigation Bar Style Picker
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "NAVIGATION BAR",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.96.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                NavStyleOptionCard(
                                    title = "Floating Pill",
                                    subtitle = "Compact & draggable",
                                    icon = Icons.Default.ViewCarousel,
                                    isSelected = selectedNavStyle == "DOCK",
                                    onClick = {
                                        selectedNavStyle = "DOCK"
                                        SharedVaultBridge.putString(context, "VTOP_PREFS", "NAV_STYLE", "DOCK")
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                NavStyleOptionCard(
                                    title = "Classic Bar",
                                    subtitle = "Full-width bottom",
                                    icon = Icons.Default.Web,
                                    isSelected = selectedNavStyle == "STATIC",
                                    onClick = {
                                        selectedNavStyle = "STATIC"
                                        SharedVaultBridge.putString(context, "VTOP_PREFS", "NAV_STYLE", "STATIC")
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // 2. Theme & Accent Color Selector (with Custom Color Picker)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "THEME & ACCENT",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.96.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(
                                    Triple(AppThemeMode.SYSTEM, "System", Icons.Default.BrightnessAuto),
                                    Triple(AppThemeMode.LIGHT, "Light", Icons.Default.LightMode),
                                    Triple(AppThemeMode.DARK, "Dark", Icons.Default.DarkMode)
                                ).forEach { (mode, label, icon) ->
                                    val isSelected = currentTheme == mode
                                    Surface(
                                        onClick = {
                                            ThemeManager.themeMode.value = mode
                                            SharedVaultBridge.putString(context, "VTOP_PREFS", "APP_THEME", mode.name)
                                        },
                                        shape = CircleShape,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = label,
                                                tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = label,
                                                fontSize = 12.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            val isCustomPickedSelected = !useDynamic && AccentColors.none { it == selectedAccent }
                            val rainbowBrush = Brush.sweepGradient(
                                listOf(
                                    Color(0xFFE11D48),
                                    Color(0xFFF59E0B),
                                    Color(0xFF10B981),
                                    Color(0xFF327FD1),
                                    Color(0xFF8B5CF6),
                                    Color(0xFFE11D48)
                                )
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (useDynamic) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .border(
                                            width = if (useDynamic) 2.dp else 1.dp,
                                            color = if (useDynamic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            useDynamic = true
                                            ThemeManager.useDynamicColor.value = true
                                            SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "USE_DYNAMIC_COLOR", true)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = "Dynamic Color",
                                        tint = if (useDynamic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                AccentColors.forEach { color ->
                                    val isSelected = !useDynamic && selectedAccent == color
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .border(
                                                width = if (isSelected) 2.5.dp else 0.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                useDynamic = false
                                                selectedAccent = color
                                                ThemeManager.useDynamicColor.value = false
                                                ThemeManager.customAccent.value = color
                                                SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "USE_DYNAMIC_COLOR", false)
                                                SharedVaultBridge.putInt(context, "VTOP_PREFS", "CUSTOM_ACCENT", color.toArgb())
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (isCustomPickedSelected) {
                                                Modifier
                                                    .background(selectedAccent, CircleShape)
                                                    .border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            } else {
                                                Modifier
                                                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                                    .border(2.dp, rainbowBrush, CircleShape)
                                            }
                                        )
                                        .clickable { showColorPickerDialog = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Colorize,
                                        contentDescription = "Pick Custom Color",
                                        tint = if (isCustomPickedSelected) {
                                            if (selectedAccent.luminance() > 0.5f) Color.Black else Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 3. Highlights
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            FeatureRow(
                                icon = Icons.Default.CalendarToday,
                                title = "Timetable & widget",
                                description = "Live daily slots and home screen schedule card."
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            FeatureRow(
                                icon = Icons.Default.NotificationsActive,
                                title = "Attendance alerts",
                                description = "Margin calculator and 75% threshold warnings."
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            FeatureRow(
                                icon = Icons.Default.QrCode2,
                                title = "Outpass cache",
                                description = "Instant gate pass access even without campus Wi-Fi."
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onContinueToApp()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Text("Continue to the app", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(18.dp)
                        )
                    }

                    AuthPrivacyFooter()
                }
            }
        }
    }

    if (showColorPickerDialog) {
        OnboardingAccentColorPickerDialog(
            initialColor = selectedAccent,
            onDismiss = { showColorPickerDialog = false },
            onColorSelected = { pickedColor ->
                useDynamic = false
                selectedAccent = pickedColor
                ThemeManager.useDynamicColor.value = false
                ThemeManager.customAccent.value = pickedColor
                SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "USE_DYNAMIC_COLOR", false)
                SharedVaultBridge.putInt(context, "VTOP_PREFS", "CUSTOM_ACCENT", pickedColor.toArgb())
                showColorPickerDialog = false
            }
        )
    }
}

@Composable
private fun NavStyleOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, description: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OnboardingAccentColorPickerDialog(
    initialColor: Color,
    onDismiss: () -> Unit,
    onColorSelected: (Color) -> Unit
) {
    val initialHsv = remember(initialColor) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor.toArgb(), it) }
    }

    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember { mutableFloatStateOf(initialHsv[2]) }

    val selectedColor = remember(hue, saturation, brightness) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    }

    var hexInput by remember {
        mutableStateOf(String.format(Locale.US, "%06X", 0xFFFFFF and initialColor.toArgb()))
    }

    val hueColors = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000)
        )
    }

    val pureHueColor = remember(hue) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Accent Color", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(
                    color = selectedColor,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    val previewTextColor = if (selectedColor.luminance() > 0.5f) Color.Black else Color.White
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Preview Accent", color = previewTextColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            "#${String.format(Locale.US, "%06X", 0xFFFFFF and selectedColor.toArgb())}",
                            color = previewTextColor.copy(alpha = 0.85f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }

                OnboardingColorSlider(
                    label = "Hue",
                    value = hue,
                    valueRange = 0f..360f,
                    gradientColors = hueColors,
                    thumbColor = pureHueColor,
                    onValueChange = { newHue ->
                        hue = newHue
                        val c = android.graphics.Color.HSVToColor(floatArrayOf(newHue, saturation, brightness))
                        hexInput = String.format(Locale.US, "%06X", 0xFFFFFF and c)
                    }
                )

                OnboardingColorSlider(
                    label = "Saturation",
                    value = saturation,
                    valueRange = 0f..1f,
                    gradientColors = listOf(
                        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0f, brightness))),
                        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, brightness)))
                    ),
                    thumbColor = selectedColor,
                    onValueChange = { newSat ->
                        saturation = newSat
                        val c = android.graphics.Color.HSVToColor(floatArrayOf(hue, newSat, brightness))
                        hexInput = String.format(Locale.US, "%06X", 0xFFFFFF and c)
                    }
                )

                OnboardingColorSlider(
                    label = "Brightness",
                    value = brightness,
                    valueRange = 0f..1f,
                    gradientColors = listOf(
                        Color.Black,
                        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f)))
                    ),
                    thumbColor = selectedColor,
                    onValueChange = { newVal ->
                        brightness = newVal
                        val c = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, newVal))
                        hexInput = String.format(Locale.US, "%06X", 0xFFFFFF and c)
                    }
                )

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.removePrefix("#").uppercase(Locale.US)
                            .filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                        hexInput = cleaned
                        if (cleaned.length == 6) {
                            try {
                                val parsedInt = android.graphics.Color.parseColor("#$cleaned")
                                val parsedHsv = FloatArray(3)
                                android.graphics.Color.colorToHSV(parsedInt, parsedHsv)
                                hue = parsedHsv[0]
                                saturation = parsedHsv[1]
                                brightness = parsedHsv[2]
                            } catch (_: Exception) {}
                        }
                    },
                    label = { Text("Hex Code", fontSize = 12.sp) },
                    prefix = { Text("#", fontWeight = FontWeight.Bold) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onColorSelected(selectedColor) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = selectedColor,
                    contentColor = if (selectedColor.luminance() > 0.5f) Color.Black else Color.White
                )
            ) {
                Text("Apply", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

@Composable
private fun OnboardingColorSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    gradientColors: List<Color>,
    thumbColor: Color,
    onValueChange: (Float) -> Unit
) {
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = if (valueRange.endInclusive > 1f) "${value.toInt()}°" else "${(fraction * 100).toInt()}%",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(valueRange) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
                    }
                }
                .pointerInput(valueRange) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(gradientColors))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape)
            )
            Box(
                modifier = Modifier
                    .align(BiasAlignment(horizontalBias = (fraction * 2f) - 1f, verticalBias = 0f))
                    .size(22.dp)
                    .background(thumbColor, CircleShape)
                    .border(2.5.dp, Color.White, CircleShape)
                    .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
            )
        }
    }
}