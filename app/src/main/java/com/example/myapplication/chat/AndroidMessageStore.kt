package com.example.myapplication.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

class AndroidMessageStore(context: Context) : MessageStore {
    private val appContext = context.applicationContext
    private val databaseHelper = ChatDatabaseHelper(appContext)

    override suspend fun loadMessages(): List<ChatMessage> {
        migrateLegacyMessagesIfNeeded()
        return databaseHelper.readableDatabase.query(
            TABLE_MESSAGES,
            MESSAGE_COLUMNS,
            null,
            null,
            null,
            null,
            "$COLUMN_CREATED_AT ASC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ChatMessage(
                            id = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_ID)),
                            role = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_ROLE)).toChatRole(),
                            content = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CONTENT)),
                            imageUri = cursor.getStringOrNull(COLUMN_IMAGE_URI),
                            imageDataUrl = cursor.getStringOrNull(COLUMN_IMAGE_DATA_URL),
                            status = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_STATUS)).toMessageStatus(),
                            reaction = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_REACTION)).toReaction(),
                            createdAtMillis = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_CREATED_AT)),
                        ),
                    )
                }
            }
        }
    }

    override suspend fun saveMessage(message: ChatMessage) {
        migrateLegacyMessagesIfNeeded()
        databaseHelper.writableDatabase.insertWithOnConflict(
            TABLE_MESSAGES,
            null,
            message.toContentValues(),
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    override suspend fun updateReaction(messageId: String, reaction: Reaction) {
        migrateLegacyMessagesIfNeeded()
        val values = ContentValues().apply {
            put(COLUMN_REACTION, reaction.name)
        }
        databaseHelper.writableDatabase.update(
            TABLE_MESSAGES,
            values,
            "$COLUMN_ID = ?",
            arrayOf(messageId),
        )
    }

    private fun migrateLegacyMessagesIfNeeded() {
        val preferences = appContext.getSharedPreferences(LEGACY_PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_LEGACY_MIGRATED, false) || databaseHasMessages()) {
            return
        }
        val rawMessages = preferences.getString(KEY_MESSAGES, null).orEmpty()
        if (rawMessages.isBlank()) {
            preferences.edit().putBoolean(KEY_LEGACY_MIGRATED, true).apply()
            return
        }
        val legacyMessages = parseLegacyMessages(rawMessages)
        if (legacyMessages.isNotEmpty()) {
            databaseHelper.writableDatabase.beginTransaction()
            try {
                legacyMessages.forEach { message ->
                    databaseHelper.writableDatabase.insertWithOnConflict(
                        TABLE_MESSAGES,
                        null,
                        message.toContentValues(),
                        SQLiteDatabase.CONFLICT_REPLACE,
                    )
                }
                databaseHelper.writableDatabase.setTransactionSuccessful()
            } finally {
                databaseHelper.writableDatabase.endTransaction()
            }
        }
        preferences.edit().putBoolean(KEY_LEGACY_MIGRATED, true).apply()
    }

    private fun parseLegacyMessages(rawMessages: String): List<ChatMessage> {
        return runCatching {
            val array = JSONArray(rawMessages)
            buildList {
                for (index in 0 until array.length()) {
                    add(array.getJSONObject(index).toChatMessage())
                }
            }.sortedBy { it.createdAtMillis }
        }.getOrDefault(emptyList())
    }

    private fun databaseHasMessages(): Boolean {
        return databaseHelper.readableDatabase.rawQuery(
            "SELECT 1 FROM $TABLE_MESSAGES LIMIT 1",
            null,
        ).use { cursor ->
            cursor.moveToFirst()
        }
    }

    private fun ChatMessage.toContentValues(): ContentValues {
        return ContentValues().apply {
            put(COLUMN_ID, id)
            put(COLUMN_ROLE, role.name)
            put(COLUMN_CONTENT, content)
            put(COLUMN_IMAGE_URI, imageUri)
            put(COLUMN_IMAGE_DATA_URL, imageDataUrl)
            put(COLUMN_STATUS, status.name)
            put(COLUMN_REACTION, reaction.name)
            put(COLUMN_CREATED_AT, createdAtMillis)
        }
    }

    private fun JSONObject.toChatMessage(): ChatMessage {
        return ChatMessage(
            id = getString("id"),
            role = ChatRole.valueOf(getString("role")),
            content = getString("content"),
            imageUri = optString("imageUri").takeIf { it.isNotBlank() },
            imageDataUrl = optString("imageDataUrl").takeIf { it.isNotBlank() },
            status = MessageStatus.valueOf(optString("status", MessageStatus.SUCCESS.name)),
            reaction = Reaction.valueOf(optString("reaction", Reaction.NONE.name)),
            createdAtMillis = getLong("createdAtMillis"),
        )
    }

    private fun android.database.Cursor.getStringOrNull(columnName: String): String? {
        val columnIndex = getColumnIndex(columnName)
        if (columnIndex < 0 || isNull(columnIndex)) {
            return null
        }
        return getString(columnIndex)
    }

    private fun String.toChatRole(): ChatRole {
        return runCatching { ChatRole.valueOf(this) }.getOrDefault(ChatRole.USER)
    }

    private fun String.toMessageStatus(): MessageStatus {
        return runCatching { MessageStatus.valueOf(this) }.getOrDefault(MessageStatus.SUCCESS)
    }

    private fun String.toReaction(): Reaction {
        return runCatching { Reaction.valueOf(this) }.getOrDefault(Reaction.NONE)
    }

    private class ChatDatabaseHelper(context: Context) : SQLiteOpenHelper(
        context,
        DATABASE_NAME,
        null,
        DATABASE_VERSION,
    ) {
        override fun onCreate(database: SQLiteDatabase) {
            database.execSQL(
                """
                CREATE TABLE $TABLE_MESSAGES (
                    $COLUMN_ID TEXT PRIMARY KEY NOT NULL,
                    $COLUMN_ROLE TEXT NOT NULL,
                    $COLUMN_CONTENT TEXT NOT NULL,
                    $COLUMN_IMAGE_URI TEXT,
                    $COLUMN_IMAGE_DATA_URL TEXT,
                    $COLUMN_STATUS TEXT NOT NULL,
                    $COLUMN_REACTION TEXT NOT NULL,
                    $COLUMN_CREATED_AT INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            database.execSQL(
                "CREATE INDEX $INDEX_MESSAGES_CREATED_AT ON $TABLE_MESSAGES($COLUMN_CREATED_AT)",
            )
        }

        override fun onUpgrade(database: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                database.execSQL("ALTER TABLE $TABLE_MESSAGES ADD COLUMN $COLUMN_IMAGE_URI TEXT")
                database.execSQL("ALTER TABLE $TABLE_MESSAGES ADD COLUMN $COLUMN_IMAGE_DATA_URL TEXT")
            }
        }
    }

    private companion object {
        const val DATABASE_NAME = "chat_messages.db"
        const val DATABASE_VERSION = 2
        const val TABLE_MESSAGES = "messages"
        const val COLUMN_ID = "id"
        const val COLUMN_ROLE = "role"
        const val COLUMN_CONTENT = "content"
        const val COLUMN_IMAGE_URI = "image_uri"
        const val COLUMN_IMAGE_DATA_URL = "image_data_url"
        const val COLUMN_STATUS = "status"
        const val COLUMN_REACTION = "reaction"
        const val COLUMN_CREATED_AT = "created_at"
        const val INDEX_MESSAGES_CREATED_AT = "index_messages_created_at"
        val MESSAGE_COLUMNS = arrayOf(
            COLUMN_ID,
            COLUMN_ROLE,
            COLUMN_CONTENT,
            COLUMN_IMAGE_URI,
            COLUMN_IMAGE_DATA_URL,
            COLUMN_STATUS,
            COLUMN_REACTION,
            COLUMN_CREATED_AT,
        )
        const val LEGACY_PREFERENCES_NAME = "chat_messages"
        const val KEY_MESSAGES = "messages"
        const val KEY_LEGACY_MIGRATED = "legacy_messages_migrated_to_sqlite"
    }
}
