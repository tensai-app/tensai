package io.github.tensaiapp.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.backupDataStore by preferencesDataStore(name = "tensai_backup")

/**
 * "Back up chats with Android": whether a cloud backup takes the chats, see
 * [io.github.tensaiapp.backup.BackupFiles]. Off by default. Same shape as [ThemeRepository], [DataStore] injectable
 * for the same reason.
 */
class BackupSettings(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.backupDataStore)

    private val includeChatsKey = booleanPreferencesKey("include_chats")

    val includeChats: Flow<Boolean> = dataStore.data.map { it[includeChatsKey] ?: false }

    /** [includeChats] as the backup agent reads it: null when the store cannot be read, which counts as off. */
    suspend fun includeChatsOrNull(): Boolean? = try {
        includeChats.first()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    suspend fun setIncludeChats(enabled: Boolean) {
        dataStore.edit { it[includeChatsKey] = enabled }
    }
}
