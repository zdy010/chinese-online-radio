package com.radio.chinese.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.radio.chinese.domain.model.RadioStation

/**
 * 焦点节目自动滚入视野。
 *
 * 车机滚轮/媒体键切台只改 PlayerManager 的 currentStation，列表高亮行跟着切过去，
 * 但**没有任何滚动跟随**：目标行在屏幕外时用户「看不到焦点，就不知道当前播的什么」。
 * 这里补上视图层的一半：切台后目标行不在可视区时，把它平滑滚进来。
 *
 * - 只在「切台」时滚：进页面、搜索过滤不抢滚动位置（首帧记录基线，之后按变化触发）。
 * - 目标行已在屏内（含部分露出）不滚，不打扰用户手动浏览。
 * - 当前台不在这个列表里（分类/地区/收藏过滤后不在）则不动。
 *
 * gridState / listState 二选一传非空（车机网格与手机单列两种列表形态），
 * 传错了（列表从没上屏、totalItemsCount = 0）会安全跳过，不滚动不崩溃。
 */
@Composable
fun RevealCurrentStationOnSwitch(
    currentStationId: String?,
    stations: List<RadioStation>,
    /** 电台行之前的固定条目数（节目分区头、入口卡等）：电台项从这一项起排 */
    stationOffset: Int = 0,
    gridState: LazyGridState? = null,
    listState: LazyListState? = null,
) {
    var revealedId by remember { mutableStateOf<String?>(null) }
    // 首帧只记录基线不滚动：进页面就自动跳到在播台会抢走用户上次浏览的位置
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(currentStationId) {
        if (!initialized) {
            initialized = true
            revealedId = currentStationId
            return@LaunchedEffect
        }
        val id = currentStationId ?: return@LaunchedEffect
        if (id == revealedId) return@LaunchedEffect
        revealedId = id
        val index = stations.indexOfFirst { it.id == id }
        if (index < 0) return@LaunchedEffect
        val itemIndex = stationOffset + index
        val grid = gridState
        val list = listState
        val infoVisible = when {
            grid != null -> grid.layoutInfo.visibleItemsInfo.any { it.index == itemIndex }
            list != null -> list.layoutInfo.visibleItemsInfo.any { it.index == itemIndex }
            else -> false
        }
        if (infoVisible) return@LaunchedEffect
        // 以最新布局的条目总数兜底：目标行恰好在两次帧之间被过滤掉时不滚出界
        val total = when {
            grid != null -> grid.layoutInfo.totalItemsCount
            list != null -> list.layoutInfo.totalItemsCount
            else -> 0
        }
        if (itemIndex !in 0 until total) return@LaunchedEffect
        if (grid != null) grid.animateScrollToItem(itemIndex) else list?.animateScrollToItem(itemIndex)
    }
}
