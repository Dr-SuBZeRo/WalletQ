package com.walletq

import android.app.Application
import com.walletq.core.backup.RestoreRecoveryCoordinator
import dagger.hilt.android.HiltAndroidApp
import java.io.File

@HiltAndroidApp
class WalletQApplication : Application() {

    override fun onCreate() {
        RestoreRecoveryCoordinator.recoverIfNeeded(this)
        cleanupBackupStagingBeforeInit()
        super.onCreate()
    }

    private fun cleanupBackupStagingBeforeInit() {
        runCatching {
            val stagingDir = File(noBackupFilesDir, "backup_staging")
            if (stagingDir.exists()) {
                stagingDir.deleteRecursively()
            }
        }
    }
}
