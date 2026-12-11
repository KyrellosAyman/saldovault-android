package com.saldovault.app

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import com.saldovault.app.data.VaultState

@Composable internal fun RetentionControls(s:VaultState,model:VaultModel) {
    Caption(tr("Keeps the newest 3 verified backups in the SaldoVault folder. Older verified copies are removed only after a new upload is checked.","يحتفظ بأحدث ٣ نسخ موثقة داخل مجلد SaldoVault. تُحذف النسخ الأقدم بعد التحقق من النسخة الجديدة فقط."))
}
