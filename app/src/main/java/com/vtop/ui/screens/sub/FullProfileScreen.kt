@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vtop.core.ProfileRepository
import com.vtop.core.SessionManager
import com.vtop.logic.ProfileParser
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import android.content.Intent
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.AssistChip
import androidx.core.net.toUri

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

@Composable
fun FullProfileScreen(
    profileData: Map<String, Map<String, String>>,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var currentData by remember(profileData) { mutableStateOf(profileData) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showSensitiveIds by remember { mutableStateOf(false) }

    val basic = currentData["basic"].orEmpty()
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
    val studentPhoto = remember(basic["photo_base64"]) {
        decodeBase64ImageBitmap(basic["photo_base64"])
    }
    val proctorPhoto = remember(proctor["photo_base64"]) {
        decodeBase64ImageBitmap(proctor["photo_base64"])
    }

    val sectionExpanded = remember {
        mutableStateMapOf(
            "personal" to true,
            "current_address" to true,
            "permanent_address" to false,
            "education" to true,
            "family" to true,
            "father" to true,
            "mother" to true,
            "proctor" to true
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Student Profile",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = regNo,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { refreshFullProfile() },
                enabled = !isRefreshing
            ) {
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
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (studentPhoto != null) {
                                Image(
                                    bitmap = studentPhoto,
                                    contentDescription = "Student Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f), CircleShape)
                                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = studentName.firstOrNull()?.uppercase() ?: "S",
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = studentName,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = regNo,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (vitEmail != "-") {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = vitEmail,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = program,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = school,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (personal.isNotEmpty()) {
                item(key = "sec_personal") {
                    ProfileDetailSectionCard(
                        title = "Personal Information",
                        entries = personal.toList(),
                        expanded = sectionExpanded["personal"] ?: true,
                        onToggleExpand = { sectionExpanded["personal"] = !(sectionExpanded["personal"] ?: true) },
                        showSensitiveIds = showSensitiveIds,
                        onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                        onCopyValue = { label, value -> copyToSystemClipboard(context, label, value) }
                    )
                }
            }

            if (currentAddress.isNotEmpty()) {
                item(key = "sec_curr_addr") {
                    ProfileDetailSectionCard(
                        title = "Current Address",
                        entries = currentAddress.toList(),
                        expanded = sectionExpanded["current_address"] ?: true,
                        onToggleExpand = { sectionExpanded["current_address"] = !(sectionExpanded["current_address"] ?: true) },
                        showSensitiveIds = showSensitiveIds,
                        onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                        onCopyValue = { label, value -> copyToSystemClipboard(context, label, value) }
                    )
                }
            }

            if (permanentAddress.isNotEmpty()) {
                item(key = "sec_perm_addr") {
                    ProfileDetailSectionCard(
                        title = "Permanent Address",
                        entries = permanentAddress.toList(),
                        expanded = sectionExpanded["permanent_address"] ?: false,
                        onToggleExpand = { sectionExpanded["permanent_address"] = !(sectionExpanded["permanent_address"] ?: false) },
                        showSensitiveIds = showSensitiveIds,
                        onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                        onCopyValue = { label, value -> copyToSystemClipboard(context, label, value) }
                    )
                }
            }

            if (education.isNotEmpty()) {
                item(key = "sec_education") {
                    ProfileDetailSectionCard(
                        title = "Educational Information",
                        entries = education.toList(),
                        expanded = sectionExpanded["education"] ?: true,
                        onToggleExpand = { sectionExpanded["education"] = !(sectionExpanded["education"] ?: true) },
                        showSensitiveIds = showSensitiveIds,
                        onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                        onCopyValue = { label, value -> copyToSystemClipboard(context, label, value) }
                    )
                }
            }

            if (family.isNotEmpty()) {
                item(key = "sec_family") {
                    ProfileDetailSectionCard(
                        title = "Family Information",
                        entries = family.toList(),
                        expanded = sectionExpanded["family"] ?: true,
                        onToggleExpand = { sectionExpanded["family"] = !(sectionExpanded["family"] ?: true) },
                        showSensitiveIds = showSensitiveIds,
                        onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                        onCopyValue = { label, value -> copyToSystemClipboard(context, label, value) }
                    )
                }
            }

            if (father.isNotEmpty()) {
                item(key = "sec_father") {
                    ProfileDetailSectionCard(
                        title = "Father Details",
                        entries = father.toList(),
                        expanded = sectionExpanded["father"] ?: true,
                        onToggleExpand = { sectionExpanded["father"] = !(sectionExpanded["father"] ?: true) },
                        showSensitiveIds = showSensitiveIds,
                        onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                        onCopyValue = { label, value -> copyToSystemClipboard(context, label, value) }
                    )
                }
            }

            if (mother.isNotEmpty()) {
                item(key = "sec_mother") {
                    ProfileDetailSectionCard(
                        title = "Mother Details",
                        entries = mother.toList(),
                        expanded = sectionExpanded["mother"] ?: true,
                        onToggleExpand = { sectionExpanded["mother"] = !(sectionExpanded["mother"] ?: true) },
                        showSensitiveIds = showSensitiveIds,
                        onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                        onCopyValue = { label, value -> copyToSystemClipboard(context, label, value) }
                    )
                }
            }

            if (proctor.isNotEmpty()) {
                item(key = "sec_proctor") {
                    val legacyDupes = setOf("Faculty ID", "Name", "Email", "Mobile", "Cabin", "photo_base64")
                    val hasFullKeys = proctor.keys.any { it == it.uppercase(Locale.ENGLISH) && it.length > 2 }
                    val proctorEntries = proctor.toList().filter { (k, _) ->
                        if (hasFullKeys) !legacyDupes.contains(k) else k != "photo_base64"
                    }
                    ProfileDetailSectionCard(
                        title = "Proctor Information",
                        entries = proctorEntries,
                        expanded = sectionExpanded["proctor"] ?: true,
                        onToggleExpand = { sectionExpanded["proctor"] = !(sectionExpanded["proctor"] ?: true) },
                        headerAvatar = proctorPhoto,
                        showSensitiveIds = showSensitiveIds,
                        onToggleSensitive = { showSensitiveIds = !showSensitiveIds },
                        onCopyValue = { label, value -> copyToSystemClipboard(context, label, value) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileDetailSectionCard(
    title: String,
    entries: List<Pair<String, String>>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    headerAvatar: ImageBitmap? = null,
    showSensitiveIds: Boolean,
    onToggleSensitive: () -> Unit,
    onCopyValue: (String, String) -> Unit
) {
    val context = LocalContext.current
    val arrowRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "secArrow_$title"
    )

    val proctorEmail = remember(entries) {
        entries.firstOrNull { (k, v) ->
            (k.contains("EMAIL", true) || v.contains("@")) && v != "-" && v.contains("@")
        }?.second?.trim()
    }
    val proctorPhone = remember(entries) {
        entries.firstOrNull { (k, v) ->
            (k.contains("MOBILE", true) || k.contains("PHONE", true) || k.contains("CONTACT", true)) &&
                    v != "-" && v.any { it.isDigit() }
        }?.second?.trim()
    }
    val proctorCabin = remember(entries) {
        entries.firstOrNull { (k, v) ->
            (k.contains("CABIN", true) || k.contains("OFFICE", true) || k.contains("ROOM", true)) &&
                    v != "-" && v.isNotBlank()
        }?.second?.trim()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .clickable { onToggleExpand() }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (headerAvatar != null) {
                        Image(
                            bitmap = headerAvatar,
                            contentDescription = "Proctor Photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape)
                        )
                    }
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(arrowRot)
                )
            }

            if (expanded) {
                if (title.contains("Proctor", ignoreCase = true) &&
                    (proctorEmail != null || proctorPhone != null || proctorCabin != null)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (proctorEmail != null) {
                            AssistChip(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$proctorEmail".toUri()))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                label = { Text("Email", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            )
                        }
                        if (proctorPhone != null) {
                            AssistChip(
                                onClick = {
                                    try {
                                        val cleanTel = proctorPhone.filter { it.isDigit() || it == '+' }
                                        context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$cleanTel".toUri()))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Unable to open dialer", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                label = { Text("Call", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Outlined.Call, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            )
                        }
                        if (proctorCabin != null) {
                            AssistChip(
                                onClick = {
                                    try {
                                        val q = android.net.Uri.encode("VIT-AP $proctorCabin")
                                        context.startActivity(Intent(Intent.ACTION_VIEW, "geo:0,0?q=$q".toUri()))
                                    } catch (_: Exception) {
                                        onCopyValue("Cabin", proctorCabin)
                                    }
                                },
                                label = { Text("Cabin", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            )
                        }
                    }
                }

                entries.forEach { (rawKey, rawVal) ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.08f))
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
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = displayLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .weight(0.44f)
                                .padding(end = 10.dp)
                        )

                        Row(
                            modifier = Modifier.weight(0.56f),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = displayValue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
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
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onToggleSensitive() }
                                )
                            } else if (rawVal != "-" && rawVal.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Copy",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { onCopyValue(displayLabel, rawVal) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}