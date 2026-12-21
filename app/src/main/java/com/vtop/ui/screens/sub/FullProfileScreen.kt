@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.vtop.core.ProfileRepository
import com.vtop.core.SessionManager
import com.vtop.logic.ProfileParser
import com.vtop.utils.AvatarManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private fun decodeBase64ImageBitmap(base64Str: String?): ImageBitmap? {
    if (base64Str.isNullOrBlank()) return null
    return try {
        val bytes = Base64.decode(base64Str, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

private fun formatFieldLabel(rawKey: String): String {
    return rawKey
        .replace(".", ". ")
        .replace("/", " / ")
        .replace("\\s+".toRegex(), " ")
        .trim()
        .lowercase(Locale.ENGLISH)
        .split(" ")
        .joinToString(" ") { word ->
            when (word) {
                "vit", "id", "ug", "pg", "emp.", "no.", "of." -> word.uppercase(Locale.ENGLISH)
                else -> word.replaceFirstChar { it.uppercase() }
            }
        }
}

private fun copyToSystemClipboard(context: Context, label: String, value: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

private fun formatAddressLines(addr: Map<String, String>): String {
    return addr.entries
        .filter { (_, v) -> v.isNotBlank() && v != "-" }
        .filterNot { (k, _) ->
            val uk = k.uppercase(Locale.ENGLISH)
            uk.contains("PHONE") || uk.contains("WHATSAPP") || uk.contains("EMAIL")
        }
        .joinToString(", ") { it.value.trim() }
}

@Composable
fun FullProfileScreen(
    profileData: Map<String, Map<String, String>>,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var currentData by remember(profileData) { mutableStateOf(profileData) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showSensitiveIds by remember { mutableStateOf(false) }
    var viewerPhoto by remember { mutableStateOf<Pair<String, ImageBitmap>?>(null) }

    val basic = currentData["basic"].orEmpty()
    val hostel = currentData["hostel"].orEmpty()
    val personal = currentData["personal"].orEmpty()
    val currentAddress = currentData["current_address"].orEmpty()
    val permanentAddress = currentData["permanent_address"].orEmpty()
    val education = currentData["education"].orEmpty()
    val family = currentData["family"].orEmpty()
    val father = currentData["father"].orEmpty()
    val mother = currentData["mother"].orEmpty()
    val proctor = currentData["proctor"].orEmpty()

    val studentName = basic["name"]?.takeIf { it != "-" && it.isNotBlank() } ?: "Student Name"
    val regNo = basic["regno"]?.takeIf { it != "-" && it.isNotBlank() } ?: "-"
    val vitEmail = basic["vitemail"]?.takeIf { it != "-" && it.isNotBlank() } ?: "-"
    val program = basic["program"]?.takeIf { it != "-" && it.isNotBlank() } ?: "-"
    val school = basic["school"]?.takeIf { it != "-" && it.isNotBlank() } ?: "-"

    val avatarVer by AvatarManager.avatarVersion
    val activeAvatarBitmap = remember(avatarVer) {
        AvatarManager.loadActiveBitmap(context)?.asImageBitmap()
    }
    val studentPhoto = activeAvatarBitmap ?: remember(basic["photo_base64"], avatarVer) {
        if (AvatarManager.isAvatarHidden(context)) null else decodeBase64ImageBitmap(basic["photo_base64"])
    }
    val proctorPhoto = remember(proctor["photo_base64"]) {
        decodeBase64ImageBitmap(proctor["photo_base64"])
    }

    val sectionExpanded = remember {
        mutableStateMapOf(
            "personal" to false,
            "addresses" to false,
            "education" to false,
            "family" to false
        )
    }

    fun refreshFullProfile() {
        val client = SessionManager.getSyncClient()
        if (client == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }
        isRefreshing = true
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val html = client.fetchProfileRawHtml(null)
                if (!html.isNullOrBlank()) {
                    val parsed = ProfileParser.parse(html)
                    Vault.saveProfile(context, parsed)
                    ProfileRepository.update(context, parsed)
                    withContext(Dispatchers.Main) {
                        currentData = parsed
                        isRefreshing = false
                        Toast.makeText(context, "Profile refreshed", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        isRefreshing = false
                        Toast.makeText(context, "Unable to fetch profile from VTOP", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isRefreshing = false
                    Toast.makeText(context, e.message ?: "Refresh failed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (personal.isEmpty() && education.isEmpty()) {
            refreshFullProfile()
        }
    }

    val cardBg = fpCardColor(isDark)
    val subCardBg = fpSubCardColor(isDark)
    val borderCol = fpBorderColor(isDark)
    val mutedIconTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // --- TOP APP BAR ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = subCardBg,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = "Student Profile",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
            }

            Surface(
                onClick = { if (!isRefreshing) refreshFullProfile() },
                shape = CircleShape,
                color = subCardBg,
                border = BorderStroke(1.dp, borderCol),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Profile",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // --- 1. HERO IDENTITY CARD ---
            item(key = "hero") {
                val heroGradient = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.50f else 0.30f),
                        cardBg
                    )
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(heroGradient)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                if (studentPhoto != null) {
                                    Image(
                                        bitmap = studentPhoto,
                                        contentDescription = "Student Photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .border(1.dp, borderCol, RoundedCornerShape(16.dp))
                                            .clickable { viewerPhoto = studentName to studentPhoto }
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(subCardBg)
                                            .border(1.dp, borderCol, RoundedCornerShape(16.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = studentName.firstOrNull()?.uppercase() ?: "S",
                                            fontSize = 32.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = studentName,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        lineHeight = 20.sp
                                    )
                                    Surface(
                                        onClick = { if (regNo != "-") copyToSystemClipboard(context, "Registration Number", regNo) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        border = BorderStroke(1.dp, borderCol)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = regNo,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = "Copy",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (vitEmail != "-") {
                                Surface(
                                    onClick = { copyToSystemClipboard(context, "VIT Email", vitEmail) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = subCardBg,
                                    border = BorderStroke(1.dp, borderCol),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Email,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = vitEmail,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "Copy",
                                            tint = mutedIconTint,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = borderCol)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(subCardBg)
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Program", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = program,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f).padding(start = 12.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("School", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = school,
                                    fontSize = 12.sp,
                                    color = mutedIconTint,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f).padding(start = 12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // --- 2. HOSTEL CARD ---
            if (hostel.isNotEmpty()) {
                item(key = "sec_hostel") {
                    val block = hostel.entries.firstOrNull { it.key.contains("BLOCK", true) }?.value?.trim().orEmpty()
                    val room = hostel.entries.firstOrNull { it.key.contains("ROOM", true) }?.value?.trim().orEmpty()
                    val bedType = hostel.entries.firstOrNull { it.key.contains("BED", true) }?.value?.trim().orEmpty()
                    val mess = hostel.entries.firstOrNull { it.key.contains("MESS", true) }?.value?.trim().orEmpty()

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SectionCardHeader(
                                icon = Icons.Outlined.Apartment,
                                title = "Hostel",
                                subtitle = "Residential allotment",
                                isDark = isDark
                            )

                            if (block.isNotBlank() || room.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (block.isNotBlank()) {
                                        Surface(
                                            onClick = { copyToSystemClipboard(context, "Hostel Block", block) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = subCardBg,
                                            border = BorderStroke(1.dp, borderCol),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text("Block", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = block,
                                                        fontSize = 18.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Default.ContentCopy,
                                                        contentDescription = "Copy",
                                                        tint = mutedIconTint,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (room.isNotBlank()) {
                                        Surface(
                                            onClick = { copyToSystemClipboard(context, "Room Number", room) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = subCardBg,
                                            border = BorderStroke(1.dp, borderCol),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text("Room", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = room,
                                                        fontSize = 18.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Default.ContentCopy,
                                                        contentDescription = "Copy",
                                                        tint = mutedIconTint,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (bedType.isNotBlank() || mess.isNotBlank()) {
                                HorizontalDivider(color = borderCol)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (bedType.isNotBlank()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Bed Type", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(bedType, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                    if (mess.isNotBlank()) {
                                        HorizontalDivider(color = borderCol.copy(alpha = 0.6f))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Mess", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(mess, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- 3. PROCTOR CARD ---
            if (proctor.isNotEmpty()) {
                item(key = "sec_proctor") {
                    val legacyDupes = setOf("Faculty ID", "Name", "Email", "Mobile", "Cabin", "photo_base64")
                    val hasFullKeys = proctor.keys.any { it == it.uppercase(Locale.ENGLISH) && it.length > 2 }
                    val proctorEntries = proctor.toList().filter { (k, _) ->
                        if (hasFullKeys) !legacyDupes.contains(k) else k != "photo_base64"
                    }

                    val pName = proctorEntries.firstOrNull { it.first.contains("NAME", true) }?.second?.trim().orEmpty()
                    val pDesig = proctorEntries.firstOrNull { it.first.contains("DESIGNATION", true) }?.second?.trim().orEmpty()
                    val pSchool = proctorEntries.firstOrNull { it.first.contains("SCHOOL", true) }?.second?.trim().orEmpty()
                    val pEmail = proctorEntries.firstOrNull { (k, v) -> (k.contains("EMAIL", true) || v.contains("@")) && v != "-" && v.contains("@") }?.second?.trim()
                    val pPhone = proctorEntries.firstOrNull { (k, v) -> (k.contains("MOBILE", true) || k.contains("PHONE", true) || k.contains("CONTACT", true)) && v != "-" && v.any { it.isDigit() } }?.second?.trim()
                    val pCabin = proctorEntries.firstOrNull { (k, v) -> (k.contains("CABIN", true) || k.contains("OFFICE", true) || k.contains("ROOM", true)) && v != "-" && v.isNotBlank() }?.second?.trim()

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SectionCardHeader(
                                icon = Icons.Outlined.SupportAgent,
                                title = "Proctor",
                                subtitle = "Assigned faculty mentor",
                                isDark = isDark
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (proctorPhoto != null) {
                                    Image(
                                        bitmap = proctorPhoto,
                                        contentDescription = "Proctor Photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .border(1.dp, borderCol, CircleShape)
                                            .clickable { viewerPhoto = pName.ifBlank { "Proctor" } to proctorPhoto }
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(subCardBg)
                                            .border(1.dp, borderCol, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = pName.firstOrNull()?.uppercase() ?: "P",
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = pName.ifBlank { "Proctor" },
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        if (!pCabin.isNullOrBlank()) {
                                            Surface(
                                                onClick = {
                                                    try {
                                                        val q = android.net.Uri.encode("VIT-AP $pCabin")
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, "geo:0,0?q=$q".toUri()))
                                                    } catch (_: Exception) {
                                                        copyToSystemClipboard(context, "Cabin", pCabin)
                                                    }
                                                },
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = pCabin,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (pDesig.isNotBlank()) {
                                        Text(pDesig, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (pSchool.isNotBlank()) {
                                        Text(pSchool, fontSize = 11.sp, color = mutedIconTint)
                                    }
                                }
                            }

                            if (pEmail != null || pPhone != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (pEmail != null) {
                                        QuickActionPill(
                                            icon = Icons.Outlined.Email,
                                            label = "Email",
                                            isDark = isDark,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$pEmail".toUri()))
                                            } catch (_: Exception) {
                                                copyToSystemClipboard(context, "Proctor Email", pEmail)
                                            }
                                        }
                                    }
                                    if (pPhone != null) {
                                        QuickActionPill(
                                            icon = Icons.Outlined.Call,
                                            label = "Call",
                                            isDark = isDark,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            try {
                                                val cleanTel = pPhone.filter { it.isDigit() || it == '+' }
                                                context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$cleanTel".toUri()))
                                            } catch (_: Exception) {
                                                copyToSystemClipboard(context, "Proctor Mobile", pPhone)
                                            }
                                        }
                                    }
                                }
                            }

                            val detailEntries = proctorEntries
                                .filterNot { (k, _) ->
                                    val uk = k.uppercase(Locale.ENGLISH)
                                    uk.contains("NAME") ||
                                            uk.contains("DESIGNATION") ||
                                            uk.contains("SCHOOL") ||
                                            uk.contains("CABIN") ||
                                            uk.contains("OFFICE") ||
                                            uk.contains("ROOM")
                                }
                                .sortedBy { (k, _) ->
                                    val uk = k.uppercase(Locale.ENGLISH)
                                    when {
                                        uk.contains("MOBILE") || uk.contains("PHONE") || uk.contains("CONTACT") -> 0
                                        uk.contains("EMAIL") -> 1
                                        uk.contains("INTERCOM") -> 2
                                        else -> 3
                                    }
                                }
                            if (detailEntries.isNotEmpty()) {
                                HorizontalDivider(color = borderCol)
                                KeyValueList(
                                    entries = detailEntries,
                                    showSensitiveIds = showSensitiveIds,
                                    onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                                    onCopyValue = { l, v -> copyToSystemClipboard(context, l, v) },
                                    borderCol = borderCol
                                )
                            }
                        }
                    }
                }
            }

            // --- 4. PERSONAL INFORMATION ---
            if (personal.isNotEmpty()) {
                item(key = "sec_personal") {
                    CollapsibleSectionCard(
                        icon = Icons.Outlined.Badge,
                        title = "Personal Information",
                        subtitle = "Identity, demographics & contact",
                        expanded = sectionExpanded["personal"] ?: false,
                        onToggleExpand = { sectionExpanded["personal"] = !(sectionExpanded["personal"] ?: false) },
                        isDark = isDark
                    ) {
                        KeyValueList(
                            entries = personal.toList(),
                            showSensitiveIds = showSensitiveIds,
                            onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                            onCopyValue = { l, v -> copyToSystemClipboard(context, l, v) },
                            borderCol = borderCol
                        )
                    }
                }
            }

            // --- 5. ADDRESSES (GROUPED) ---
            if (currentAddress.isNotEmpty() || permanentAddress.isNotEmpty()) {
                item(key = "sec_addresses") {
                    val currText = remember(currentAddress) { formatAddressLines(currentAddress) }
                    val permText = remember(permanentAddress) { formatAddressLines(permanentAddress) }
                    val isSameAddr = currText.isNotBlank() && currText.equals(permText, ignoreCase = true)
                    val parentWa = permanentAddress.entries.firstOrNull { it.key.contains("WHATSAPP", true) }?.value
                        ?: currentAddress.entries.firstOrNull { it.key.contains("WHATSAPP", true) }?.value

                    CollapsibleSectionCard(
                        icon = Icons.Outlined.LocationOn,
                        title = "Addresses",
                        subtitle = "Current, permanent & parent WhatsApp",
                        expanded = sectionExpanded["addresses"] ?: false,
                        onToggleExpand = { sectionExpanded["addresses"] = !(sectionExpanded["addresses"] ?: false) },
                        isDark = isDark
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (currText.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = subCardBg,
                                    border = BorderStroke(1.dp, borderCol),
                                    modifier = Modifier.fillMaxWidth()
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
                                            Text("Current Address", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = "Copy",
                                                tint = mutedIconTint,
                                                modifier = Modifier.size(14.dp).clickable { copyToSystemClipboard(context, "Current Address", currText) }
                                            )
                                        }
                                        Text(currText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }

                            if (isSameAddr) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = subCardBg,
                                    border = BorderStroke(1.dp, borderCol),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Permanent Address", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = "Same as Current Address",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            } else if (permText.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = subCardBg,
                                    border = BorderStroke(1.dp, borderCol),
                                    modifier = Modifier.fillMaxWidth()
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
                                            Text("Permanent Address", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = "Copy",
                                                tint = mutedIconTint,
                                                modifier = Modifier.size(14.dp).clickable { copyToSystemClipboard(context, "Permanent Address", permText) }
                                            )
                                        }
                                        Text(permText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }

                            if (!parentWa.isNullOrBlank() && parentWa != "-") {
                                HorizontalDivider(color = borderCol)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { copyToSystemClipboard(context, "Parent WhatsApp Number", parentWa) }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Parent WhatsApp Number", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(parentWa, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = mutedIconTint, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- 6. EDUCATIONAL INFORMATION ---
            if (education.isNotEmpty()) {
                item(key = "sec_education") {
                    CollapsibleSectionCard(
                        icon = Icons.Outlined.School,
                        title = "Educational Information",
                        subtitle = "UG entry & 12th board record",
                        expanded = sectionExpanded["education"] ?: false,
                        onToggleExpand = { sectionExpanded["education"] = !(sectionExpanded["education"] ?: false) },
                        isDark = isDark
                    ) {
                        KeyValueList(
                            entries = education.toList(),
                            showSensitiveIds = showSensitiveIds,
                            onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                            onCopyValue = { l, v -> copyToSystemClipboard(context, l, v) },
                            borderCol = borderCol
                        )
                    }
                }
            }

            // --- 7. FAMILY INFORMATION (GROUPED WITH SUB-CARDS) ---
            if (family.isNotEmpty() || father.isNotEmpty() || mother.isNotEmpty()) {
                item(key = "sec_family") {
                    CollapsibleSectionCard(
                        icon = Icons.Outlined.FamilyRestroom,
                        title = "Family Information",
                        subtitle = "Parents, guardian & sibling details",
                        expanded = sectionExpanded["family"] ?: false,
                        onToggleExpand = { sectionExpanded["family"] = !(sectionExpanded["family"] ?: false) },
                        isDark = isDark
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (family.isNotEmpty()) {
                                KeyValueList(
                                    entries = family.toList(),
                                    showSensitiveIds = showSensitiveIds,
                                    onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                                    onCopyValue = { l, v -> copyToSystemClipboard(context, l, v) },
                                    borderCol = borderCol
                                )
                            }

                            if (father.isNotEmpty()) {
                                FamilySubCard(
                                    title = "Father Details",
                                    entries = father.toList(),
                                    subCardBg = subCardBg,
                                    borderCol = borderCol,
                                    onCopyValue = { l, v -> copyToSystemClipboard(context, l, v) }
                                )
                            }

                            if (mother.isNotEmpty()) {
                                FamilySubCard(
                                    title = "Mother Details",
                                    entries = mother.toList(),
                                    subCardBg = subCardBg,
                                    borderCol = borderCol,
                                    onCopyValue = { l, v -> copyToSystemClipboard(context, l, v) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    viewerPhoto?.let { (title, bitmap) ->
        ProfilePhotoViewerDialog(
            title = title,
            imageBitmap = bitmap,
            onDismiss = { viewerPhoto = null }
        )
    }
}

@Composable
private fun fpCardColor(isDark: Boolean): Color =
    if (isDark) Color(0xFF1B1B1D) else MaterialTheme.colorScheme.surface

@Composable
private fun fpSubCardColor(isDark: Boolean): Color =
    if (isDark) Color(0xFF201F21) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

@Composable
private fun fpBorderColor(isDark: Boolean): Color =
    if (isDark) Color(0xFF464554).copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)

@Composable
private fun SectionCardHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDark: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(fpSubCardColor(isDark))
                .border(1.dp, fpBorderColor(isDark), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = fpSubCardColor(isDark),
        border = BorderStroke(1.dp, fpBorderColor(isDark)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun CollapsibleSectionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    isDark: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    val arrowRot by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "arrow_$title")
    val borderCol = fpBorderColor(isDark)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = fpCardColor(isDark),
        border = BorderStroke(1.dp, borderCol),
        modifier = Modifier.fillMaxWidth().animateContentSize()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() }
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SectionCardHeader(icon = icon, title = title, subtitle = subtitle, isDark = isDark)
                }
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(arrowRot)
                )
            }
            if (expanded) {
                HorizontalDivider(color = borderCol)
                Column(modifier = Modifier.padding(16.dp), content = content)
            }
        }
    }
}

@Composable
private fun FamilySubCard(
    title: String,
    entries: List<Pair<String, String>>,
    subCardBg: Color,
    borderCol: Color,
    onCopyValue: (String, String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = subCardBg,
        border = BorderStroke(1.dp, borderCol),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            HorizontalDivider(color = borderCol)
            KeyValueList(
                entries = entries,
                showSensitiveIds = false,
                onToggleSensitive = {},
                onCopyValue = onCopyValue,
                borderCol = borderCol
            )
        }
    }
}

@Composable
private fun KeyValueList(
    entries: List<Pair<String, String>>,
    showSensitiveIds: Boolean,
    onToggleSensitive: () -> Unit,
    onCopyValue: (String, String) -> Unit,
    borderCol: Color
) {
    val context = LocalContext.current
    val mutedIconTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
    Column {
        entries.forEachIndexed { index, (rawKey, rawVal) ->
            if (index > 0) {
                HorizontalDivider(color = borderCol.copy(alpha = 0.6f))
            }
            val displayLabel = formatFieldLabel(rawKey)
            val upperKey = rawKey.uppercase(Locale.ENGLISH)
            val isSensitive = upperKey.contains("AADHAR") || upperKey.contains("AADHAAR")
            val isEmailRow = (upperKey.contains("EMAIL") || rawVal.contains("@")) && rawVal != "-" && rawVal.contains("@")
            val isPhoneRow = (upperKey.contains("MOBILE") || upperKey.contains("PHONE") || upperKey.contains("CONTACT")) &&
                    rawVal != "-" && rawVal.any { it.isDigit() }
            val isCabinRow = (upperKey.contains("CABIN") || upperKey.contains("OFFICE") || upperKey.contains("ROOM")) &&
                    rawVal != "-" && rawVal.isNotBlank()

            val displayValue = if (isSensitive && !showSensitiveIds && rawVal.length >= 4) {
                "••••••••" + rawVal.takeLast(4)
            } else {
                rawVal
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = rawVal != "-" && rawVal.isNotBlank()) {
                        when {
                            isEmailRow -> {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:${rawVal.trim()}".toUri()))
                                } catch (_: Exception) {
                                    onCopyValue(displayLabel, rawVal)
                                }
                            }
                            isPhoneRow -> {
                                try {
                                    val cleanTel = rawVal.filter { it.isDigit() || it == '+' }
                                    context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$cleanTel".toUri()))
                                } catch (_: Exception) {
                                    onCopyValue(displayLabel, rawVal)
                                }
                            }
                            isCabinRow -> {
                                try {
                                    val q = android.net.Uri.encode("VIT-AP ${rawVal.trim()}")
                                    context.startActivity(Intent(Intent.ACTION_VIEW, "geo:0,0?q=$q".toUri()))
                                } catch (_: Exception) {
                                    onCopyValue(displayLabel, rawVal)
                                }
                            }
                            else -> onCopyValue(displayLabel, rawVal)
                        }
                    }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = displayLabel,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.42f).padding(end = 8.dp)
                )
                Row(
                    modifier = Modifier.weight(0.58f),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = displayValue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isEmailRow || isPhoneRow || isCabinRow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSensitive) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = if (showSensitiveIds) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showSensitiveIds) "Hide ID" else "Show ID",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp).clickable { onToggleSensitive() }
                        )
                    } else if (rawVal != "-" && rawVal.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy",
                            tint = mutedIconTint,
                            modifier = Modifier.size(14.dp).clickable { onCopyValue(displayLabel, rawVal) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilePhotoViewerDialog(
    title: String,
    imageBitmap: ImageBitmap,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (scale <= 1.05f) onDismiss() },
                        onDoubleTap = {
                            if (scale > 1f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            if (newScale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                )
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}