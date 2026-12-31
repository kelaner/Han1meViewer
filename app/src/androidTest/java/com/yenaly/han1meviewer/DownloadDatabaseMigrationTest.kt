package com.yenaly.han1meviewer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yenaly.han1meviewer.logic.dao.DownloadDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DownloadDatabaseMigrationTest {
    @Test
    fun upgradesVersion5WithoutLosingDownloads() = verifyUpgrade(5)

    @Test
    fun upgradesVersion8WithoutLosingDownloadsOrMetadata() = verifyUpgrade(8)

    private fun verifyUpgrade(oldVersion: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "download-migration-${UUID.randomUUID()}.db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                createLegacyDatabase(db, oldVersion)
            }
            val room = DownloadDatabase.open(context, name)
            try {
                val db = room.openHelper.writableDatabase
                assertEquals(9, db.version)
                db.query("SELECT name, orderIndex FROM download_groups WHERE id = 7").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("Saved group", row.getString(0))
                    assertEquals(2, row.getInt(1))
                }
                db.query("SELECT name FROM DownloadCategoryEntity JOIN HanimeCategoryCrossRef ON id = categoryId WHERE videoId = 11").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("Saved category", row.getString(0))
                }
                db.query("SELECT * FROM HanimeDownloadEntity ORDER BY id").use { row ->
                    assertEquals(2, row.count)
                    assertTrue(row.moveToFirst())
                    assertEquals(11, row.getInt(row.getColumnIndexOrThrow("id")))
                    assertEquals(7, row.getInt(row.getColumnIndexOrThrow("groupId")))
                    assertEquals("content://test/finished", row.getString(row.getColumnIndexOrThrow("videoUri")))
                    assertEquals(4, row.getInt(row.getColumnIndexOrThrow("state")))
                    if (oldVersion == 8) {
                        assertEquals("Author", row.getString(row.getColumnIndexOrThrow("author")))
                        assertEquals("Genre", row.getString(row.getColumnIndexOrThrow("genre")))
                        assertEquals("2026-10-18", row.getString(row.getColumnIndexOrThrow("uploadTime")))
                        assertEquals(1, row.getInt(row.getColumnIndexOrThrow("metadataResolved")))
                        assertEquals("720p,1080p", row.getString(row.getColumnIndexOrThrow("availableQualities")))
                        assertEquals(1234L, row.getLong(row.getColumnIndexOrThrow("sourceRefreshedAt")))
                    } else {
                        assertTrue(row.isNull(row.getColumnIndexOrThrow("author")))
                        assertEquals(0, row.getInt(row.getColumnIndexOrThrow("metadataResolved")))
                        assertEquals("", row.getString(row.getColumnIndexOrThrow("availableQualities")))
                    }
                    assertTrue(row.moveToNext())
                    assertEquals(12, row.getInt(row.getColumnIndexOrThrow("id")))
                    assertEquals(3, row.getInt(row.getColumnIndexOrThrow("state")))
                    assertEquals(30L, row.getLong(row.getColumnIndexOrThrow("downloadedLength")))
                }
                db.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
            } finally {
                room.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun createLegacyDatabase(db: SQLiteDatabase, version: Int) {
        db.execSQL("CREATE TABLE download_groups (name TEXT NOT NULL, orderIndex INTEGER NOT NULL, id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)")
        db.execSQL(
            """
            CREATE TABLE HanimeDownloadEntity (
                groupId INTEGER NOT NULL, coverUrl TEXT NOT NULL, coverUri TEXT,
                title TEXT NOT NULL, addDate INTEGER NOT NULL, videoCode TEXT NOT NULL,
                videoUri TEXT NOT NULL, quality TEXT NOT NULL, videoUrl TEXT NOT NULL,
                length INTEGER NOT NULL, downloadedLength INTEGER NOT NULL, state INTEGER NOT NULL,
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                FOREIGN KEY(groupId) REFERENCES download_groups(id) ON UPDATE NO ACTION ON DELETE SET DEFAULT
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX index_HanimeDownloadEntity_groupId ON HanimeDownloadEntity(groupId)")
        db.execSQL("CREATE TABLE DownloadCategoryEntity (name TEXT NOT NULL, id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)")
        db.execSQL("CREATE TABLE HanimeCategoryCrossRef (videoId INTEGER NOT NULL, categoryId INTEGER NOT NULL, PRIMARY KEY(videoId, categoryId))")
        db.execSQL("CREATE INDEX index_HanimeCategoryCrossRef_categoryId ON HanimeCategoryCrossRef(categoryId)")
        db.execSQL("INSERT INTO download_groups VALUES ('Saved group', 2, 7)")
        db.execSQL("INSERT INTO DownloadCategoryEntity VALUES ('Saved category', 3)")
        db.execSQL("INSERT INTO HanimeCategoryCrossRef VALUES (11, 3)")
        db.execSQL("INSERT INTO HanimeDownloadEntity VALUES (7, '', NULL, 'Finished', 100, 'finished', 'content://test/finished', '720p', '', 100, 100, 4, 11)")
        db.execSQL("INSERT INTO HanimeDownloadEntity VALUES (7, '', NULL, 'Paused', 200, 'paused', 'content://test/paused', '1080p', '', 100, 30, 3, 12)")
        if (version == 8) {
            db.execSQL("ALTER TABLE HanimeDownloadEntity ADD COLUMN author TEXT")
            db.execSQL("ALTER TABLE HanimeDownloadEntity ADD COLUMN genre TEXT")
            db.execSQL("ALTER TABLE HanimeDownloadEntity ADD COLUMN metadataResolved INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE HanimeDownloadEntity ADD COLUMN uploadTime TEXT")
            db.execSQL("ALTER TABLE HanimeDownloadEntity ADD COLUMN availableQualities TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE HanimeDownloadEntity ADD COLUMN sourceRefreshedAt INTEGER")
            db.execSQL("UPDATE HanimeDownloadEntity SET author='Author', genre='Genre', metadataResolved=1, uploadTime='2026-10-18', availableQualities='720p,1080p', sourceRefreshedAt=1234 WHERE id=11")
        }
        db.version = version
    }
}
