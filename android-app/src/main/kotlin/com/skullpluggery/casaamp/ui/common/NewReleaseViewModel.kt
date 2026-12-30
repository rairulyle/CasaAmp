package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.update.AppRelease
import com.skullpluggery.casaamp.core.update.AppReleases
import com.skullpluggery.casaamp.core.update.ReleaseCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class NewReleaseViewModel(private val releases: AppReleases) : ViewModel() {
    val offered: Boolean get() = releases.site != null

    private val _release = MutableStateFlow<AppRelease?>(null)
    val release: StateFlow<AppRelease?> = _release.asStateFlow()

    private val _checkNote = MutableStateFlow<Int?>(null)

    /** What the last check on request came to, as a text. */
    val checkNote: StateFlow<Int?> = _checkNote.asStateFlow()

    suspend fun due(): AppRelease? = releases.due()

    fun show(release: AppRelease) {
        _release.value = release
    }

    fun checkNow(onFound: () -> Unit) {
        if (_checkNote.value == R.string.settings_check_running) return
        _checkNote.value = R.string.settings_check_running
        viewModelScope.launch {
            val result = releases.checkNow()
            _checkNote.value = when (result) {
                is ReleaseCheck.Found -> null
                ReleaseCheck.UpToDate -> R.string.settings_check_up_to_date
                ReleaseCheck.Failed -> R.string.settings_check_failed
            }
            if (result is ReleaseCheck.Found) {
                show(result.release)
                onFound()
            }
        }
    }

    fun forgetCheck() = _checkNote.update { note -> note.takeIf { it == R.string.settings_check_running } }

    fun decline() {
        _release.value?.let(releases::decline)
    }
}
