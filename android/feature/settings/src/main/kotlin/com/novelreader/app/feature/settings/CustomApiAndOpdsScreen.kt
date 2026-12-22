package com.novelreader.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.providers.OPDSCatalog
import com.novelreader.app.core.providers.OPDSEntry
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore

/**
 * Custom REST API + OPDS 1.2 Catalog & Atom Feed browser screen (`HideMainDockEffect(active = true)`).
 */
@Composable
fun CustomApiAndOpdsScreen(
    stateHolder: CustomApiAndOpdsStateHolder = remember { CustomApiAndOpdsStateHolder() },
    onBack: () -> Unit,
    onSaveCustomApi: (baseUrl: String, bearerToken: String) -> Unit = { _, _ -> },
    onTestCustomApi: (baseUrl: String, bearerToken: String) -> Unit = { _, _ -> },
    onFetchOpdsFeed: (catalog: OPDSCatalog, url: String) -> Unit = { _, _ -> },
    onAcquireOpdsEntry: (catalog: OPDSCatalog, entry: OPDSEntry) -> Unit = { _, _ -> },
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val state by stateHolder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current
    var showAddCatalogDialog by remember { mutableStateOf(false) }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(
                        onClick = onBack,
                        palette = palette,
                        contentDescription = "返回设置"
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "自有 API 与 OPDS 书库",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "REST API 端点配置 · OPDS 1.2 Atom 目录浏览",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            // Custom REST API card
            item(key = "custom_api") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "自有后端 REST API",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        OutlinedTextField(
                            value = state.customApiBaseUrl,
                            onValueChange = stateHolder::updateCustomApiBaseUrl,
                            label = { Text("API 根地址") },
                            placeholder = { Text("https://api.example.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = state.customApiBearerToken,
                            onValueChange = stateHolder::updateCustomApiToken,
                            label = { Text("Bearer Token（同源保护）") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassProminentButton(
                                onClick = {
                                    onSaveCustomApi(
                                        state.customApiBaseUrl.trim(),
                                        state.customApiBearerToken.trim()
                                    )
                                    stateHolder.setCustomApiStatus("已保存自有 API 配置")
                                },
                                enabled = state.customApiBaseUrl.isNotBlank(),
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("保存")
                            }
                            LiquidGlassCapsuleButton(
                                onClick = {
                                    onTestCustomApi(
                                        state.customApiBaseUrl.trim(),
                                        state.customApiBearerToken.trim()
                                    )
                                },
                                enabled = state.customApiBaseUrl.isNotBlank(),
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("测试连接")
                            }
                        }
                        state.customApiStatus?.let { msg ->
                            Text(text = msg, fontSize = 12.sp, color = palette.accent)
                        }
                    }
                }
            }

            // OPDS catalog list
            item(key = "opds_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "OPDS 1.2 书库 (${state.opdsCatalogs.size})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )
                    LiquidGlassCapsuleButton(
                        onClick = { showAddCatalogDialog = true },
                        palette = palette
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("添加 OPDS", fontSize = 12.sp)
                    }
                }
            }

            if (state.opdsCatalogs.isEmpty()) {
                item(key = "opds_empty") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "尚未添加 OPDS 目录（如 Calibre-Web / Komga / Kavita）。点击右上角「添加 OPDS」开始浏览。",
                            fontSize = 13.sp,
                            color = palette.inkSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(state.opdsCatalogs, key = { it.id }) { catalog ->
                    val selected = state.selectedCatalogId == catalog.id
                    GroupedStudyCard(
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                stateHolder.selectCatalog(catalog.id)
                                onFetchOpdsFeed(catalog, catalog.url)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = catalog.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) palette.accent else palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = catalog.url,
                                    fontSize = 11.sp,
                                    color = palette.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            LiquidGlassIconOrb(
                                onClick = { stateHolder.removeOpdsCatalog(catalog.id) },
                                palette = palette,
                                contentDescription = "删除 OPDS ${catalog.name}"
                            ) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = palette.destructiveInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Atom feed browser when a catalog is selected
            if (state.isLoadingFeed) {
                item(key = "feed_loading") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "正在加载 OPDS Atom 目录...",
                            fontSize = 13.sp,
                            color = palette.inkSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else if (!state.opdsError.isNullOrBlank()) {
                item(key = "feed_error") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = state.opdsError.orEmpty(),
                            fontSize = 13.sp,
                            color = palette.destructiveInk,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                state.currentFeed?.let { feed ->
                    val activeCatalog = state.selectedCatalog
                    item(key = "feed_title") {
                        Text(
                            text = "目录：${feed.title.ifBlank { activeCatalog?.name.orEmpty() }} (${feed.entries.size})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkSecondary
                        )
                    }
                    items(feed.entries, key = { it.id }) { entry ->
                        GroupedStudyCard(
                            palette = palette,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (activeCatalog != null) {
                                        val navHref = entry.navigationLinks.firstOrNull()
                                            ?.absoluteUrl(feed.sourceUrl ?: activeCatalog.url)
                                        if (navHref != null) {
                                            stateHolder.selectCatalog(activeCatalog.id)
                                            onFetchOpdsFeed(activeCatalog, navHref)
                                        } else if (entry.acquisitionLinks.isNotEmpty()) {
                                            onAcquireOpdsEntry(activeCatalog, entry)
                                        }
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = entry.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = listOfNotNull(
                                        entry.author?.takeIf { it.isNotBlank() },
                                        entry.subtitle.takeIf { it.isNotBlank() }
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            fontSize = 12.sp,
                                            color = palette.inkSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (entry.acquisitionLinks.isNotEmpty()) {
                                    Text(
                                        text = "获取",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent
                                    )
                                } else {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = palette.inkMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddCatalogDialog) {
            var name by remember { mutableStateOf("") }
            var url by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showAddCatalogDialog = false },
                containerColor = palette.cardElevated,
                titleContentColor = palette.inkPrimary,
                textContentColor = palette.inkSecondary,
                title = { Text("添加 OPDS 1.2 目录") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("书库名称") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            label = { Text("OPDS Atom URL") },
                            placeholder = { Text("https://books.example.com/opds") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    LiquidGlassProminentButton(
                        onClick = {
                            stateHolder.addOpdsCatalog(name, url)
                            showAddCatalogDialog = false
                        },
                        enabled = url.isNotBlank(),
                        palette = palette
                    ) {
                        Text("添加")
                    }
                },
                dismissButton = {
                    LiquidGlassIconOrb(
                        onClick = { showAddCatalogDialog = false },
                        palette = palette,
                        contentDescription = "取消"
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            )
        }
    }
}
