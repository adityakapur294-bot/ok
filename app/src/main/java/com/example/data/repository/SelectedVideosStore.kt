package com.example.data.repository

import com.example.domain.model.VideoClip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared application-scoped store for the active merge clip queue so both
 * VideoSelectionViewModel (PhotoPicker state) and VideoMergerViewModel (Export/Merge)
 * stay synchronized without duplicate state.
 */
class SelectedVideosStore {
    private val _clips = MutableStateFlow<List<VideoClip>>(emptyList())
    val clips: StateFlow<List<VideoClip>> = _clips.asStateFlow()

    fun appendUniqueClips(newClips: List<VideoClip>): Int {
        if (newClips.isEmpty()) return 0
        var addedCount = 0
        _clips.update { current ->
            val existingUris = current.mapTo(HashSet()) { it.uriString }
            val unique = newClips.filter { existingUris.add(it.uriString) }
            addedCount = unique.size
            current + unique
        }
        return addedCount
    }

    fun reorder(fromIndex: Int, toIndex: Int) {
        _clips.update { current ->
            val mutable = current.toMutableList()
            if (fromIndex !in mutable.indices || toIndex !in mutable.indices || fromIndex == toIndex) {
                return@update current
            }
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            mutable
        }
    }

    fun removeById(clipId: String) {
        _clips.update { current -> current.filterNot { it.id == clipId } }
    }

    fun clear() {
        _clips.value = emptyList()
    }
}
