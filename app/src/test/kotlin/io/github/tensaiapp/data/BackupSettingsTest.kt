package io.github.tensaiapp.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupSettingsTest {

    private val dir: File = Files.createTempDirectory("tensai-backup-test").toFile()
    private val scope = CoroutineScope(Dispatchers.IO + Job())

    @After
    fun tearDown() {
        scope.cancel()
        dir.deleteRecursively()
    }

    private fun settings(name: String) = BackupSettings(
        PreferenceDataStoreFactory.create(scope = scope) { File(dir, "$name.preferences_pb") },
    )

    @Test
    fun chatsAreNotBackedUpUntilTheUserSaysSo() = runBlocking {
        val settings = settings("backup")
        assertEquals(false, settings.includeChatsOrNull())

        settings.setIncludeChats(true)

        assertEquals(true, settings.includeChatsOrNull())
    }

    @Test
    fun aSwitchThatCannotBeReadIsNull() = runBlocking {
        File(dir, "corrupt.preferences_pb").writeText("not a preferences file")

        assertNull(settings("corrupt").includeChatsOrNull())
    }
}
