package com.orca.music.features.home

import com.orca.music.core.data.repository.AudioStreamRepository
import com.orca.music.features.home.data.remote.HomeNetworkService
import com.orca.music.features.home.domain.model.HomeTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePodcastSupportTest {

    @Test
    fun recognizesPodcastCategoryLabels() {
        assertTrue(HomeNetworkService.isPodcastCategoryLabel("Podcasts"))
        assertTrue(HomeNetworkService.isPodcastCategoryLabel(" podcast "))
        assertFalse(HomeNetworkService.isPodcastCategoryLabel("Workout"))
        assertFalse(HomeNetworkService.isPodcastCategoryLabel(null))
    }

    @Test
    fun routesPodcastShowsToPlaylistViewAndEpisodesToPlayback() {
        val show = HomeTrack("MPSP123456", "My Show", "Host", "", 0, true, "podcast", browseId = "MPSP123456")
        val episode = HomeTrack("dQw4w9WgXcQ", "Episode 1", "Host", "", 2400, true, "episode")

        assertTrue(AudioStreamRepository.isCollectionBrowseId("MPSP123456"))
        assertEquals(HomeCardAction.PLAYLIST, homeCardAction(show))
        assertEquals(HomeCardAction.PLAY, homeCardAction(episode))
    }
}
