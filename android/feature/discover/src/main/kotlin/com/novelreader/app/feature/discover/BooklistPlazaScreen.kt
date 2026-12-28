package com.novelreader.app.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BooklistPlazaSort(val rawValue: String, val displayName: String) {
    LATEST("latest", "最新发布"),
    LIKES("likes", "最多点赞"),
    IMPORTS("imports", "最多收藏")
}

data class CommunityBooklistBookUi(
    val title: String,
    val author: String = "",
    val rating: Int = 5,
    val review: String = ""
)

data class CommunityBooklistUi(
    val id: String,
    val title: String,
    val description: String = "",
    val authorName: String = "书友",
    val tags: List<String> = emptyList(),
    val books: List<CommunityBooklistBookUi> = emptyList(),
    val likesCount: Int = 0,
    val importsCount: Int = 0,
    val likedByMe: Boolean = false,
    val updatedAtEpochMs: Long = 0L
)

data class BooklistPlazaUiState(
    val booklists: List<CommunityBooklistUi> = emptyList(),
    val sort: BooklistPlazaSort = BooklistPlazaSort.LATEST,
    val query: String = "",
    val isLoading: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null
) {
    val displayedBooklists: List<CommunityBooklistUi>
        get() {
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) {
                booklists
            } else {
                booklists.filter { list ->
                    list.title.lowercase().contains(q) ||
                        list.description.lowercase().contains(q) ||
                        list.authorName.lowercase().contains(q) ||
                        list.tags.any { it.lowercase().contains(q) } ||
                        list.books.any { it.title.lowercase().contains(q) }
                }
            }
            return when (sort) {
                BooklistPlazaSort.LATEST -> filtered.sortedByDescending { it.updatedAtEpochMs }
                BooklistPlazaSort.LIKES -> filtered.sortedByDescending { it.likesCount }
                BooklistPlazaSort.IMPORTS -> filtered.sortedByDescending { it.importsCount }
            }
        }
}

/**
 * Pure, unit-testable state holder for 「书荒广场」 (`BooklistPlazaView.swift`).
 */
class BooklistPlazaStateHolder(
    initialBooklists: List<CommunityBooklistUi> = emptyList()
) {
    private val _uiState = MutableStateFlow(BooklistPlazaUiState(booklists = initialBooklists))
    val uiState: StateFlow<BooklistPlazaUiState> = _uiState.asStateFlow()

    fun setBooklists(list: List<CommunityBooklistUi>, isLoading: Boolean = false, error: String? = null) {
        _uiState.update { it.copy(booklists = list, isLoading = isLoading, errorMessage = error) }
    }

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun selectSort(sort: BooklistPlazaSort) {
        _uiState.update { it.copy(sort = sort) }
    }

    fun toggleLikeLocal(booklistId: String) {
        _uiState.update { state ->
            val updated = state.booklists.map { item ->
                if (item.id != booklistId) item
                else {
                    val nowLiked = !item.likedByMe
                    item.copy(
                        likedByMe = nowLiked,
                        likesCount = (item.likesCount + if (nowLiked) 1 else -1).coerceAtLeast(0)
                    )
                }
            }
            state.copy(booklists = updated)
        }
    }

    fun recordImportLocal(booklistId: String) {
        _uiState.update { state ->
            val updated = state.booklists.map { item ->
                if (item.id != booklistId) item
                else item.copy(importsCount = item.importsCount + 1)
            }
            state.copy(booklists = updated, statusBanner = "已发起聚合搜书，可一键加入书架")
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null, errorMessage = null) }
    }
}

/**
 * 「书荒广场」Community Booklist Plaza screen (`BooklistPlazaView.swift` 1:1 port):
 * - Browse, search, and sort community curated booklists
 * - Like toggle + 1-tap aggregated book search / import for any recommended book
 * - Publish curated booklist sheet trigger
 */
@Composable
fun BooklistPlazaScreen(
    booklists: List<CommunityBooklistUi> = emptyList(),
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onBack: () -> Unit,
    onRefresh: (BooklistPlazaSort, String) -> Unit = { _, _ -> },
    onToggleLike: (booklistId: String) -> Unit = {},
    onImportOrSearchBook: (booklistId: String, bookTitle: String) -> Unit = { _, _ -> },
    onPublishBooklist: (title: String, description: String, bookTitles: List<String>) -> Unit = { _, _, _ -> },
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { BooklistPlazaStateHolder(initialBooklists = booklists) }
    LaunchedEffect(booklists, isLoading, errorMessage) {
        holder.setBooklists(booklists, isLoading = isLoading, error = errorMessage)
    }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current
    var showPublishComposer by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var draftDescription by remember { mutableStateOf("") }
    var draftBooksRaw by remember { mutableStateOf("") }

    BackHandler {
        if (showPublishComposer) {
            showPublishComposer = false
        } else {
            onBack()
        }
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 12.dp,
                bottom = 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回发现页") {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                tint = palette.inkPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "书荒广场",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "书友精选书单 · 点选即刻多源搜书",
                                fontSize = 12.sp,
                                color = palette.inkMuted
                            )
                        }
                    }

                    LiquidGlassCapsuleButton(
                        onClick = { showPublishComposer = !showPublishComposer },
                        palette = palette
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("发布书单", fontSize = 12.sp)
                    }
                }
            }

            if (showPublishComposer) {
                item(key = "publish_composer") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "发布精选书单",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            PlazaTextInput(
                                value = draftTitle,
                                onValueChange = { draftTitle = it },
                                placeholder = "书单标题（例如：十年老书虫仙侠神作榜）"
                            )
                            PlazaTextInput(
                                value = draftDescription,
                                onValueChange = { draftDescription = it },
                                placeholder = "推荐语 / 阅读口味说明"
                            )
                            PlazaTextInput(
                                value = draftBooksRaw,
                                onValueChange = { draftBooksRaw = it },
                                placeholder = "书名列表，使用逗号或换行分隔"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LiquidGlassCapsuleButton(
                                    onClick = { showPublishComposer = false },
                                    palette = palette,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("取消")
                                }
                                LiquidGlassProminentButton(
                                    onClick = {
                                        val parsedTitles = draftBooksRaw
                                            .split(",", "，", "\n")
                                            .map { it.trim() }
                                            .filter { it.isNotEmpty() }
                                        if (draftTitle.isNotBlank() && parsedTitles.isNotEmpty()) {
                                            onPublishBooklist(draftTitle.trim(), draftDescription.trim(), parsedTitles)
                                            draftTitle = ""
                                            draftDescription = ""
                                            draftBooksRaw = ""
                                            showPublishComposer = false
                                        }
                                    },
                                    palette = palette,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("发布到广场")
                                }
                            }
                        }
                    }
                }
            }

            item(key = "search_and_sort") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(18.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.query.isEmpty()) {
                                Text(
                                    text = "搜索书单标题、书名、标签或作者…",
                                    fontSize = 13.sp,
                                    color = palette.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = state.query,
                                onValueChange = { q ->
                                    holder.updateQuery(q)
                                    onRefresh(state.sort, q)
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(palette.accent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (state.query.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        holder.updateQuery("")
                                        onRefresh(state.sort, "")
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Clear, contentDescription = "清空", tint = palette.inkMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BooklistPlazaSort.entries.forEach { sortMode ->
                            val selected = state.sort == sortMode
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(CapsuleShape)
                                    .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                                    .clickable {
                                        holder.selectSort(sortMode)
                                        onRefresh(sortMode, state.query)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = sortMode.displayName,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.accent else palette.inkPrimary
                                )
                            }
                        }
                    }
                }
            }

            (state.statusBanner ?: state.errorMessage)?.let { banner ->
                item(key = "banner") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = banner,
                                fontSize = 12.sp,
                                color = palette.accent,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { holder.dismissBanner() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Clear, contentDescription = "关闭提示", tint = palette.inkMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            if (state.displayedBooklists.isEmpty()) {
                item(key = "empty") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (state.isLoading) "正在载入书荒广场…" else "暂无书单分享",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "点击右上角「发布书单」，把你的高分宝藏书架分享给书友吧。",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                        }
                    }
                }
            } else {
                items(state.displayedBooklists, key = { it.id }) { list ->
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = list.title,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.inkPrimary
                                    )
                                    Text(
                                        text = "${list.authorName} · ${list.books.size} 册 · ${list.importsCount} 次搜书",
                                        fontSize = 11.sp,
                                        color = palette.inkMuted
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .clickable {
                                            holder.toggleLikeLocal(list.id)
                                            onToggleLike(list.id)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (list.likedByMe) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "点赞书单",
                                        tint = if (list.likedByMe) palette.accent else palette.inkMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "${list.likesCount}",
                                        fontSize = 12.sp,
                                        color = if (list.likedByMe) palette.accent else palette.inkSecondary
                                    )
                                }
                            }

                            if (list.description.isNotBlank()) {
                                Text(
                                    text = list.description,
                                    fontSize = 13.sp,
                                    color = palette.inkSecondary,
                                    lineHeight = 19.sp
                                )
                            }

                            HorizontalDivider(color = palette.cardBorder)

                            list.books.forEach { book ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .background(palette.groupedCanvas)
                                        .clickable {
                                            holder.recordImportLocal(list.id)
                                            onImportOrSearchBook(list.id, book.title)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = book.title + if (book.author.isNotBlank()) " · ${book.author}" else "",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (book.review.isNotBlank()) {
                                            Text(
                                                text = book.review,
                                                fontSize = 11.sp,
                                                color = palette.inkSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "${book.rating}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlazaTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    val palette = LocalAppSkinPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(CapsuleShape)
            .background(palette.groupedCanvas)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(text = placeholder, fontSize = 13.sp, color = palette.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = palette.inkPrimary, fontSize = 13.sp),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
