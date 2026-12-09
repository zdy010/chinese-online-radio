package com.radio.chinese

import com.radio.chinese.domain.model.RadioStation
import com.radio.chinese.ui.common.NowPlayingState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 列表行「焦点」判据的三态语义，钉住车机滚轮切台的反馈时序：
 *
 * 切台那一刻播放态就是 BUFFERING（PlayerManager.playStation 立即置位），所以
 * 「在缓冲中」必须算点亮——否则高亮要等起播成功才落到新台行上，用户会先盯着旧台。
 * 同时保留两条负向语义：暂停（READY 未播）与全部源失败（IDLE）都不亮，
 * 避免暂停后旧描边残留在列表上。
 */
class NowPlayingStateTest {
    private fun st(id: String) = RadioStation(
        id = id, name = id, category = "news", streamUrl = "https://a/$id"
    )

    @Test
    fun playingLightsUp() {
        assertTrue(NowPlayingState("a", isPlaying = true, isBuffering = false).matches(st("a")))
    }

    @Test
    fun bufferingLightsUpImmediately() {
        assertTrue(NowPlayingState("a", isPlaying = false, isBuffering = true).matches(st("a")))
    }

    @Test
    fun pausedDoesNotLight() {
        assertFalse(NowPlayingState("a", isPlaying = false, isBuffering = false).matches(st("a")))
    }

    @Test
    fun otherStationIsNotLit() {
        assertFalse(NowPlayingState("a", isPlaying = true, isBuffering = true).matches(st("b")))
    }

    @Test
    fun nullStationLightsNothing() {
        assertFalse(NowPlayingState(null, isPlaying = true, isBuffering = true).matches(st("a")))
    }
}
