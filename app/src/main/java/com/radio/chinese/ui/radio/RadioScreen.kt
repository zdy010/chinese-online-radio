package com.radio.chinese.ui.radio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.Player
import com.radio.chinese.service.PlayerManager
import com.radio.chinese.ui.category.CategoryScreen
import com.radio.chinese.ui.common.EpgInlineState
import com.radio.chinese.ui.common.LocalEpgInline
import com.radio.chinese.ui.common.RadioMiniPlayerBar
import com.radio.chinese.ui.common.SearchBarRow
import com.radio.chinese.ui.common.SurfaceTab
import com.radio.chinese.ui.common.SurfaceTabBar
import com.radio.chinese.ui.common.TvNineKeySearchDialog
import com.radio.chinese.ui.common.TvSearchEntry
import com.radio.chinese.ui.theme.isTvSurface
import com.radio.chinese.ui.favorites.FavoritesScreen
import com.radio.chinese.ui.home.HomeScreen
import com.radio.chinese.ui.home.HomeViewModel
import com.radio.chinese.ui.region.RegionScreen
import com.radio.chinese.ui.theme.Dimens
import com.radio.chinese.ui.theme.canHostRail
import com.radio.chinese.ui.theme.isCarSurface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadioScreen(
    playerManager: PlayerManager,
    onNavigateToPlayer: (String) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToTag: (String?) -> Unit = {},
    onNavigateToEpg: () -> Unit = {},
) {
    // 页签名字必须对得上内容：早期的「地区」页签底下其实是分类网格——当时电台数据里
    // 没有地区/省份字段，点进去看到的与标签无关，只能改名「全部」。
    // 现在地区由 RegionResolver 从台名/简介推断（「本地优先」排序已在用，451 个台里 229 个能推出省份），
    // 「地区」才名副其实地回到最左：在「全部」页向右滑就能滑到它，不必去点顶栏。
    // 图标给车机档的左侧导航栏用。
    val tabs = listOf(
        SurfaceTab("地区", Icons.Default.Public),
        SurfaceTab("全部", Icons.Default.Radio),
        SurfaceTab("分类", Icons.Default.Category),
        SurfaceTab("收藏", Icons.Default.Favorite),
        SurfaceTab("最近", Icons.Default.History),
    )
    // 默认停在「全部」而不是「地区」：地区目录是「台太多」时的另一条入口，
    // 不该把熟悉的电台列表挤掉。在「全部」向右滑就能滑到「地区」，跟点顶栏那一页等价。
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { tabs.size })
    // 电视不用 HorizontalPager：和 iptv 那次同一个坑 —— 列表项获得焦点时
    // bringIntoView 会把 Pager 推到非整页横向偏移，播放中的列表于是一直闪烁/位移。
    // 电视改成页签点击直接换页，用独立页状态，不创建任何横向滚动容器。
    val tv = isTvSurface()
    var tvPage by rememberSaveable { mutableIntStateOf(1) }
    val currentPage = if (tv) tvPage else pagerState.currentPage
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    val homeViewModel: HomeViewModel = hiltViewModel()

    // 搜索联动 HomeViewModel
    LaunchedEffect(searchQuery) { homeViewModel.updateSearchQuery(searchQuery) }

    var lastBackMs by remember { mutableLongStateOf(0L) }
    val ctx = LocalContext.current
    BackHandler {
        val now = System.currentTimeMillis()
        if (now - lastBackMs < 2000L) (ctx as? android.app.Activity)?.finish()
        else { lastBackMs = now; android.widget.Toast.makeText(ctx, "再按一次退出", android.widget.Toast.LENGTH_SHORT).show() }
    }

    var showTvSearch by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // 搜索栏 + 设置：与音频库页共用 SearchBarRow，两屏顶部排版对齐。
        // 电视没有键盘，换成九键拼音首字母入口（软键盘用方向键选字母太慢）。
        if (isTvSurface()) {
            TvSearchEntry(onOpen = { showTvSearch = true }) {
                IconButton(
                    onClick = onNavigateToEpg,
                    // 与搜索入口同高：88dp 会把整行重新撑回去
                    modifier = Modifier.size(Dimens.TouchSecondary)
                ) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = "节目单")
                }
            }
        } else {
            SearchBarRow(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "搜索电台、频率或节目",
                actions = {
                    // 只留节目单：它是「这一屏内容」的入口；设置是全局一级入口，
                    // 已移到与电台/音频库并列的底部导航，不再挤在搜索行里
                    IconButton(
                        onClick = onNavigateToEpg,
                        modifier = if (isCarSurface()) Modifier.size(Dimens.TouchMin) else Modifier
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = "节目单")
                    }
                }
            )
        }

        if (showTvSearch) {
            val tvStations by homeViewModel.uiState.collectAsState()
            TvNineKeySearchDialog(
                stations = tvStations.stations,
                onDismiss = { showTvSearch = false },
                onSelect = { station ->
                    showTvSearch = false
                    playerManager.playStation(station)
                    onNavigateToPlayer(station.id)
                },
            )
        }

        // 页签点击与页面内的「去分类/去收藏/返回全部」都走同一套跳页逻辑
        val onJumpToPage: (Int) -> Unit = if (tv) {
            { tvPage = it }
        } else {
            { scope.launch { pagerState.animateScrollToPage(it) } }
        }
        val onSelectTab: (Int) -> Unit = onJumpToPage
        // 页签数要算进去：5 个条目在矮车机屏上 rail 装不下，得退回顶部横条
        val railNav = canHostRail(tabs.size)

        if (railNav) {
            // 横屏上顶部横条既占高度又浪费宽度，改成左侧栏后内容区拿到整屏高度
            Row(modifier = Modifier.weight(1f)) {
                SurfaceTabBar(
                    tabs = tabs,
                    currentPage = currentPage,
                    onSelect = onSelectTab,
                    modifier = Modifier.width(Dimens.RailWidth),
                    useRail = railNav,
                )
                RadioPagerHost(
                    pagerState = pagerState,
                    staticPage = if (tv) tvPage else null,
                    homeViewModel = homeViewModel,
                    searchQuery = searchQuery,
                    onNavigateToPlayer = onNavigateToPlayer,
                    onNavigateToSettings = onNavigateToSettings,
                    onNavigateToTag = onNavigateToTag,
                    onJumpToPage = onJumpToPage,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            SurfaceTabBar(
                tabs = tabs,
                currentPage = currentPage,
                onSelect = onSelectTab,
                useRail = railNav,
            )
            RadioPagerHost(
                pagerState = pagerState,
                staticPage = if (tv) tvPage else null,
                homeViewModel = homeViewModel,
                searchQuery = searchQuery,
                onNavigateToPlayer = onNavigateToPlayer,
                onNavigateToSettings = onNavigateToSettings,
                onNavigateToTag = onNavigateToTag,
                onJumpToPage = onJumpToPage,
                modifier = Modifier.weight(1f)
            )
        }

        // 迷你播放条挂在页签宿主这一层，五个页签共用一条。
        // 以前只有「全部」页（HomeScreen 的 Scaffold bottomBar）有：用户翻到地区/分类/
        // 收藏/最近后底部空空如也，列表里在播的行又不够突出，点播后页面也没有任何
        // 状态变化可看——实测反馈就是「非默认页面播放时页面没有刷新、不知道播到哪」。
        // 统一放这里后，任何页签、任何时刻都能看到在播的台，点一下进播放页。
        val nowStation by playerManager.currentStation.collectAsState()
        val playing by playerManager.isPlaying.collectAsState()
        val pbState by playerManager.playbackState.collectAsState()
        if (nowStation != null) {
            RadioMiniPlayerBar(
                title = nowStation!!.name,
                subtitle = when {
                    pbState == Player.STATE_BUFFERING -> "缓冲中…"
                    playing -> "正在播放"
                    else -> "已暂停"
                },
                coverUrl = nowStation!!.logoUrl,
                isPlaying = playing,
                onPlayPause = { playerManager.togglePlayPause() },
                onClick = { onNavigateToPlayer(nowStation!!.id) },
                modifier = Modifier.padding(
                    horizontal = Dimens.ScreenPadding,
                    vertical = Dimens.GapTiny
                )
            )
        }
    }
}

/** 五个页签的宿主。手机/车机走 Pager，电视走静态页。 */
@Composable
private fun RadioPagerHost(
    pagerState: PagerState,
    /** 非空 = 电视：直接渲染这一页，不创建 HorizontalPager */
    staticPage: Int?,
    homeViewModel: HomeViewModel,
    searchQuery: String,
    onNavigateToPlayer: (String) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToTag: (String?) -> Unit,
    onJumpToPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // 五个页签共用一份 EPG 状态：列表行自己读 Local，不再靠每个页面记得传参
    val epgState = EpgInlineState(
        nowTitles = homeViewModel.epgNowTitles.collectAsState().value,
        stationIds = homeViewModel.epgStationIds,
        expanded = homeViewModel.epgExpandedPrograms.collectAsState().value,
        minute = homeViewModel.epgMinute.collectAsState().value,
        onToggle = homeViewModel::toggleEpgExpand,
    )
    CompositionLocalProvider(LocalEpgInline provides epgState) {
        if (staticPage != null) {
            RadioPage(
                page = staticPage,
                isActive = true,
                homeViewModel = homeViewModel,
                searchQuery = searchQuery,
                onNavigateToPlayer = onNavigateToPlayer,
                onNavigateToSettings = onNavigateToSettings,
                onNavigateToTag = onNavigateToTag,
                onJumpToPage = onJumpToPage,
                modifier = modifier,
            )
        } else {
            HorizontalPager(state = pagerState, modifier = modifier) { page ->
                RadioPage(
                    page = page,
                    isActive = page == pagerState.currentPage,
                    homeViewModel = homeViewModel,
                    searchQuery = searchQuery,
                    onNavigateToPlayer = onNavigateToPlayer,
                    onNavigateToSettings = onNavigateToSettings,
                    onNavigateToTag = onNavigateToTag,
                    onJumpToPage = onJumpToPage,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun RadioPage(
    page: Int,
    /** Pager 会预组合相邻页：只有当前活动页可以注册滚轮切台基准 */
    isActive: Boolean,
    homeViewModel: HomeViewModel,
    searchQuery: String,
    onNavigateToPlayer: (String) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToTag: (String?) -> Unit,
    onJumpToPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        when (page) {
            // 页签顺序：0 地区 / 1 全部 / 2 分类 / 3 收藏 / 4 最近。
            // 下面几个跳页回调里的数字必须跟着这份顺序走，加页签时一起改。
            0 -> RegionScreen(
                isActive = isActive,
                onNavigateToPlayer = onNavigateToPlayer,
                viewModel = homeViewModel,
                showTopBar = false,
                searchQuery = searchQuery
            )
            1 -> HomeScreen(isActive = isActive, showTopBar = false, viewModel = homeViewModel, onNavigateToPlayer = onNavigateToPlayer,
                onNavigateToCategory = { onJumpToPage(2) },
                onNavigateToFavorites = { onJumpToPage(3) },
                onNavigateToSettings = onNavigateToSettings)
            2 -> CategoryScreen(isActive = isActive, showTopBar = false, viewModel = homeViewModel, searchQuery = searchQuery, onNavigateToPlayer = onNavigateToPlayer,
                onNavigateToTag = onNavigateToTag,
                onNavigateBack = { onJumpToPage(1) })
            3 -> FavoritesScreen(isActive = isActive, showTopBar = false, searchQuery = searchQuery, onNavigateToPlayer = onNavigateToPlayer,
                onNavigateBack = { onJumpToPage(1) })
            4 -> RadioRecentTab(isActive = isActive, onNavigateToPlayer = onNavigateToPlayer, searchQuery = searchQuery)
        }
    }
}
