package com.vtop.ui.screens.sub

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.ArrowDownToLine
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import com.vtop.BuildConfig
import com.vtop.utils.UpdateInfo
import com.vtop.utils.UpdateManager

@Composable
fun UpdateSubView(
    info: UpdateInfo,
    autoStartDownload: Boolean = false,
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }

    val context = LocalContext.current
    var isDownloading by remember { mutableStateOf(false) }

    LaunchedEffect(autoStartDownload, info.latestVersion) {
        if (autoStartDownload && !isDownloading) {
            isDownloading = true
            UpdateManager.downloadAndInstallUpdate(
                context = context,
                downloadUrl = info.downloadUrl,
                version = info.latestVersion
            )
            onDismiss()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Update Available",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME} → v${info.latestVersion}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))

        // Scrollable Release Notes
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = info.releaseTitle.ifBlank { "Version ${info.latestVersion}" },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "A new version of the VTOP app is ready to download and install.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }

            if (info.features.isNotEmpty()) {
                ReleaseNotesSection(
                    title = "✨ Features",
                    accentColor = MaterialTheme.colorScheme.primary,
                    items = info.features
                )
            }

            if (info.fixes.isNotEmpty()) {
                ReleaseNotesSection(
                    title = "🛠 Fixes",
                    accentColor = Color(0xFF10B981),
                    items = info.fixes
                )
            }

            if (info.important.isNotEmpty()) {
                ReleaseNotesSection(
                    title = "📢 Important",
                    accentColor = MaterialTheme.colorScheme.error,
                    items = info.important
                )
            }

            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))
                    context.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Lucide.ExternalLink, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("View Release Notes on GitHub", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // Pinned Bottom Action Bar
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Download Later", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = {
                    isDownloading = true
                    UpdateManager.downloadAndInstallUpdate(
                        context = context,
                        downloadUrl = info.downloadUrl,
                        version = info.latestVersion
                    )
                    onDismiss()
                },
                enabled = !isDownloading,
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Lucide.ArrowDownToLine, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isDownloading) "Downloading..." else "Download Now", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ReleaseNotesSection(
    title: String,
    accentColor: Color,
    items: List<String>
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val issueRegex = remember { Regex("""#(\d+)""") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                color = accentColor,
                letterSpacing = 0.5.sp
            )
            items.forEach { note ->
                val annotatedNote = remember(note, linkColor) {
                    androidx.compose.ui.text.buildAnnotatedString {
                        var lastIndex = 0
                        for (match in issueRegex.findAll(note)) {
                            append(note.substring(lastIndex, match.range.first))
                            val number = match.groupValues[1]
                            pushLink(
                                androidx.compose.ui.text.LinkAnnotation.Url(
                                    url = "https://github.com/vrmanideep/vtop-app/pull/$number",
                                    styles = androidx.compose.ui.text.TextLinkStyles(
                                        style = androidx.compose.ui.text.SpanStyle(
                                            color = linkColor,
                                            fontWeight = FontWeight.Bold,
                                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                                        )
                                    )
                                )
                            )
                            append(match.value)
                            pop()
                            lastIndex = match.range.last + 1
                        }
                        if (lastIndex < note.length) {
                            append(note.substring(lastIndex))
                        }
                    }
                }

                Row(verticalAlignment = Alignment.Top) {
                    Text("•", color = accentColor, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
                    Text(
                        text = annotatedNote,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 19.sp
                    )
                }
            }
        }
    }
}