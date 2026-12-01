package com.saldovault.app

import androidx.lifecycle.ViewModel
import java.io.File

/** Holds only the pending, user-initiated picker operation through Activity recreation. */
internal class BackupPickerState : ViewModel() {
    data class Export(val file: File, val returned: () -> Unit, val saved: () -> Unit)
    data class Restore(val opened: (File) -> Unit, val returned: () -> Unit)

    var export: Export? = null
    var restore: Restore? = null

    override fun onCleared() {
        export?.file?.delete()
        export = null
        restore = null
    }
}
