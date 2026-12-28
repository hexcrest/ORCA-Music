package com.orca.music.core.components

import com.orca.music.core.utils.OrcaLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orca.music.core.music.MusicService
import com.orca.music.core.music.SearchResult
import com.orca.music.core.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TrackActionViewModel @Inject constructor(
    private val musicService: MusicService,
    private val playbackController: PlaybackController
) : ViewModel() {

    fun isQueued(trackId: String): Boolean {
        return playbackController.playbackState.value.queueItems.any { it.mediaId == trackId }
    }

    fun addToQueue(result: SearchResult) {
        viewModelScope.launch {
            try {
                val mediaItem = musicService.buildMediaItem(result)
                playbackController.addToQueue(mediaItem)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                com.orca.music.core.utils.OrcaLog.w("ORCA", "Operation failed", e)
            }
        }
    }
    
    fun removeFromQueue(trackId: String) {
        playbackController.removeFromQueue(trackId)
    }
}
