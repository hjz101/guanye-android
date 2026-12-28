package com.novelreader.app.feature.settings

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
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import com.novelreader.app.core.theme.ThemePack
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.PorcelainBentoCard
import com.novelreader.app.core.uiglass.SettingsBentoGlaze
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ThemeStoreCategoryFilter(val rawValue: String, val displayName: String) {
    ALL("all", "全部"),
    THEME("theme", "整套主题"),
    BUBBLE("bubble", "气泡皮肤"),
    WIDGET("widget", "桌面组件"),
    BOOK_DETAIL("bookDetail", "书籍详情")
}

enum class ThemeStoreSortMode(val rawValue: String, val displayName: String) {
    LATEST("latest", "按最新"),
    LIKES("likes", "最多点赞"),
    DOWNLOADS("downloads", "按下载量")
}

data class ThemeStoreItemUi(
    val id: String,
    val name: String,
    val tagline: String = "",
    val author: String = "创作者",
    val category: ThemeStoreCategoryFilter = ThemeStoreCategoryFilter.THEME,
    val version: Int = 1,
    val downloads: Int = 0,
    val likesCount: Int = 0,
    val likedByMe: Boolean = false,
    val tags: List<String> = emptyList(),
    val downloadUrl: String = "",
    val updatedAtEpochMs: Long = 0L
)

data class ThemeStoreHubUserUi(
    val email: String,
    val displayName: String
)

data class ThemeOnlineStoreUiState(
    val catalogUrl: String = "https://themes.huaiju.xyz/catalog.json",
    val items: List<ThemeStoreItemUi> = emptyList(),
    val installedPackVersions: Map<String, Int> = emptyMap(),
    val searchQuery: String = "",
    val selectedCategory: ThemeStoreCategoryFilter = ThemeStoreCategoryFilter.ALL,
    val sortMode: ThemeStoreSortMode = ThemeStoreSortMode.LATEST,
    val authorFilter: String? = null,
    val likedOnly: Boolean = false,
    val hubUser: ThemeStoreHubUserUi? = null,
    val isRefreshing: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null
) {
    val availableUpdates: List<ThemeStoreItemUi>
        get() = items.filter { item ->
            val installedVer = installedPackVersions[item.id] ?: return@filter false
            item.version > installedVer
        }

    val filteredItems: List<ThemeStoreItemUi>
        get() {
            val q = searchQuery.trim().lowercase()
            val list = items.filter { item ->
                if (selectedCategory != ThemeStoreCategoryFilter.ALL && item.category != selectedCategory) return@filter false
                if (likedOnly && !item.likedByMe) return@filter false
                if (authorFilter != null && item.author != authorFilter) return@filter false
                if (q.isEmpty()) return@filter true
                item.name.lowercase().contains(q) ||
                    item.tagline.lowercase().contains(q) ||
                    item.author.lowercase().contains(q) ||
                    item.tags.any { it.lowercase().contains(q) }
            }
            return when (sortMode) {
                ThemeStoreSortMode.LATEST -> list.sortedByDescending { it.updatedAtEpochMs }
                ThemeStoreSortMode.LIKES -> list.sortedByDescending { it.likesCount }
                ThemeStoreSortMode.DOWNLOADS -> list.sortedByDescending { it.downloads }
            }
        }
}

/**
 * Pure, unit-testable state holder for Online Theme Store (`ThemeOnlineStoreView.swift` / `themes.huaiju.xyz`).
 */
class ThemeOnlineStoreStateHolder(
    initialItems: List<ThemeStoreItemUi> = emptyList(),
    installedVersions: Map<String, Int> = emptyMap(),
    initialUser: ThemeStoreHubUserUi? = null
) {
    private val _uiState = MutableStateFlow(
        ThemeOnlineStoreUiState(
            items = initialItems,
            installedPackVersions = installedVersions,
            hubUser = initialUser
        )
    )
    val uiState: StateFlow<ThemeOnlineStoreUiState> = _uiState.asStateFlow()

    fun syncCatalog(
        items: List<ThemeStoreItemUi>,
        installedVersions: Map<String, Int>,
        hubUser: ThemeStoreHubUserUi?,
        isRefreshing: Boolean = false,
        errorMessage: String? = null
    ) {
        _uiState.update {
            it.copy(
                items = items,
                installedPackVersions = installedVersions,
                hubUser = hubUser,
                isRefreshing = isRefreshing,
                errorMessage = errorMessage
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectCategory(category: ThemeStoreCategoryFilter) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun selectSort(sort: ThemeStoreSortMode) {
        _uiState.update { it.copy(sortMode = sort) }
    }

    fun toggleLikedOnly() {
        _uiState.update { it.copy(likedOnly = !it.likedOnly) }
    }

    fun setAuthorFilter(author: String?) {
        _uiState.update { it.copy(authorFilter = author) }
    }

    fun toggleLikeLocal(itemId: String) {
        _uiState.update { state ->
            val updated = state.items.map { item ->
                if (item.id != itemId) item
                else {
                    val liked = !item.likedByMe
                    item.copy(
                        likedByMe = liked,
                        likesCount = (item.likesCount + if (liked) 1 else -1).coerceAtLeast(0)
                    )
                }
            }
            state.copy(items = updated)
        }
    }

    fun markInstalledLocal(item: ThemeStoreItemUi) {
        _uiState.update { state ->
            state.copy(
                installedPackVersions = state.installedPackVersions + (item.id to item.version),
                statusBanner = "已安装主题「${item.name}」v${item.version}"
            )
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null, errorMessage = null) }
    }
}

/**
 * Online Theme Store screen (`ThemeOnlineStoreView.swift` 1:1 port) for `themes.huaiju.xyz`:
 * - Categories (整套主题 / 气泡皮肤 / 桌面组件 / 书籍详情), sort (按最新 / 最多点赞 / 按下载量)
 * - Search, author filter, liked-only toggle, 1-tap `.qtheme` install, available-update banner
 * - OTP email login & direct local theme publish with optional `INVITE_CODE`
 */
@Composable
fun ThemeOnlineStoreScreen(
    items: List<ThemeStoreItemUi> = emptyList(),
    localCustomPacks: List<ThemePack> = emptyList(),
    installedPackVersions: Map<String, Int> = emptyMap(),
    hubUser: ThemeStoreHubUserUi? = null,
    isRefreshing: Boolean = false,
    errorMessage: String? = null,
    onBack: () -> Unit,
    onRefreshCatalog: () -> Unit = {},
    onInstallItem: (ThemeStoreItemUi) -> Unit = {},
    onToggleLike: (ThemeStoreItemUi) -> Unit = {},
    onRequestOtpCode: (email: String) -> Unit = {},
    onVerifyOtpLogin: (email: String, code: String) -> Unit = { _, _ -> },
    onPublishLocalPack: (packId: String, inviteCode: String) -> Unit = { _, _ -> },
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { ThemeOnlineStoreStateHolder(items, installedPackVersions, hubUser) }
    LaunchedEffect(items, installedPackVersions, hubUser, isRefreshing, errorMessage) {
        holder.syncCatalog(items, installedPackVersions, hubUser, isRefreshing, errorMessage)
    }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current

    var showAuthPanel by remember { mutableStateOf(false) }
    var showPublishPanel by remember { mutableStateOf(false) }
    var otpEmail by remember { mutableStateOf(hubUser?.email.orEmpty()) }
    var otpCode by remember { mutableStateOf("") }
    var publishInviteCode by remember { mutableStateOf("") }
    var selectedPublishPackId by remember(localCustomPacks) {
        mutableStateOf(localCustomPacks.firstOrNull()?.id.orEmpty())
    }

    BackHandler {
        when {
            showPublishPanel -> showPublishPanel = false
            showAuthPanel -> showAuthPanel = false
            else -> onBack()
        }
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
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
                        LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回主题工坊") {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text(
                                text = "在线主题广场",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "themes.huaiju.xyz · 一键安装 .qtheme",
                                fontSize = 11.sp,
                                color = palette.inkMuted
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LiquidGlassIconOrb(
                            onClick = {
                                showPublishPanel = !showPublishPanel
                                if (showPublishPanel) showAuthPanel = false
                            },
                            palette = palette,
                            contentDescription = "发布本地主题"
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = palette.accent, modifier = Modifier.size(19.dp))
                        }
                        LiquidGlassIconOrb(
                            onClick = {
                                showAuthPanel = !showAuthPanel
                                if (showAuthPanel) showPublishPanel = false
                            },
                            palette = palette,
                            contentDescription = "创作者账号"
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = if (state.hubUser != null) palette.accent else palette.inkPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        LiquidGlassIconOrb(
                            onClick = onRefreshCatalog,
                            palette = palette,
                            contentDescription = "刷新主题广场"
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }

            if (showAuthPanel) {
                item(key = "otp_auth") {
                    PorcelainBentoCard(glaze = SettingsBentoGlaze.ROSE_ACCENT, palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = state.hubUser?.let { "已登录：${it.displayName} (${it.email})" } ?: "邮箱 OTP 验证码登录",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            StoreTextInput(value = otpEmail, onValueChange = { otpEmail = it }, placeholder = "创作者邮箱地址")
                            StoreTextInput(value = otpCode, onValueChange = { otpCode = it }, placeholder = "6 位邮箱验证码")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LiquidGlassCapsuleButton(
                                    onClick = { if (otpEmail.isNotBlank()) onRequestOtpCode(otpEmail.trim()) },
                                    palette = palette,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("发送验证码", fontSize = 12.sp)
                                }
                                LiquidGlassProminentButton(
                                    onClick = {
                                        if (otpEmail.isNotBlank() && otpCode.isNotBlank()) {
                                            onVerifyOtpLogin(otpEmail.trim(), otpCode.trim())
                                            showAuthPanel = false
                                        }
                                    },
                                    palette = palette,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("登录", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            if (showPublishPanel) {
                item(key = "publish_panel") {
                    PorcelainBentoCard(glaze = SettingsBentoGlaze.PLUM_LAVENDER, palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "发布本地自定义主题到广场",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            if (localCustomPacks.isEmpty()) {
                                Text(
                                    text = "请先在主题工坊导入至少一个 .qtheme 自定义主题包后再发布。",
                                    fontSize = 12.sp,
                                    color = palette.inkSecondary
                                )
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    localCustomPacks.forEach { pack ->
                                        val sel = selectedPublishPackId == pack.id
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 36.dp)
                                                .clip(CapsuleShape)
                                                .background(if (sel) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                                                .clickable { selectedPublishPackId = pack.id }
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = pack.name,
                                                fontSize = 12.sp,
                                                color = if (sel) palette.accent else palette.inkPrimary
                                            )
                                        }
                                    }
                                }
                                StoreTextInput(
                                    value = publishInviteCode,
                                    onValueChange = { publishInviteCode = it },
                                    placeholder = "可选：INVITE_CODE 创作者邀请码"
                                )
                                LiquidGlassProminentButton(
                                    onClick = {
                                        if (selectedPublishPackId.isNotBlank()) {
                                            onPublishLocalPack(selectedPublishPackId, publishInviteCode.trim())
                                            showPublishPanel = false
                                        }
                                    },
                                    palette = palette,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("直发到主题广场")
                                }
                            }
                        }
                    }
                }
            }

            if (state.availableUpdates.isNotEmpty()) {
                item(key = "updates_banner") {
                    PorcelainBentoCard(glaze = SettingsBentoGlaze.PARCHMENT_AMBER, palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "发现 ${state.availableUpdates.size} 个已安装主题有新版本",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary
                                )
                                Text(
                                    text = state.availableUpdates.joinToString("、") { "${it.name} v${it.version}" },
                                    fontSize = 11.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            LiquidGlassCapsuleButton(
                                onClick = {
                                    state.availableUpdates.forEach { updateItem ->
                                        holder.markInstalledLocal(updateItem)
                                        onInstallItem(updateItem)
                                    }
                                },
                                palette = palette
                            ) {
                                Text("全部更新", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            (state.statusBanner ?: state.errorMessage)?.let { banner ->
                item(key = "status_banner") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = banner, fontSize = 12.sp, color = palette.accent, modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { holder.dismissBanner() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Clear, contentDescription = "关闭", tint = palette.inkMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            // Search + category & sort filters
            item(key = "filters") {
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
                            if (state.searchQuery.isEmpty()) {
                                Text("搜索主题名称、标签或创作者…", fontSize = 13.sp, color = palette.inkMuted)
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = holder::updateSearchQuery,
                                singleLine = true,
                                textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(palette.accent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (state.searchQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { holder.updateSearchQuery("") },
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
                        ThemeStoreCategoryFilter.entries.forEach { cat ->
                            val selected = state.selectedCategory == cat
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 38.dp)
                                    .clip(CapsuleShape)
                                    .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                                    .clickable { holder.selectCategory(cat) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = cat.displayName,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.accent else palette.inkPrimary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeStoreSortMode.entries.forEach { sort ->
                            val selected = state.sortMode == sort
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .clip(CapsuleShape)
                                    .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                                    .clickable { holder.selectSort(sort) }
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = sort.displayName,
                                    fontSize = 11.sp,
                                    color = if (selected) palette.accent else palette.inkSecondary
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(CapsuleShape)
                                .background(if (state.likedOnly) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                                .clickable { holder.toggleLikedOnly() }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "仅看我点赞",
                                fontSize = 11.sp,
                                color = if (state.likedOnly) palette.accent else palette.inkSecondary
                            )
                        }
                        state.authorFilter?.let { author ->
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .clip(CapsuleShape)
                                    .background(palette.accent.copy(alpha = 0.16f))
                                    .clickable { holder.setAuthorFilter(null) }
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("作者：$author ×", fontSize = 11.sp, color = palette.accent)
                            }
                        }
                    }
                }
            }

            if (state.filteredItems.isEmpty()) {
                item(key = "empty_store") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (state.isRefreshing) "正在加载在线主题广场…" else "暂无匹配主题",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "点击右上角刷新拉取 themes.huaiju.xyz 最新主题目录。",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                        }
                    }
                }
            } else {
                items(state.filteredItems, key = { it.id }) { item ->
                    val installedVer = state.installedPackVersions[item.id]
                    val hasUpdate = installedVer != null && item.version > installedVer
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = item.name,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.author} · ${item.category.displayName} · v${item.version} · ${item.downloads} 次下载",
                                        fontSize = 11.sp,
                                        color = palette.inkMuted,
                                        modifier = Modifier.clickable { holder.setAuthorFilter(item.author) }
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .clickable {
                                            holder.toggleLikeLocal(item.id)
                                            onToggleLike(item)
                                        }
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (item.likedByMe) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "点赞主题",
                                        tint = if (item.likedByMe) palette.accent else palette.inkMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "${item.likesCount}",
                                        fontSize = 12.sp,
                                        color = if (item.likedByMe) palette.accent else palette.inkSecondary
                                    )
                                }
                            }
                            if (item.tagline.isNotBlank()) {
                                Text(text = item.tagline, fontSize = 12.sp, color = palette.inkSecondary)
                            }
                            HorizontalDivider(color = palette.cardBorder)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.tags.take(3).joinToString(" · ") { "#$it" },
                                    fontSize = 11.sp,
                                    color = palette.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                LiquidGlassProminentButton(
                                    onClick = {
                                        holder.markInstalledLocal(item)
                                        onInstallItem(item)
                                    },
                                    palette = palette
                                ) {
                                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = when {
                                            hasUpdate -> "更新 v${item.version}"
                                            installedVer != null -> "已安装 · 重装"
                                            else -> "一键安装"
                                        },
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
}

@Composable
private fun StoreTextInput(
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
