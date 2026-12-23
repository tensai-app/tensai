package io.github.tensaiapp.backup

import android.app.backup.BackupAgent
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class BackupFilesTest {

    private val chats = listOf(
        "databases/tensai.db",
        "databases/tensai.db-wal",
        "databases/tensai.db-shm",
        "databases/tensai.db-journal",
        "files/datastore/tensai_instructions.preferences_pb",
    )

    @Test
    fun aCloudBackupTakesNoChatsWhenTheSwitchIsOff() {
        val paths = BackupFiles.paths(deviceTransfer = false, includeChats = false)

        assertEquals(emptyList<String>(), paths.filter { it in chats })
        assertTrue("files/datastore/tensai_theme.preferences_pb" in paths)
        assertTrue("shared_prefs/permission_asks.xml" in paths)
    }

    @Test
    fun aCloudBackupTakesTheChatsWhenTheSwitchIsOn() {
        assertTrue(BackupFiles.paths(deviceTransfer = false, includeChats = true).containsAll(chats))
    }

    @Test
    fun aPhoneTransferTakesTheChatsWhateverTheSwitch() {
        for (includeChats in listOf(false, true, null)) {
            assertTrue(BackupFiles.paths(deviceTransfer = true, includeChats = includeChats).containsAll(chats))
        }
    }

    @Test
    fun anUnreadableSwitchCountsAsOff() {
        assertEquals(
            BackupFiles.paths(deviceTransfer = false, includeChats = false),
            BackupFiles.paths(deviceTransfer = false, includeChats = null),
        )
    }

    @Test
    fun modelsSessionsAndSecretsNeverGo() {
        for (deviceTransfer in listOf(false, true)) {
            val paths = BackupFiles.paths(deviceTransfer, includeChats = true)

            val kept = paths.filter { path ->
                path.startsWith("files/models") || path.startsWith("files/sessions") ||
                    BackupFiles.SECRET_STORES.any { it in path }
            }
            assertEquals(emptyList<String>(), kept)
        }
    }

    @Test
    fun onlyTheDeviceTransferFlagMakesATransfer() {
        val encrypted = BackupAgent.FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED
        val transfer = BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER

        assertFalse(BackupFiles.isDeviceTransfer(0))
        assertFalse(BackupFiles.isDeviceTransfer(encrypted))
        assertTrue(BackupFiles.isDeviceTransfer(transfer))
        assertTrue(BackupFiles.isDeviceTransfer(transfer or encrypted))
    }

    /** `super.onFullBackup` copies everything the XML allows, the chats included, whatever the switch. */
    @Test
    fun theAgentNeverFallsBackOnThePlatformsChoiceOfFiles() {
        val agent = File("src/main/kotlin/io/github/tensaiapp/backup/TensaiBackupAgent.kt").readText()

        assertFalse("super.onFullBackup(" in agent)
        assertTrue("fullBackupFile(it, data)" in agent)
    }

    /** Unit tests run from the module directory. */
    private val sources: List<String> = File("src").listFiles().orEmpty()
        .filter { it.name != "test" && it.name != "androidTest" }
        .flatMap { it.walk().filter { file -> file.extension == "kt" && file.name != "BackupFiles.kt" }.toList() }
        .map { file -> file.readLines().filterNot { it.startsWith("import ") }.joinToString("\n") }

    private fun matches(pattern: String): List<String> =
        sources.flatMap { source -> Regex(pattern).findAll(source).map { it.groupValues.last() }.toList() }

    @Test
    fun everyDataStoreInTheCodeIsClassed() {
        val names = matches("""preferencesDataStore\(name = "([^"]+)"\)""")

        assertEquals("a store not named by a literal", matches("""preferencesDataStore\(""").size, names.size)
        assertEquals(
            (BackupFiles.PERSONAL_STORES + BackupFiles.ORDINARY_STORES + BackupFiles.SECRET_STORES).sorted(),
            names.sorted(),
        )
    }

    @Test
    fun everyDatabaseAndPreferenceFileInTheCodeIsClassed() {
        assertEquals(BackupFiles.PERSONAL_DATABASES, matches(""""([\w-]+\.db)""""))
        assertEquals("a second database", 1, matches("""databaseBuilder\(""").size)

        val prefs = matches("""getSharedPreferences\("([^"]+)"""")
        assertEquals("preferences not named by a literal", matches("""getSharedPreferences\(""").size, prefs.size)
        assertEquals(BackupFiles.ORDINARY_SHARED_PREFS, prefs)

        // Other ways to create such a file, which the patterns above would not see.
        val others = "PreferenceDataStoreFactory|DataStoreFactory|preferencesDataStoreFile|dataStoreFile|" +
            "SQLiteOpenHelper|openOrCreateDatabase|PreferenceManager|getPreferences\\("
        assertEquals(emptyList<String>(), matches("($others)"))
    }

    private fun excluded(xml: String, section: String): List<String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$xml"))
        val nodes = (document.getElementsByTagName(section).item(0) as Element).getElementsByTagName("exclude")
        return (0 until nodes.length).map { nodes.item(it) as Element }.map {
            val root = when (val domain = it.getAttribute("domain")) {
                "file" -> "files"
                "database" -> "databases"
                "sharedpref" -> "shared_prefs"
                else -> error("unexpected domain $domain")
            }
            "$root/${it.getAttribute("path")}"
        }
    }

    /** A restore refuses what the XML excludes, so the rules may only refuse what the agent never sends. */
    @Test
    fun theRestoreRulesAcceptEverythingTheAgentSendsAndRefuseTheSecrets() {
        val sections = listOf(
            "data_extraction_rules.xml" to "cloud-backup",
            "data_extraction_rules.xml" to "device-transfer",
            "backup_rules.xml" to "full-backup-content",
        )
        val sent = BackupFiles.paths(deviceTransfer = true, includeChats = true)
        for ((xml, section) in sections) {
            val refused = excluded(xml, section)

            val lost = sent.filter { path -> refused.any { path == it || path.startsWith("$it/") } }
            assertEquals("$section of $xml", emptyList<String>(), lost)
            for (secret in BackupFiles.SECRET_STORES) {
                assertTrue("$secret in $section of $xml", "files/datastore/$secret.preferences_pb" in refused)
            }
        }
    }

    /** Without `fullBackupOnly`, an app with an agent gets key/value backup, and this one's saves nothing. */
    @Test
    fun theManifestHandsFullBackupToTheAgent() {
        val manifest = File("src/main/AndroidManifest.xml").readText()

        assertTrue("""android:backupAgent=".backup.TensaiBackupAgent"""" in manifest)
        assertTrue("""android:fullBackupOnly="true"""" in manifest)
    }
}
