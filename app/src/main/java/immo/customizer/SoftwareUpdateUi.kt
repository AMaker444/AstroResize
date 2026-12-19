package immo.customizer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import astro.resize.R
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import java.io.File

@Composable
internal fun HomeUpdateNotificationCard(
    colors: SettingsColors,
    release: ReleaseUpdateInfo,
    onOpenUpdatePage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val surfaceTint = if (colors.dark) colors.accent.copy(alpha = 0.16f) else colors.accent.copy(alpha = 0.10f)
    val highlight = release.changelogLines.firstOrNull()
        ?: stringResource(R.string.update_home_default_summary)

    Box(
        Modifier
            .fillMaxWidth()
            .couiPressScale(interactionSource = interaction, enabled = true)
            .clip(SquircleShape(colors.cardCorner))
            .background(colors.card)
            .background(Brush.horizontalGradient(listOf(surfaceTint, Color.Transparent)))
            .border(1.dp, colors.accent.copy(alpha = 0.34f), SquircleShape(colors.cardCorner))
            .clickable(interactionSource = interaction, indication = null, onClick = onOpenUpdatePage)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(SquircleShape(13.dp))
                        .background(colors.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh_restart),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.accent,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.update_home_banner_title),
                            color = colors.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(colors.accent)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = release.versionLabel,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        text = highlight,
                        color = colors.secondary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.canvas.copy(alpha = 0.85f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("×", color = colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.update_home_banner_cta),
                    color = colors.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    painter = painterResource(R.drawable.coui_btn_next_normal),
                    contentDescription = null,
                    modifier = Modifier.width(10.dp).height(18.dp),
                    tint = colors.accent,
                )
            }
        }
    }
}

@Composable
internal fun SoftwareUpdatePageContent(
    colors: SettingsColors,
    installedVersion: String,
    state: SoftwareUpdateState,
    onCheckUpdates: () -> Unit,
    onDownloadAndInstall: (ReleaseUpdateInfo) -> Unit,
    onInstallReadyApk: (File) -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
) {
    val checkStatus = state.checkStatus
    val downloadStatus = state.downloadStatus
    val activeRelease: ReleaseUpdateInfo? = when (checkStatus) {
        is UpdateCheckStatus.Available -> checkStatus.release
        is UpdateCheckStatus.UpToDate -> checkStatus.latest
        else -> null
    }
    val hasNewUpdate = checkStatus is UpdateCheckStatus.Available
    val checking = checkStatus is UpdateCheckStatus.Checking

    // 1. Original AstroResize COUI 17 Hero Stage Card
    Box(
        Modifier
            .fillMaxWidth()
            .clip(SquircleShape(colors.cardCorner))
            .background(colors.card),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(216.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            colors.accent.copy(alpha = if (hasNewUpdate) 0.24f else 0.12f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(78.dp)
                    .clip(SquircleShape(22.dp))
                    .border(
                        width = if (hasNewUpdate) 2.dp else 1.dp,
                        color = if (hasNewUpdate) colors.accent.copy(alpha = 0.65f) else colors.divider,
                        shape = SquircleShape(22.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_astroresize_background),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(78.dp),
                )
                Image(
                    painter = painterResource(R.drawable.ic_astroresize_foreground),
                    contentDescription = stringResource(R.string.customizer_name),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(74.dp),
                )
            }

            if (checking) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InfiniteProgressIndicator(size = 18.dp, color = colors.accent)
                    Text(
                        text = stringResource(R.string.update_status_checking),
                        color = colors.primary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                val headline = when (checkStatus) {
                    is UpdateCheckStatus.Available -> stringResource(R.string.update_status_available)
                    is UpdateCheckStatus.UpToDate -> stringResource(R.string.update_status_up_to_date)
                    is UpdateCheckStatus.Error -> stringResource(R.string.update_status_error)
                    else -> stringResource(R.string.update_status_idle)
                }
                Text(
                    text = headline,
                    color = colors.primary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(colors.canvas)
                        .padding(horizontal = 11.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = installedVersion,
                        color = colors.secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (hasNewUpdate && activeRelease != null) {
                    Text("→", color = colors.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(colors.accent)
                            .padding(horizontal = 11.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = activeRelease.versionLabel,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (checkStatus is UpdateCheckStatus.Error) {
                Text(
                    text = checkStatus.message,
                    color = colors.secondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    // 2. Release Metadata Strip (Version / Date / APK Size)
    if (activeRelease != null) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UpdateMetaChip(
                colors = colors,
                label = stringResource(R.string.update_meta_version),
                value = activeRelease.versionLabel,
                modifier = Modifier.weight(1f),
            )
            UpdateMetaChip(
                colors = colors,
                label = stringResource(R.string.update_meta_date),
                value = activeRelease.publishedDate.ifEmpty { "—" },
                modifier = Modifier.weight(1f),
            )
            UpdateMetaChip(
                colors = colors,
                label = stringResource(R.string.update_meta_size),
                value = SoftwareUpdateManager.formatBytes(activeRelease.apkSizeBytes),
                modifier = Modifier.weight(1f),
            )
        }
    }

    // 3. What's New Card
    if (activeRelease != null) {
        SettingsGroup(
            colors = colors,
            label = stringResource(
                if (hasNewUpdate) R.string.update_whats_new_group else R.string.update_current_notes_group,
            ),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (activeRelease.title.isNotBlank() && activeRelease.title != activeRelease.tagName) {
                    Text(
                        text = activeRelease.title,
                        color = colors.primary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val notes = activeRelease.changelogLines
                if (notes.isEmpty()) {
                    Text(
                        text = stringResource(R.string.update_no_changelog),
                        color = colors.secondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                } else {
                    notes.forEach { bullet ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                Modifier
                                    .padding(top = 7.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent),
                            )
                            Text(
                                text = bullet,
                                color = colors.primary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    // 4. Live Download Progress Card
    AnimatedVisibility(
        visible = downloadStatus is UpdateDownloadStatus.Downloading || downloadStatus is UpdateDownloadStatus.Failed,
        enter = fadeIn(tween(160)) + expandVertically(tween(200)),
        exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
    ) {
        SettingsGroup(colors) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (downloadStatus) {
                    is UpdateDownloadStatus.Downloading -> {
                        val pct = (downloadStatus.progress * 100f).toInt().coerceIn(0, 100)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = stringResource(R.string.update_downloading),
                                color = colors.primary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (downloadStatus.totalBytes > 0L) {
                                    "$pct% · ${SoftwareUpdateManager.formatBytes(downloadStatus.downloadedBytes)} / ${SoftwareUpdateManager.formatBytes(downloadStatus.totalBytes)}"
                                } else {
                                    SoftwareUpdateManager.formatBytes(downloadStatus.downloadedBytes)
                                },
                                color = colors.secondary,
                                fontSize = 12.sp,
                            )
                        }
                        LinearProgressIndicator(
                            progress = if (downloadStatus.totalBytes > 0L) downloadStatus.progress else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is UpdateDownloadStatus.Failed -> {
                        Text(
                            text = stringResource(R.string.update_download_failed, downloadStatus.message),
                            color = colors.scheme.error,
                            fontSize = 13.sp,
                        )
                    }
                    else -> Unit
                }
            }
        }
    }

    // 5. Bottom Update / Check Actions (Official COUI TextButton)
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (hasNewUpdate && activeRelease != null) {
            val readyApk = (downloadStatus as? UpdateDownloadStatus.Ready)
                ?.takeIf { it.tagName == activeRelease.tagName }?.apkFile
            val isDownloading = downloadStatus is UpdateDownloadStatus.Downloading
            TextButton(
                text = when {
                    isDownloading -> stringResource(R.string.update_downloading)
                    readyApk != null -> stringResource(R.string.update_install_now)
                    activeRelease.apkDownloadUrl != null -> stringResource(R.string.update_download_now)
                    else -> stringResource(R.string.update_open_github)
                },
                onClick = {
                    when {
                        readyApk != null -> onInstallReadyApk(readyApk)
                        activeRelease.apkDownloadUrl != null -> onDownloadAndInstall(activeRelease)
                        else -> onOpenReleaseUrl(activeRelease.htmlUrl)
                    }
                },
                enabled = !isDownloading,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
            if (readyApk == null && !isDownloading && activeRelease.apkDownloadUrl != null) {
                TextButton(
                    text = stringResource(R.string.update_check_now),
                    onClick = onCheckUpdates,
                    enabled = !checking,
                    colors = ButtonDefaults.textButtonColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            TextButton(
                text = if (checking) {
                    stringResource(R.string.update_status_checking)
                } else {
                    stringResource(R.string.update_check_now)
                },
                onClick = onCheckUpdates,
                enabled = !checking,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.update_open_github),
                onClick = { onOpenReleaseUrl(activeRelease?.htmlUrl ?: SoftwareUpdateManager.RELEASES_WEB_URL) },
                colors = ButtonDefaults.textButtonColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun UpdateMetaChip(
    colors: SettingsColors,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(SquircleShape(18.dp))
            .background(colors.card)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(text = label, color = colors.secondary, fontSize = 11.sp, maxLines = 1)
        Text(
            text = value,
            color = colors.primary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
