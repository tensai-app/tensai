package io.github.tensaiapp.backup

import android.app.backup.BackupAgent

/**
 * Which of the app's files Android may copy. This is a list of what goes, not of what stays: a file that is not
 * named here is never backed up or transferred, so a new database or store has to be classed to travel at all
 * (`BackupFilesTest` fails until it is).
 *
 * What stays, whatever the setting:
 * - the secrets ([SECRET_STORES]): their Keystore key never leaves the phone, a copy could not be opened;
 * - `files/sessions/`: KV cache states of one engine build and model file, large and rebuilt from the chat;
 * - `files/models/`, on a phone-to-phone transfer too: gigabytes that can be downloaded again, and past the quota
 *   of a transport Android sends nothing at all, so the chats would be lost with them.
 *
 * A third-party backup tool that presents itself as a device transfer gets the personal files too, whatever the
 * setting.
 */
object BackupFiles {

    /** What the user wrote or the app gathered for them: chats, memory facts, tool results. */
    val PERSONAL_DATABASES = listOf("tensai.db")

    /** The global instructions. */
    val PERSONAL_STORES = listOf("tensai_instructions")

    /** Settings, always copied. `tensai_tools` holds the names of the apps excluded from notifications: a setting, by choice. */
    val ORDINARY_STORES = listOf(
        "tensai_backend",
        "tensai_backup",
        "tensai_changelog",
        "tensai_context",
        "tensai_downloads",
        "tensai_language",
        "tensai_memory",
        "tensai_notification_permission",
        "tensai_onboarding",
        "tensai_theme",
        "tensai_tools",
        "tensai_update",
    )

    val SECRET_STORES = listOf("tensai_hf_token", "tensai_search_keys")

    /** `SharedPreferences` files, settings too. */
    val ORDINARY_SHARED_PREFS = listOf("permission_asks")

    /**
     * Whether a backup with these transport flags is a transfer to a new phone. There is a flag for that and none
     * for the cloud: anything without it is the cloud.
     */
    fun isDeviceTransfer(transportFlags: Int): Boolean =
        transportFlags and BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER != 0

    /**
     * The files to copy, relative to the app's data directory. Some may not exist.
     *
     * @param deviceTransfer a transfer to a new phone, which takes the personal files whatever the setting.
     * @param includeChats the "Back up chats with Android" setting, null when it could not be read.
     */
    fun paths(deviceTransfer: Boolean, includeChats: Boolean?): List<String> {
        val settings = ORDINARY_STORES.map(::store) + ORDINARY_SHARED_PREFS.map { "shared_prefs/$it.xml" }
        if (!deviceTransfer && includeChats != true) return settings
        // The WAL holds the latest writes until SQLite folds it in, the journal does on a low-RAM phone.
        val databases = PERSONAL_DATABASES.flatMap { name ->
            listOf("", "-wal", "-shm", "-journal").map { "databases/$name$it" }
        }
        return settings + PERSONAL_STORES.map(::store) + databases
    }

    private fun store(name: String) = "files/datastore/$name.preferences_pb"
}
