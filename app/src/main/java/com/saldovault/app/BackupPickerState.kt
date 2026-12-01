package com.saldovault.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.io.File

/** Holds only the pending, user-initiated picker operation through Activity recreation. */
internal class BackupPickerState : ViewModel() {
    data class Export(val file: File, val returned: () -> Unit, val saved: () -> Unit)
    data class Restore(val opened: (File) -> Unit, val returned: () -> Unit)

    var export: Export? = null
    var restore: Restore? = null
    var authorization: ((String) -> Unit)? by mutableStateOf(null)

    override fun onCleared() {
        export?.file?.delete()
        export = null
        restore = null
        authorization = null
    }
}
