package dev.antigravity.fidokey.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fidokey.R
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AboutScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val style = LocalFidoStyle.current
    val primaryColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
    val onSurfaceColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
    val secondaryColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.onSurfaceVariant

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    AdaptiveScaffold(
        title = stringResource(R.string.title_about),
        smallTopBar = true,
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier.padding(start = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = onSurfaceColor,
                )
            }
        },
    ) { innerPadding, _, scrollModifier ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(scrollModifier),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            item {
                AdaptiveCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(20.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF0D1B3E), Color(0xFF1E40AF), Color(0xFF3482FF)),
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.about_app_title),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = onSurfaceColor,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.about_version_line),
                            fontSize = 13.sp,
                            color = secondaryColor,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.about_desc),
                            fontSize = 13.sp,
                            color = secondaryColor,
                        )
                    }
                }
            }

            item {
                AdaptiveSectionTitle(stringResource(R.string.about_section_maintainer))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.avatar_author),
                            contentDescription = "Nya White Avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, primaryColor.copy(alpha = 0.5f), CircleShape),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "Nya White",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = onSurfaceColor,
                            )
                            Text(
                                text = stringResource(R.string.about_role_maintainer),
                                fontSize = 13.sp,
                                color = secondaryColor,
                            )
                        }
                    }
                    AdaptiveDivider()
                    AdaptiveArrowRow(
                        title = stringResource(R.string.about_github),
                        summary = "https://github.com/WhiteNya",
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = { openUrl("https://github.com/WhiteNya") },
                    )
                    AdaptiveDivider()
                    AdaptiveArrowRow(
                        title = stringResource(R.string.about_telegram),
                        summary = "@WhiteNya918 · t.me/WhiteNya918",
                        leftAction = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = { openUrl("https://t.me/WhiteNya918") },
                    )
                }
            }

            item {
                AdaptiveSectionTitle(stringResource(R.string.about_section_ai))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    AdaptiveInfoRow(
                        title = "Google Antigravity · Gemini",
                        summary = stringResource(R.string.about_ai_desc),
                        leftAction = {
                            Box(
                                modifier = Modifier
                                    .padding(end = 16.dp)
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(primaryColor.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = primaryColor,
                                )
                            }
                        },
                    )
                }
            }

            item {
                AdaptiveSectionTitle(stringResource(R.string.about_section_repo))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    AdaptiveArrowRow(
                        title = stringResource(R.string.about_repo_title),
                        summary = "github.com/WhiteNya/android-fido-key",
                        onClick = { openUrl("https://github.com/WhiteNya/android-fido-key") },
                    )
                }
            }
        }
    }
}
