/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evidencerecorder.app.BuildConfig
import com.evidencerecorder.app.R
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.ui.MainViewModel
import com.evidencerecorder.app.ui.components.DeviceSpecFormatter
import com.evidencerecorder.app.ui.components.tactileClick
import com.evidencerecorder.app.ui.theme.AppTheme

/**
 * Dedicated full-screen About view opened from Settings -> About, with Back navigation.
 * Release-channel aware (GitHub vs F-Droid vs Google Play), zero hardcoded changelog clutter,
 * and clickable "Made with ♥ by Jinsu J" creator link.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors
    val encoderReport by viewModel.encoderReport.collectAsStateWithLifecycle()

    var showLegalSheet by remember { mutableStateOf(false) }

    val appIconBitmap = remember(context) {
        runCatching {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)?.toBitmap(144, 144)?.asImageBitmap()
        }.getOrNull()
    }

    val glassBorder = Brush.verticalGradient(listOf(semantics.glassBorderTop, semantics.glassBorderBottom))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Back Navigation Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.onBackground
                )
            }
            Text(
                text = "About",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Hero App Identity Card
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, glassBorder, RoundedCornerShape(22.dp)),
                    color = colors.surfaceContainerLow,
                    shape = RoundedCornerShape(22.dp),
                    tonalElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (appIconBitmap != null) {
                            Image(
                                bitmap = appIconBitmap,
                                contentDescription = AppBranding.APP_SHORT_NAME,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, glassBorder, CircleShape)
                            )
                        }
                        Text(
                            text = AppBranding.APP_FULL_NAME,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = colors.primaryContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                color = colors.surfaceContainerHigh,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = BuildConfig.DIST_CHANNEL,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = AppBranding.SHORT_DESCRIPTION,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. Clickable "Made with ♥ by Jinsu J" Creator Card
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, glassBorder, RoundedCornerShape(20.dp))
                        .tactileClick { openExternalBrowser(context, AppBranding.GITHUB_PROFILE_URL) },
                    color = colors.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(semantics.heartPink.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = semantics.heartPink,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = AppBranding.MADE_WITH_LOVE_BY,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = "github.com/jinsu-2005",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.primary
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open GitHub profile",
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 3. Release-Channel Aware Updates, Website, Issues & License Card
            item {
                val updatesTitle = when {
                    BuildConfig.SHOW_GITHUB_UPDATER -> "Updates & Changelog"
                    BuildConfig.DIST_CHANNEL == "F-Droid" -> "Changelog on GitHub"
                    else -> "Release Notes on GitHub"
                }
                val updatesSub = when {
                    BuildConfig.SHOW_GITHUB_UPDATER -> "Check latest GitHub Releases"
                    BuildConfig.DIST_CHANNEL == "F-Droid" -> "App updates managed by F-Droid"
                    else -> "App updates managed by Google Play"
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, glassBorder, RoundedCornerShape(20.dp)),
                    color = colors.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column {
                        AboutActionRow(
                            icon = Icons.Rounded.SystemUpdate,
                            title = updatesTitle,
                            subtitle = updatesSub,
                            onClick = { openExternalBrowser(context, AppBranding.GITHUB_RELEASES_URL) }
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        AboutActionRow(
                            icon = Icons.Rounded.Language,
                            title = "Official Website",
                            subtitle = "jinsu-2005.github.io/BGAV",
                            onClick = { openExternalBrowser(context, AppBranding.GITHUB_PAGES_URL) }
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        AboutActionRow(
                            icon = Icons.Rounded.BugReport,
                            title = "Report Bug / Request Feature",
                            subtitle = "GitHub Issues",
                            onClick = { openExternalBrowser(context, AppBranding.GITHUB_ISSUES_URL) }
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        AboutActionRow(
                            icon = Icons.Rounded.Code,
                            title = "Source Code",
                            subtitle = "GitHub Repository (GPL-3.0)",
                            onClick = { openExternalBrowser(context, AppBranding.GITHUB_REPO_URL) }
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        AboutActionRow(
                            icon = Icons.Rounded.VerifiedUser,
                            title = "License & Creator Rights",
                            subtitle = "${AppBranding.LICENSE_NAME} • ${AppBranding.COPYRIGHT_NOTICE}",
                            showChevron = true,
                            onClick = { showLegalSheet = true }
                        )
                    }
                }
            }

            // 4. Compact Hardware & Offline Verification Specs
            item {
                val hwCodec = when {
                    encoderReport?.hasHardwareHevc == true -> "HEVC (${encoderReport?.hevcEncoderName})"
                    encoderReport?.hasHardwareAvc == true -> "H.264 (${encoderReport?.avcEncoderName})"
                    else -> "H.264 Hardware"
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, glassBorder, RoundedCornerShape(20.dp)),
                    color = colors.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null
                        val deviceLabel = "${DeviceSpecFormatter.formatDeviceDisplayName(Build.MANUFACTURER, Build.MODEL)} (${Build.DEVICE})"
                        val chipsetLabel = DeviceSpecFormatter.formatChipsetAndAbi(socModel, Build.SUPPORTED_ABIS.firstOrNull())
                        val androidLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • ${Build.DISPLAY}"

                        AboutSpecRow("Network", "Zero Internet • 100% Offline", semantics.verifiedGreen)
                        AboutSpecRow("Encoder", hwCodec)
                        AboutSpecRow("Device", deviceLabel)
                        AboutSpecRow("Chipset", chipsetLabel)
                        AboutSpecRow("Android", androidLabel)
                        Spacer(modifier = Modifier.height(2.dp))
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("BGAV Debug Specs", viewModel.buildDeviceDebugInfoText()))
                                viewModel.postUiMessage("Debug specs copied")
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy Device Specs")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    if (showLegalSheet) {
        val legalSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showLegalSheet = false },
            sheetState = legalSheetState,
            containerColor = colors.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "License & Creator Rights",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface
                )
                LegalNoticeCard("Original Creator & Copyright", AppBranding.COPYRIGHT_NOTICE)
                LegalNoticeCard("Fork Attribution (GPLv3 §5d & §7b)", AppBranding.SECTION_7B_ATTRIBUTION_RULE)
                LegalNoticeCard("Brand & Trademark (GPLv3 §7e)", AppBranding.TRADEMARK_NOTICE)
                LegalNoticeCard(
                    "Open-Source Libraries (Apache-2.0)",
                    "• AndroidX Core, Lifecycle, Activity Compose & DataStore\n• Jetpack Compose & Material 3\n• AndroidX Media3 (Muxer, Container, ExoPlayer & UI)\n• Kotlin Standard Library & Coroutines"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { openExternalBrowser(context, AppBranding.GITHUB_LICENSE_URL) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("GPLv3 Text") }
                    FilledTonalButton(
                        onClick = { openExternalBrowser(context, AppBranding.GITHUB_CONTRIBUTING_URL) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Contribute") }
                }
            }
        }
    }
}

@Composable
private fun LegalNoticeCard(heading: String, body: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(heading, style = MaterialTheme.typography.labelMedium, color = colors.primary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun AboutActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    showChevron: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Icon(
            imageVector = if (showChevron) Icons.Rounded.ChevronRight else Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(if (showChevron) 20.dp else 16.dp)
        )
    }
}

@Composable
private fun AboutSpecRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun openExternalBrowser(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
