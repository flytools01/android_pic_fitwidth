package app.fitwidth

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Phase {
    Empty,
    Loading,
    Ready,
    Resizing,
    Saved,
}

data class EditorUiState(
    val phase: Phase = Phase.Empty,
    val original: ImageDetails? = null,
    val preview: Bitmap? = null,
    val saved: SavedCopy? = null,
    val savedPreview: Bitmap? = null,
    val message: String? = null,
    val error: String? = null,
    val showSettings: Boolean = false,
)

sealed interface EditorEvent {
    data object RequestReadPermission : EditorEvent
    data object RequestWritePermission : EditorEvent
}

class EditorViewModel(app: Application) : AndroidViewModel(app) {
    private val editor = ImageEditor(app)

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<EditorEvent>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<EditorEvent> = _events.asSharedFlow()

    private var loadJob: Job? = null
    private var resizeJob: Job? = null
    private var promptId = 0
    private var pendingUri: Uri? = null
    private var pendingPromptId = 0

    fun onPhotoPicked(uri: Uri) {
        promptId += 1
        startLoad(uri, promptForPermission = true, ticket = promptId)
    }

    fun onReadPermissionResult(granted: Boolean) {
        val uri = pendingUri
        val ticket = pendingPromptId
        pendingUri = null
        if (uri == null || ticket != promptId) return
        if (!granted) {
            _state.value = EditorUiState(
                error = str(R.string.read_denied),
                showSettings = true,
            )
            return
        }
        startLoad(uri, promptForPermission = false, ticket = ticket)
    }

    fun onResizeClicked() {
        val current = _state.value
        val original = current.original ?: return
        if (current.phase == Phase.Loading || current.phase == Phase.Resizing) return
        if (original.width <= ImageScale.TARGET_WIDTH_PX) {
            _state.update {
                it.copy(
                    message = str(R.string.already_small, original.width, original.height),
                    error = null,
                    showSettings = false,
                )
            }
            return
        }
        if (!MediaPermissions.hasWritePermission(getApplication())) {
            viewModelScope.launch { _events.emit(EditorEvent.RequestWritePermission) }
            return
        }
        startResize(original.uri)
    }

    fun onWritePermissionResult(granted: Boolean) {
        val original = _state.value.original ?: return
        if (!granted) {
            _state.update {
                it.copy(
                    phase = Phase.Ready,
                    error = str(R.string.write_denied),
                    message = null,
                    showSettings = true,
                )
            }
            return
        }
        if (original.width <= ImageScale.TARGET_WIDTH_PX) return
        startResize(original.uri)
    }

    private fun startLoad(uri: Uri, promptForPermission: Boolean, ticket: Int) {
        resizeJob?.cancel()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = EditorUiState(phase = Phase.Loading)
            try {
                val details = withContext(Dispatchers.IO) { editor.readDetails(uri) }
                val preview = withContext(Dispatchers.IO) {
                    try {
                        editor.decodeForDisplay(uri)
                    } catch (security: SecurityException) {
                        throw security
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "Preview decode failed", error)
                        null
                    }
                }
                if (ticket != promptId) return@launch
                val message = when {
                    details.width <= ImageScale.TARGET_WIDTH_PX ->
                        str(R.string.already_small, details.width, details.height)
                    preview == null -> str(R.string.preview_unavailable)
                    else -> null
                }
                _state.value = EditorUiState(
                    phase = Phase.Ready,
                    original = details,
                    preview = preview,
                    message = message,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (security: SecurityException) {
                if (ticket != promptId) return@launch
                if (promptForPermission) {
                    pendingUri = uri
                    pendingPromptId = ticket
                    _state.value = EditorUiState(phase = Phase.Empty)
                    _events.emit(EditorEvent.RequestReadPermission)
                } else {
                    _state.value = EditorUiState(
                        error = str(R.string.read_denied),
                        showSettings = true,
                    )
                }
            } catch (failed: ImageProcessingException) {
                if (ticket != promptId) return@launch
                Log.w(TAG, failed.message, failed)
                _state.value = EditorUiState(error = failed.message ?: str(R.string.generic_error))
            } catch (error: Exception) {
                if (ticket != promptId) return@launch
                Log.e(TAG, "Load failed", error)
                _state.value = EditorUiState(error = str(R.string.generic_error))
            }
        }
    }

    private fun startResize(uri: Uri) {
        resizeJob?.cancel()
        val ticket = promptId
        resizeJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    phase = Phase.Resizing,
                    saved = null,
                    savedPreview = null,
                    error = null,
                    message = null,
                    showSettings = false,
                )
            }
            try {
                when (val outcome = withContext(Dispatchers.IO) { editor.resizeAndSave(uri) }) {
                    is ResizeOutcome.AlreadyWithinWidth -> {
                        if (ticket != promptId) return@launch
                        _state.update {
                            it.copy(
                                phase = Phase.Ready,
                                message = str(
                                    R.string.already_small,
                                    outcome.width,
                                    outcome.height,
                                ),
                            )
                        }
                    }
                    is ResizeOutcome.Saved -> {
                        if (ticket != promptId) {
                            outcome.bitmap.recycle()
                            return@launch
                        }
                        _state.update {
                            it.copy(
                                phase = Phase.Saved,
                                saved = outcome.copy,
                                savedPreview = outcome.bitmap,
                                message = null,
                                error = null,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (security: SecurityException) {
                if (ticket != promptId) return@launch
                Log.w(TAG, "Save permission missing", security)
                _state.update {
                    it.copy(
                        phase = Phase.Ready,
                        error = str(R.string.write_denied),
                        showSettings = true,
                    )
                }
            } catch (failed: ImageProcessingException) {
                if (ticket != promptId) return@launch
                Log.w(TAG, failed.message, failed)
                _state.update {
                    it.copy(phase = Phase.Ready, error = failed.message)
                }
            } catch (error: Exception) {
                if (ticket != promptId) return@launch
                Log.e(TAG, "Resize failed", error)
                _state.update {
                    it.copy(phase = Phase.Ready, error = str(R.string.generic_error))
                }
            }
        }
    }

    private fun str(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    private companion object {
        const val TAG = "FitWidth"
    }
}
