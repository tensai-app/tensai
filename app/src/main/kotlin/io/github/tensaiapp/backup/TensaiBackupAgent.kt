package io.github.tensaiapp.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.os.ParcelFileDescriptor
import io.github.tensaiapp.data.BackupSettings
import io.github.tensaiapp.download.DownloadManager
import java.io.File
import kotlinx.coroutines.runBlocking

/**
 * Chooses the files of an Android backup at run time, which the XML rules cannot do: they are static, and the chats
 * only go to the cloud if the user said so.
 *
 * `super.onFullBackup` is not called: it copies everything the XML allows, and the XML has to allow the database for
 * a restore to accept it. `fullBackupFile` ignores the XML, so [BackupFiles] alone decides what goes. Restore is the
 * platform's, which does apply the XML.
 *
 * Android runs this with a bare `Application` (no `TensaiApp`, so no `RuntimeGraph`), on a binder thread.
 */
class TensaiBackupAgent : BackupAgent() {

    override fun onFullBackup(data: FullBackupDataOutput) {
        val deviceTransfer = BackupFiles.isDeviceTransfer(data.transportFlags)
        val includeChats = runBlocking { BackupSettings(this@TensaiBackupAgent).includeChatsOrNull() }
        BackupFiles.paths(deviceTransfer, includeChats)
            .map { File(dataDir, it) }
            .filter { it.isFile }
            .forEach { fullBackupFile(it, data) }
    }

    /** Marks the restore for the next start, see [DownloadManager.reconcile]: the database is not opened here. */
    override fun onRestoreFinished() {
        File(noBackupFilesDir, DownloadManager.RESTORED_MARKER).createNewFile()
    }

    // Key/value backup: never used, the manifest sets fullBackupOnly.
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}
