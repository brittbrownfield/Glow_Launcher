package com.glowlauncher.ui.catchup

import com.glowlauncher.ui.theme.GlowTheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.drawBehind
import com.glowlauncher.ui.theme.GlowTokens
import com.glowlauncher.service.GlowNotificationService
import com.glowlauncher.data.calendar.CalendarRepository
import com.glowlauncher.data.calendar.CalendarEvent
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.Context
import android.Manifest
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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

    // ---- Calendar: today's (and tomorrow morning's) events at the top of All
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val calendarEvents by CalendarRepository.eventsFlow.collectAsState()
    var calendarGranted by remember { mutableStateOf(CalendarRepository.hasPermission(context)) }
    val calendarPrefs = remember { context.getSharedPreferences("glow_calendar", Context.MODE_PRIVATE) }
    var calendarPromptHidden by remember { mutableStateOf(calendarPrefs.getBoolean("hide_prompt", false)) }
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        calendarGranted = granted
        if (granted) scope.launch { CalendarRepository.refresh(context) }
        else {
            calendarPromptHidden = true
            calendarPrefs.edit().putBoolean("hide_prompt", true).apply()
        }
    }
    val showAgenda = uiState.settings.showCalendar && selectedCategory == CatchUpCategory.ALL
    val agenda = remember(calendarEvents) {
        val now = System.currentTimeMillis()
        calendarEvents.filter { CalendarRepository.isTodayOrTomorrowMorning(it, now) }
    }
    var agendaExpanded by remember { mutableStateOf(false) }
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

    // Read items fold away into a "N read" row at the bottom instead of lingering in the list.
    var showRead by remember { mutableStateOf(false) }
    val readNotifications = remember(visibleNotifications) { visibleNotifications.filter { it.isCaughtUp } }
    // Group by app, apps ordered by their newest unread item.
    val notificationGroups = remember(visibleNotifications, showRead) {
        CatchUpClassifier.groupByApp(if (showRead) visibleNotifications else visibleNotifications.filter { !it.isCaughtUp })
    }
    var expandedApps by remember { mutableStateOf(setOf<String>()) }

    val unreadInCurrentView = remember(visibleNotifications) {
        visibleNotifications.count { !it.isCaughtUp }
    }

    val showNews = selectedCategory == CatchUpCategory.ALL || selectedCategory == CatchUpCategory.NEWS
    // News tab: filter chips per feed/topic. The All tab shows a short mix with a "More news" link.
    var newsFilter by remember { mutableStateOf<String?>(null) }
    val newsFeeds = remember(uiState.news.articles) {
        uiState.news.articles.map { it.feedName.ifEmpty { it.sourceName } }.distinct()
    }
    val visibleArticles = when {
        !showNews -> emptyList()
        selectedCategory == CatchUpCategory.ALL -> mixFeeds(uiState.news.articles).take(5)
        newsFilter != null -> uiState.news.articles.filter { it.feedName.ifEmpty { it.sourceName } == newsFilter }
        else -> mixFeeds(uiState.news.articles)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        GlowBottomSheetPanel(
            glowColorProvider = { panelGlowColor },
            topCornerRadius = 30.dp,
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 16.dp, bottom = 0.dp),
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
                        color = GlowTokens.Ink,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp
                    )
                    val subtitle = buildSummaryLine(uiState.catchUpSummary.workUnread, uiState.catchUpSummary.socialUnread, uiState.catchUpSummary.otherUnread)
                    Text(
                        text = "${java.text.SimpleDateFormat("EEEE", java.util.Locale.getDefault()).format(java.util.Date())} · $subtitle",
                        color = GlowTokens.Ink.copy(alpha = 0.62f),
                        fontSize = 13.sp
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(cardSurface())
                            .clickable(onClick = onRefreshNews),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh news",
                            tint = GlowTokens.Ink.copy(alpha = 0.88f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (visibleNotifications.isNotEmpty() && selectedCategory != CatchUpCategory.NEWS) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GlowTokens.Ink)
                                .clickable {
                                    // First tap marks everything read; once all is read it clears them out.
                                    if (unreadInCurrentView > 0) onMarkAllCaughtUp(selectedCategory)
                                    else GlowNotificationService.dismiss(visibleNotifications.map { it.id })
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Mark all caught up",
                                tint = GlowTokens.InkInverse,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (unreadInCurrentView > 0) "Mark read" else "Clear all",
                                color = GlowTokens.InkInverse,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Category Filter Tabs (scroll sideways when they don't fit)
            val summary = uiState.catchUpSummary
            val newsCount = uiState.news.articles.size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CatchUpTabPill("All", summary.totalUnread, selectedCategory == CatchUpCategory.ALL, panelGlowColor, { onSelectCategory(CatchUpCategory.ALL) })
                CatchUpTabPill("Work", summary.workUnread, selectedCategory == CatchUpCategory.WORK, Color(0xFF818CF8), { onSelectCategory(CatchUpCategory.WORK) })
                CatchUpTabPill("Social", summary.socialUnread, selectedCategory == CatchUpCategory.SOCIAL, Color(0xFFF43F5E), { onSelectCategory(CatchUpCategory.SOCIAL) })
                if (summary.otherUnread > 0 || selectedCategory == CatchUpCategory.OTHER) {
                    CatchUpTabPill("Other", summary.otherUnread, selectedCategory == CatchUpCategory.OTHER, Color(0xFFFFC21A), { onSelectCategory(CatchUpCategory.OTHER) })
                }
                CatchUpTabPill("News", 0, selectedCategory == CatchUpCategory.NEWS, Color(0xFF22C55E), { onSelectCategory(CatchUpCategory.NEWS) })
            }

            Spacer(Modifier.height(12.dp))

            // Scrollable Catch Up Feed
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                // Side room so card glows aren't clipped by the list.
                contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 20.dp)
            ) {
                if (showAgenda && !calendarGranted && !calendarPromptHidden) {
                    item(key = "calendar_prompt") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CardShape)
                                .background(Color(0xFF38BDF8).copy(alpha = 0.10f))
                                .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), CardShape)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("See your day here", color = GlowTokens.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Upcoming meetings and events from your calendar, plus \"in 15 min\" on the home pill.",
                                    color = GlowTokens.Ink.copy(alpha = 0.65f), fontSize = 11.5.sp
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Allow", color = GlowTokens.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(Color(0xFF38BDF8).copy(alpha = 0.5f))
                                        .clickable { calendarPermission.launch(Manifest.permission.READ_CALENDAR) }
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                                Text(
                                    "Not now", color = GlowTokens.Ink.copy(alpha = 0.55f), fontSize = 11.sp,
                                    modifier = Modifier.clip(CircleShape).clickable {
                                        calendarPromptHidden = true
                                        calendarPrefs.edit().putBoolean("hide_prompt", true).apply()
                                    }.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                if (showAgenda && calendarGranted && agenda.isNotEmpty()) {
                    item(key = "section_agenda") {
                        Text(
                            "UP NEXT",
                            color = GlowTokens.Ink.copy(alpha = 0.50f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                        )
                    }
                    val shown = if (agendaExpanded) agenda else agenda.take(3)
                    items(shown, key = { "agenda_${it.eventId}_${it.startMs}" }) { ev ->
                        AgendaCard(ev, nowMs = System.currentTimeMillis()) {
                            runCatching { context.startActivity(CalendarRepository.openIntent(ev)) }
                        }
                    }
                    if (agenda.size > 3) {
                        item(key = "agenda_more") {
                            Text(
                                if (agendaExpanded) "Show less" else "+${agenda.size - 3} more today",
                                color = GlowTokens.Ink.copy(alpha = 0.62f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .clickable { agendaExpanded = !agendaExpanded }
                                    .padding(horizontal = 14.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (!uiState.permissions.notificationAccessEnabled && selectedCategory != CatchUpCategory.NEWS) {
                    item(key = "notif_setup_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CardShape)
                                .background(GlowTokens.Ink.copy(alpha = 0.09f))
                                .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.55f), CardShape)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connect Teams, Email & Social",
                                    color = GlowTokens.Ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Enable Notification Access to collect a private 24h digest on-device.",
                                    color = GlowTokens.Ink.copy(alpha = 0.65f),
                                    fontSize = 11.5.sp
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Enable",
                                color = GlowTokens.Ink,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0xFF818CF8).copy(alpha = 0.45f))
                                    .border(1.dp, GlowTokens.Ink.copy(alpha = 0.45f), CircleShape)
                                    .clickable(onClick = onOpenNotificationAccess)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (visibleNotifications.isNotEmpty()) {
                    if (notificationGroups.isNotEmpty()) item(key = "section_messages") {
                        Text(
                            text = when (selectedCategory) {
                                CatchUpCategory.WORK -> "WORK & EMAIL"
                                CatchUpCategory.SOCIAL -> "MESSAGES & SOCIAL"
                                CatchUpCategory.OTHER -> "OTHER APPS"
                                else -> "NEW"
                            },
                            color = GlowTokens.Ink.copy(alpha = 0.50f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                        )
                    }

                    // One stack per app (Teams, Ring...). Tap "+N more" to fan it out.
                    items(
                        items = notificationGroups,
                        key = { "group_${it.first().packageName}" },
                        contentType = { "notif_group" }
                    ) { group ->
                        val top = group.first()
                        val appEntry = uiState.allApps.firstOrNull { it.packageName == top.packageName }
                        val iconBitmap = appEntry?.let { iconProvider(it.key) }
                        val glowColor = Color(
                            uiState.glowColorsByPackage[top.packageName]
                                ?: BrandGlowColors.selectGlowColor(top.packageName, emptyList())
                        )
                        val expanded = top.packageName in expandedApps
                        val unreadInGroup = group.count { !it.isCaughtUp }

                        Column(
                            modifier = Modifier.animateContentSize(),
                            verticalArrangement = Arrangement.spacedBy(if (expanded) 8.dp else 0.dp)
                        ) {
                            if (group.size > 1 && expanded) {
                                StackHeader(
                                    label = "${top.appLabel} · ${group.size}",
                                    actionLabel = "Show less",
                                    onAction = { expandedApps = expandedApps - top.packageName }
                                )
                            }
                            val shown = if (expanded || group.size == 1) group else listOf(top)
                            shown.forEach { item ->
                                val removeIds = if (!expanded && group.size > 1) group.map { it.id } else listOf(item.id)
                                androidx.compose.runtime.key(item.id) {
                                SwipeToRemove(onRemove = { GlowNotificationService.dismiss(removeIds) }) {
                                CatchUpNotificationCard(
                                    item = item,
                                    iconBitmap = iconBitmap,
                                    glowColor = glowColor,
                                    relativeTime = CatchUpClassifier.formatRelativeTime(item.timestampMs, nowMs),
                                    onOpen = { onOpenItem(item) },
                                    onMarkCaughtUp = {
                                        // On a closed stack the check clears the whole app.
                                        if (!expanded && group.size > 1) {
                                            group.filter { !it.isCaughtUp }.forEach { onMarkCaughtUp(it.id) }
                                        } else {
                                            onMarkCaughtUp(item.id)
                                        }
                                    }
                                )
                                }
                                }
                            }
                            if (group.size > 1 && !expanded) {
                                StackedEdges(glowColor = glowColor, dimmed = unreadInGroup == 0)
                                Text(
                                    text = buildString {
                                        append("+${group.size - 1} more from ${top.appLabel}")
                                        if (unreadInGroup > 1) append(" · $unreadInGroup new")
                                    },
                                    color = GlowTokens.Ink.copy(alpha = 0.62f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { expandedApps = expandedApps + top.packageName }
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (readNotifications.isNotEmpty() && selectedCategory != CatchUpCategory.NEWS) {
                    item(key = "read_toggle") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (showRead) "Hide ${readNotifications.size} read" else "${readNotifications.size} read · Show",
                                color = GlowTokens.Ink.copy(alpha = 0.6f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clip(CircleShape).clickable { showRead = !showRead }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                            Text(
                                text = "Remove read",
                                color = GlowTokens.Ink.copy(alpha = 0.6f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clip(CircleShape)
                                    .background(GlowTokens.Ink.copy(alpha = 0.08f))
                                    .clickable { GlowNotificationService.dismiss(readNotifications.map { it.id }) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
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
                                text = if (uiState.news.isLoading) "TOP STORIES · UPDATING…" else "TOP STORIES",
                                color = GlowTokens.Ink.copy(alpha = 0.50f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                            )
                            if (selectedCategory == CatchUpCategory.ALL && uiState.news.articles.size > visibleArticles.size) {
                                Text(
                                    text = "See all ${uiState.news.articles.size} ›",
                                    color = GlowTokens.accentText(Color(0xFF818CF8)),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .clip(CircleShape)
                                        .clickable { onSelectCategory(CatchUpCategory.NEWS) }
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    if (selectedCategory == CatchUpCategory.NEWS && newsFeeds.size > 1) {
                        item(key = "news_filters") {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                (listOf<String?>(null) + newsFeeds).forEach { feed ->
                                    val selected = newsFilter == feed
                                    Text(
                                        text = feed ?: "All news",
                                        color = if (selected) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.72f),
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (selected) Color(0xFF22C55E).copy(alpha = 0.30f) else GlowTokens.Ink.copy(alpha = 0.08f))
                                            .border(1.dp, if (selected) Color(0xFF22C55E).copy(alpha = 0.8f) else GlowTokens.Ink.copy(alpha = 0.16f), CircleShape)
                                            .clickable { newsFilter = feed }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (visibleArticles.isEmpty()) {
                        item(key = "news_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CardShape)
                                    .background(GlowTokens.Ink.copy(alpha = 0.06f))
                                    .padding(vertical = 20.dp, horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (uiState.news.isLoading) {
                                        "Loading fresh headlines…"
                                    } else {
                                        uiState.news.errorMessage ?: "Tap refresh to load headlines"
                                    },
                                    color = GlowTokens.Ink.copy(alpha = 0.65f),
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    } else {
                        if (selectedCategory == CatchUpCategory.ALL) {
                            item(key = "news_list") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CardShape)
                                        .background(cardSurface())
                                ) {
                                    visibleArticles.forEachIndexed { i, article ->
                                        if (i > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(GlowTokens.Ink.copy(alpha = 0.07f)))
                                        NewsRow(
                                            article = article,
                                            relativeTime = CatchUpClassifier.formatRelativeTime(article.publishedAtMs, nowMs),
                                            showSummary = false,
                                            onOpen = { onOpenArticle(article) }
                                        )
                                    }
                                }
                            }
                        } else {
                            items(
                                items = visibleArticles,
                                key = { "news_${it.id}" },
                                contentType = { "news_card" }
                            ) { article ->
                                Box(Modifier.fillMaxWidth().clip(CardShape).background(cardSurface())) {
                                    NewsRow(
                                        article = article,
                                        relativeTime = CatchUpClassifier.formatRelativeTime(article.publishedAtMs, nowMs),
                                        showSummary = true,
                                        onOpen = { onOpenArticle(article) }
                                    )
                                }
                            }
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
                                    color = GlowTokens.Ink,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "New Teams, Email & Social alerts will appear here.",
                                    color = GlowTokens.Ink.copy(alpha = 0.6f),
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
            .background(if (selected) GlowTokens.Ink else cardSurface())
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!selected && count > 0) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
        }
        Text(
            text = if (count > 0) "$label $count" else label,
            color = if (selected) GlowTokens.InkInverse else GlowTokens.Ink.copy(alpha = 0.78f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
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
    val read = item.isCaughtUp
    val cardAlpha = if (read) 0.55f else 1f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (read) Modifier else Modifier.cardGlow(glowColor))
            .clip(CardShape)
            .background(cardSurface(if (read) 0.6f else 1f))
            .border(
                width = if (read) 0.dp else 1.5.dp,
                color = if (read) Color.Transparent else glowColor.copy(alpha = 0.40f),
                shape = CardShape
            )
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .then(if (read) Modifier else Modifier.cardGlow(glowColor, radius = 12.dp, alpha = 0.55f, corner = 22.dp))
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = item.appLabel,
                    contentScale = ContentScale.Crop,
                    alpha = cardAlpha,
                    modifier = Modifier.size(44.dp)
                )
            } else {
                Text(
                    text = item.appLabel.take(1).uppercase(),
                    color = glowColor,
                    fontSize = 16.sp,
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
                    text = item.appLabel.uppercase(),
                    color = GlowTokens.accentText(glowColor).copy(alpha = cardAlpha),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (relativeTime.isNotEmpty()) {
                    Text(
                        text = relativeTime,
                        color = GlowTokens.Ink.copy(alpha = 0.45f * cardAlpha),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = item.title,
                color = GlowTokens.Ink.copy(alpha = 0.96f * cardAlpha),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val preview = remember(item.body) { CatchUpClassifier.cleanBody(item.body) }
            if (preview.isNotBlank()) {
                Text(
                    text = preview,
                    color = GlowTokens.Ink.copy(alpha = 0.66f * cardAlpha),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!read) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(glowColor.copy(alpha = 0.14f))
                    .clickable(onClick = onMarkCaughtUp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Mark caught up",
                    tint = GlowTokens.accentText(glowColor),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun NewsRow(
    article: NewsArticle,
    relativeTime: String,
    showSummary: Boolean,
    onOpen: () -> Unit
) {
    val dot = remember(article.sourceName) { sourceColor(article.sourceName) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f, fill = false)) {
                Box(Modifier.size(8.dp).cardGlow(dot, radius = 4.dp, alpha = 0.7f, corner = 4.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = buildString {
                        append(article.sourceName)
                        if (article.feedName.isNotEmpty() && !article.feedName.equals(article.sourceName, ignoreCase = true)) {
                            append(" · ${article.feedName}")
                        }
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = GlowTokens.Ink.copy(alpha = 0.62f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (relativeTime.isNotEmpty()) {
                Text(
                    text = relativeTime,
                    color = GlowTokens.Ink.copy(alpha = 0.45f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Text(
            text = article.title,
            color = GlowTokens.Ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 19.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (showSummary && article.summary.isNotBlank()) {
            Text(
                text = article.summary,
                color = GlowTokens.Ink.copy(alpha = 0.62f),
                fontSize = 12.5.sp,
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
    return if (parts.isEmpty()) "All caught up" else parts.joinToString(" · ")
}

/** Two slim card edges peeking out under the top card, so a group reads as a stack. */
@Composable
private fun StackedEdges(glowColor: Color, dimmed: Boolean) {
    val alpha = if (dimmed) 0.5f else 1f
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .height(7.dp)
                .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                .background(cardSurface(0.65f * alpha))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                .background(cardSurface(0.38f * alpha))
        )
    }
}

@Composable
private fun StackHeader(label: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = GlowTokens.Ink.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(
            actionLabel,
            color = GlowTokens.Ink.copy(alpha = 0.85f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(GlowTokens.Ink.copy(alpha = 0.10f))
                .clickable(onClick = onAction)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * Newest first, but no feed gets more than two stories in a row, so one busy topic
 * doesn't bury the rest.
 */
private fun mixFeeds(articles: List<NewsArticle>): List<NewsArticle> {
    val pending = articles.sortedByDescending { it.publishedAtMs }.toMutableList()
    val out = ArrayList<NewsArticle>(pending.size)
    while (pending.isNotEmpty()) {
        val lastTwo = out.takeLast(2).map { it.feedName }
        val idx = pending.indexOfFirst { !(lastTwo.size == 2 && lastTwo.all { f -> f == it.feedName }) }
        out += pending.removeAt(if (idx >= 0) idx else 0)
    }
    return out
}

@Composable
private fun AgendaCard(event: CalendarEvent, nowMs: Long, onOpen: () -> Unit) {
    val color = if (event.colorArgb != 0) Color(event.colorArgb or 0xFF000000.toInt()) else Color(0xFF34D399)
    val ongoing = event.startMs <= nowMs && !event.allDay
    val soon = !ongoing && !event.allDay && event.startMs - nowMs in 0..30L * 60_000L
    val date = remember(event.startMs) { java.util.Date(event.startMs) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cardGlow(color, alpha = if (ongoing || soon) 0.45f else 0.28f)
            .clip(CardShape)
            .background(cardSurface())
            .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.26f), Color.Transparent)))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()).format(date).uppercase(),
                color = GlowTokens.accentText(color), fontSize = 11.sp, fontWeight = FontWeight.Bold
            )
            Text(
                java.text.SimpleDateFormat("d", java.util.Locale.getDefault()).format(date),
                color = GlowTokens.Ink, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold
            )
        }
        Column(Modifier.weight(1f)) {
            Text(event.title, color = GlowTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(CalendarRepository.formatWhen(event, nowMs))
                    if (event.location.isNotBlank()) append(" · ${event.location}")
                },
                color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (soon) {
            Text(
                "in ${((event.startMs - nowMs) + 59_999L) / 60_000L}m",
                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(color).padding(horizontal = 9.dp, vertical = 4.dp)
            )
        } else if (ongoing) {
            Text(
                "NOW", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(color).padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }
    }
}

/** Swipe a card either way to remove it from Catch Up. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToRemove(onRemove: () -> Unit, content: @Composable () -> Unit) {
    val state = androidx.compose.material3.rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value != androidx.compose.material3.SwipeToDismissBoxValue.Settled) {
                onRemove()
                true
            } else false
        },
        positionalThreshold = { total -> total * 0.35f }
    )
    androidx.compose.material3.SwipeToDismissBox(
        state = state,
        backgroundContent = {
            // Cards are see-through glass, so only draw this while a swipe is under way.
            val direction = state.dismissDirection
            if (direction == androidx.compose.material3.SwipeToDismissBoxValue.Settled) return@SwipeToDismissBox
            val toEnd = direction == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CardShape)
                    .background(Color(0xFFEF4444).copy(alpha = 0.22f))
                    .padding(horizontal = 20.dp),
                contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Text(if (toEnd) "🗑  Remove" else "Remove  🗑", color = GlowTokens.Ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    ) { content() }
}

private val CardShape = RoundedCornerShape(22.dp)

/** Card fill: bright frosted white by day, soft glass at night. */
private fun cardSurface(strength: Float = 1f): Color =
    if (GlowTheme.isDay) Color.White.copy(alpha = 0.80f * strength) else Color.White.copy(alpha = 0.09f * strength)

/** Soft colored glow behind a card (drawn before clipping). */
private fun Modifier.cardGlow(color: Color, radius: Dp = 18.dp, alpha: Float = 0.32f, corner: Dp = 22.dp): Modifier =
    drawBehind {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = android.graphics.BlurMaskFilter(radius.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
            this.color = color.copy(alpha = alpha).toArgb()
        }
        val r = corner.toPx()
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 2.dp.toPx(), size.width, size.height + 2.dp.toPx(), r, r, paint) }
    }

/** Stable color per news source for its dot. */
private fun sourceColor(source: String): Color {
    val palette = listOf(0xFFEF4444, 0xFFA855F7, 0xFF3B82F6, 0xFF14B8A6, 0xFFF59E0B, 0xFFEC4899, 0xFF22C55E, 0xFF6366F1)
    return Color(palette[(source.lowercase().hashCode() and 0x7fffffff) % palette.size].toInt())
}
