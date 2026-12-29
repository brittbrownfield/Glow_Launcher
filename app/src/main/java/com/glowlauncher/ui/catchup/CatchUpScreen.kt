package com.glowlauncher.ui.catchup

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.domain.CatchUpClassifier
import com.glowlauncher.model.CatchUpCategory
import com.glowlauncher.model.CatchUpItem
import com.glowlauncher.model.NewsArticle
import com.glowlauncher.ui.components.GlowBottomSheetPanel
import com.glowlauncher.ui.home.LauncherUiState

@Composable
fun CatchUpScreen(
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    onSelectCategory: (CatchUpCategory) -> Unit,
    onOpenItem: (CatchUpItem) -> Unit,
    onMarkCaughtUp: (String) -> Unit,
    onMarkAllCaughtUp: (CatchUpCategory) -> Unit,
    onOpenArticle: (NewsArticle) -> Unit,
    onRefreshNews: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedCategory = uiState.catchUpCategory
    val nowMs = remember(uiState.catchUpItems, uiState.news.lastUpdatedMs) { System.currentTimeMillis() }

    val panelGlowColor = remember(selectedCategory, uiState.catchUpSummary, uiState.glowColorsByPackage) {
        when (selectedCategory) {
            CatchUpCategory.WORK -> Color(0xFF818CF8)
            CatchUpCategory.SOCIAL -> Color(0xFFF43F5E)
            CatchUpCategory.NEWS -> Color(0xFF22C55E)
            CatchUpCategory.ALL, CatchUpCategory.OTHER -> {
                val pkg = uiState.catchUpSummary.latestPackageName
                val argb = pkg?.let {
                    uiState.glowColorsByPackage[it] ?: BrandGlowColors.selectGlowColor(it, emptyList())
                } ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                Color(argb)
            }
        }
    }

    val visibleNotifications = remember(uiState.catchUpItems, selectedCategory) {
        val filtered = when (selectedCategory) {
            CatchUpCategory.ALL -> uiState.catchUpItems
            CatchUpCategory.WORK -> uiState.catchUpItems.filter { it.category == CatchUpCategory.WORK }
            CatchUpCategory.SOCIAL -> uiState.catchUpItems.filter { it.category == CatchUpCategory.SOCIAL }
            CatchUpCategory.NEWS -> emptyList()
            CatchUpCategory.OTHER -> uiState.catchUpItems.filter { it.category == CatchUpCategory.OTHER }
        }
        filtered.sortedWith(compareBy<CatchUpItem> { it.isCaughtUp }.thenByDescending { it.timestampMs })
    }

    val unreadInCurrentView = remember(visibleNotifications) {
        visibleNotifications.count { !it.isCaughtUp }
    }

    val showNews = selectedCategory == CatchUpCategory.ALL || selectedCategory == CatchUpCategory.NEWS
    val visibleArticles = if (showNews) {
        if (selectedCategory == CatchUpCategory.ALL) uiState.news.articles.take(8) else uiState.news.articles
    } else {
        emptyList()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        GlowBottomSheetPanel(
            glowColorProvider = { panelGlowColor },
            topCornerRadius = 30.dp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Catch Up",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    val subtitle = buildSummaryLine(uiState.catchUpSummary.workUnread, uiState.catchUpSummary.socialUnread, uiState.catchUpSummary.otherUnread)
                    Text(
                        text = subtitle,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable(onClick = onRefreshNews),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh news",
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (unreadInCurrentView > 0 && selectedCategory != CatchUpCategory.NEWS) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(panelGlowColor.copy(alpha = 0.24f))
                                .border(1.dp, panelGlowColor.copy(alpha = 0.65f), CircleShape)
                                .clickable { onMarkAllCaughtUp(selectedCategory) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Mark all caught up",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Clear",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Category Filter Tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CatchUpTabPill(
                    label = "All",
                    count = uiState.catchUpSummary.totalUnread,
                    selected = selectedCategory == CatchUpCategory.ALL,
                    accent = panelGlowColor,
                    onClick = { onSelectCategory(CatchUpCategory.ALL) },
                    modifier = Modifier.weight(1f)
                )
                CatchUpTabPill(
                    label = "Work",
                    count = uiState.catchUpSummary.workUnread,
                    selected = selectedCategory == CatchUpCategory.WORK,
                    accent = Color(0xFF818CF8),
                    onClick = { onSelectCategory(CatchUpCategory.WORK) },
                    modifier = Modifier.weight(1f)
                )
                CatchUpTabPill(
                    label = "Social",
                    count = uiState.catchUpSummary.socialUnread,
                    selected = selectedCategory == CatchUpCategory.SOCIAL,
                    accent = Color(0xFFF43F5E),
                    onClick = { onSelectCategory(CatchUpCategory.SOCIAL) },
                    modifier = Modifier.weight(1f)
                )
                CatchUpTabPill(
                    label = "News",
                    count = 0,
                    selected = selectedCategory == CatchUpCategory.NEWS,
                    accent = Color(0xFF22C55E),
                    onClick = { onSelectCategory(CatchUpCategory.NEWS) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))

            // Scrollable Catch Up Feed
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                if (!uiState.permissions.notificationAccessEnabled && selectedCategory != CatchUpCategory.NEWS) {
                    item(key = "notif_setup_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.09f))
                                .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connect Teams, Email & Social",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Enable Notification Access to collect a private 24h digest on-device.",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 11.5.sp
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Enable",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0xFF818CF8).copy(alpha = 0.45f))
                                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                                    .clickable(onClick = onOpenNotificationAccess)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (visibleNotifications.isNotEmpty()) {
                    item(key = "section_messages") {
                        Text(
                            text = when (selectedCategory) {
                                CatchUpCategory.WORK -> "WORK & EMAIL"
                                CatchUpCategory.SOCIAL -> "MESSAGES & SOCIAL"
                                else -> "RECENT ACTIVITY (24H)"
                            },
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                    }

                    items(
                        items = visibleNotifications,
                        key = { "notif_${it.id}" },
                        contentType = { "notif_card" }
                    ) { item ->
                        val appEntry = uiState.allApps.firstOrNull { it.packageName == item.packageName }
                        val iconBitmap = appEntry?.let { iconProvider(it.key) }
                        val glowColor = Color(
                            uiState.glowColorsByPackage[item.packageName]
                                ?: BrandGlowColors.selectGlowColor(item.packageName, emptyList())
                        )
                        CatchUpNotificationCard(
                            item = item,
                            iconBitmap = iconBitmap,
                            glowColor = glowColor,
                            relativeTime = CatchUpClassifier.formatRelativeTime(item.timestampMs, nowMs),
                            onOpen = { onOpenItem(item) },
                            onMarkCaughtUp = { onMarkCaughtUp(item.id) }
                        )
                    }
                }

                if (showNews) {
                    item(key = "section_news") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (visibleNotifications.isNotEmpty()) 6.dp else 0.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (uiState.news.isLoading) "NEWS · UPDATING…" else "NEWS HEADLINES",
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }

                    if (visibleArticles.isEmpty()) {
                        item(key = "news_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .padding(vertical = 20.dp, horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (uiState.news.isLoading) {
                                        "Loading fresh headlines…"
                                    } else {
                                        uiState.news.errorMessage ?: "Tap refresh to load headlines"
                                    },
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    } else {
                        items(
                            items = visibleArticles,
                            key = { "news_${it.id}" },
                            contentType = { "news_card" }
                        ) { article ->
                            NewsArticleCard(
                                article = article,
                                relativeTime = CatchUpClassifier.formatRelativeTime(article.publishedAtMs, nowMs),
                                onOpen = { onOpenArticle(article) }
                            )
                        }
                    }
                }

                if (visibleNotifications.isEmpty() && visibleArticles.isEmpty() && !uiState.news.isLoading) {
                    item(key = "all_caught_up_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 42.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "You're all caught up",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "New Teams, Email & Social alerts will appear here.",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatchUpTabPill(
    label: String,
    count: Int,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) accent.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.08f))
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.18f),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (count > 0) "$label $count" else label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun CatchUpNotificationCard(
    item: CatchUpItem,
    iconBitmap: ImageBitmap?,
    glowColor: Color,
    relativeTime: String,
    onOpen: () -> Unit,
    onMarkCaughtUp: () -> Unit
) {
    val cardAlpha = if (item.isCaughtUp) 0.55f else 1f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = if (item.isCaughtUp) 0.05f else 0.10f))
            .border(
                width = 1.dp,
                color = if (item.isCaughtUp) Color.White.copy(alpha = 0.10f) else glowColor.copy(alpha = 0.42f),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(glowColor.copy(alpha = 0.25f))
                .border(1.dp, glowColor.copy(alpha = 0.65f * cardAlpha), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = item.appLabel,
                    contentScale = ContentScale.Crop,
                    alpha = cardAlpha,
                    modifier = Modifier.size(38.dp)
                )
            } else {
                Text(
                    text = item.appLabel.take(1).uppercase(),
                    color = Color.White.copy(alpha = cardAlpha),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.appLabel,
                    color = glowColor.copy(alpha = 0.95f * cardAlpha),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (relativeTime.isNotEmpty()) {
                    Text(
                        text = relativeTime,
                        color = Color.White.copy(alpha = 0.50f * cardAlpha),
                        fontSize = 10.5.sp
                    )
                }
            }
            Text(
                text = item.title,
                color = Color.White.copy(alpha = 0.96f * cardAlpha),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.body.isNotBlank()) {
                Text(
                    text = item.body,
                    color = Color.White.copy(alpha = 0.72f * cardAlpha),
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!item.isCaughtUp) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(onClick = onMarkCaughtUp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Mark caught up",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun NewsArticleCard(
    article: NewsArticle,
    relativeTime: String,
    onOpen: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = article.sourceName.uppercase(),
                color = Color(0xFF4ADE80),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )
            if (relativeTime.isNotEmpty()) {
                Text(
                    text = relativeTime,
                    color = Color.White.copy(alpha = 0.50f),
                    fontSize = 10.5.sp
                )
            }
        }
        Text(
            text = article.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (article.summary.isNotBlank()) {
            Text(
                text = article.summary,
                color = Color.White.copy(alpha = 0.70f),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun buildSummaryLine(work: Int, social: Int, other: Int): String {
    val parts = buildList {
        if (work > 0) add("$work Work")
        if (social > 0) add("$social Social")
        if (other > 0) add("$other Other")
    }
    return if (parts.isEmpty()) "All caught up · Live news ready" else parts.joinToString(" · ")
}
