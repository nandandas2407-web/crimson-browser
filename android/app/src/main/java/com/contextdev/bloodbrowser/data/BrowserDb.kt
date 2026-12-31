package com.contextdev.bloodbrowser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

class BrowserDb(context: Context) :
    SQLiteOpenHelper(context, "blood_browser.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL UNIQUE,
                folder TEXT NOT NULL DEFAULT 'General',
                is_reading_list INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                visited_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_history_time ON history(visited_at DESC)")
        db.execSQL(
            """
            CREATE TABLE downloads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                file_name TEXT NOT NULL,
                url TEXT NOT NULL,
                file_path TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                status TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE speed_dial (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL UNIQUE,
                color_hex INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE tabs (
                id TEXT PRIMARY KEY,
                url TEXT NOT NULL,
                title TEXT NOT NULL,
                is_desktop INTEGER NOT NULL,
                engine TEXT NOT NULL,
                group_name TEXT NOT NULL,
                position INTEGER NOT NULL
            )
            """.trimIndent()
        )
        seedDefaults(db)
    }

    private fun seedDefaults(db: SQLiteDatabase) {
        val defaults = listOf(
            Triple("Blood Lang", "https://blood-lang.org", 0xFFB91C1C.toInt()),
            Triple("Blood Browser", "https://github.com/context-dot-dev/blood-browser", 0xFF1F2937.toInt()),
            Triple("Example", "https://example.com", 0xFF2563EB.toInt()),
            Triple("Wikipedia", "https://en.m.wikipedia.org", 0xFF475569.toInt()),
            Triple("Hacker News", "https://news.ycombinator.com", 0xFFEA580C.toInt()),
            Triple("DuckDuckGo", "https://duckduckgo.com", 0xFFDE5833.toInt()),
            Triple("MDN Docs", "https://developer.mozilla.org", 0xFF0F766E.toInt()),
            Triple("Context.dev", "https://context.dev", 0xFF4F46E5.toInt())
        )
        defaults.forEach { (title, url, color) ->
            val cv = ContentValues().apply {
                put("title", title)
                put("url", url)
                put("color_hex", color)
            }
            db.insertWithOnConflict("speed_dial", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
        val bms = listOf(
            Bookmark(title = "Blood Browser GitHub", url = "https://github.com/context-dot-dev/blood-browser", folder = "Blood"),
            Bookmark(title = "Blood Language", url = "https://blood-lang.org", folder = "Blood"),
            Bookmark(title = "Example Domain", url = "https://example.com", folder = "General")
        )
        bms.forEach { b ->
            val cv = ContentValues().apply {
                put("title", b.title)
                put("url", b.url)
                put("folder", b.folder)
                put("is_reading_list", 0)
                put("created_at", b.createdAt)
            }
            db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // --- Bookmarks ---
    fun addBookmark(b: Bookmark): Long {
        val cv = ContentValues().apply {
            put("title", b.title.ifBlank { b.url })
            put("url", b.url)
            put("folder", b.folder.ifBlank { "General" })
            put("is_reading_list", if (b.isReadingList) 1 else 0)
            put("created_at", b.createdAt)
        }
        return writableDatabase.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun isBookmarked(url: String): Boolean {
        if (url.isBlank()) return false
        readableDatabase.rawQuery("SELECT 1 FROM bookmarks WHERE url=? LIMIT 1", arrayOf(url)).use {
            return it.moveToFirst()
        }
    }

    fun removeBookmarkByUrl(url: String) {
        writableDatabase.delete("bookmarks", "url=?", arrayOf(url))
    }

    fun removeBookmark(id: Long) {
        writableDatabase.delete("bookmarks", "id=?", arrayOf(id.toString()))
    }

    fun getBookmarks(query: String = "", readingListOnly: Boolean = false): List<Bookmark> {
        val list = mutableListOf<Bookmark>()
        val args = mutableListOf<String>()
        val where = StringBuilder("1=1")
        if (readingListOnly) where.append(" AND is_reading_list=1")
        if (query.isNotBlank()) {
            where.append(" AND (title LIKE ? OR url LIKE ? OR folder LIKE ?)")
            val q = "%${query.trim()}%"
            args.add(q); args.add(q); args.add(q)
        }
        readableDatabase.rawQuery(
            "SELECT id,title,url,folder,is_reading_list,created_at FROM bookmarks WHERE $where ORDER BY created_at DESC",
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Bookmark(
                        id = c.getLong(0),
                        title = c.getString(1),
                        url = c.getString(2),
                        folder = c.getString(3),
                        isReadingList = c.getInt(4) == 1,
                        createdAt = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    fun exportBookmarksJson(): String {
        val arr = JSONArray()
        getBookmarks().forEach { b ->
            arr.put(JSONObject().apply {
                put("title", b.title)
                put("url", b.url)
                put("folder", b.folder)
                put("reading_list", b.isReadingList)
                put("created_at", b.createdAt)
            })
        }
        return arr.toString(2)
    }

    fun importBookmarksJson(json: String): Int {
        val arr = JSONArray(json)
        var count = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (url.isBlank()) continue
            addBookmark(
                Bookmark(
                    title = o.optString("title", url),
                    url = url,
                    folder = o.optString("folder", "Imported"),
                    isReadingList = o.optBoolean("reading_list", false),
                    createdAt = o.optLong("created_at", System.currentTimeMillis())
                )
            )
            count++
        }
        return count
    }

    // --- History ---
    fun addHistory(title: String, url: String) {
        if (url.isBlank() || url.startsWith("blood://") || url == "about:blank") return
        val now = System.currentTimeMillis()
        // Deduplicate immediately consecutive visits to same URL
        readableDatabase.rawQuery("SELECT id,url FROM history ORDER BY visited_at DESC LIMIT 1", null).use { c ->
            if (c.moveToFirst() && c.getString(1) == url) {
                val cv = ContentValues().apply {
                    put("title", title.ifBlank { url })
                    put("visited_at", now)
                }
                writableDatabase.update("history", cv, "id=?", arrayOf(c.getLong(0).toString()))
                return
            }
        }
        val cv = ContentValues().apply {
            put("title", title.ifBlank { url })
            put("url", url)
            put("visited_at", now)
        }
        writableDatabase.insert("history", null, cv)
    }

    fun getHistory(query: String = "", limit: Int = 200): List<HistoryEntry> {
        val list = mutableListOf<HistoryEntry>()
        val (where, args) = if (query.isBlank()) {
            "1=1" to emptyArray()
        } else {
            val q = "%${query.trim()}%"
            "(title LIKE ? OR url LIKE ?)" to arrayOf(q, q)
        }
        readableDatabase.rawQuery(
            "SELECT id,title,url,visited_at FROM history WHERE $where ORDER BY visited_at DESC LIMIT $limit",
            args
        ).use { c ->
            while (c.moveToNext()) {
                list.add(HistoryEntry(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        return list
    }

    fun removeHistory(id: Long) {
        writableDatabase.delete("history", "id=?", arrayOf(id.toString()))
    }

    fun clearHistory(sinceMs: Long = 0L) {
        if (sinceMs <= 0L) writableDatabase.delete("history", null, null)
        else writableDatabase.delete("history", "visited_at >= ?", arrayOf(sinceMs.toString()))
    }

    // --- Omnibox suggestions ---
    fun getSuggestions(query: String, limit: Int = 7): List<PageSuggestion> {
        val out = mutableListOf<PageSuggestion>()
        val seen = mutableSetOf<String>()
        val q = query.trim()
        getBookmarks(q).take(3).forEach { b ->
            if (seen.add(b.url)) out.add(PageSuggestion(b.title, b.url, isBookmark = true))
        }
        getHistory(q, 10).forEach { h ->
            if (out.size < limit && seen.add(h.url)) out.add(PageSuggestion(h.title, h.url))
        }
        return out
    }

    // --- Downloads ---
    fun addDownload(d: DownloadEntry): Long {
        val cv = ContentValues().apply {
            put("file_name", d.fileName)
            put("url", d.url)
            put("file_path", d.filePath)
            put("mime_type", d.mimeType)
            put("size_bytes", d.sizeBytes)
            put("status", d.status)
            put("created_at", d.createdAt)
        }
        return writableDatabase.insert("downloads", null, cv)
    }

    fun getDownloads(): List<DownloadEntry> {
        val list = mutableListOf<DownloadEntry>()
        readableDatabase.rawQuery(
            "SELECT id,file_name,url,file_path,mime_type,size_bytes,status,created_at FROM downloads ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    DownloadEntry(
                        id = c.getLong(0),
                        fileName = c.getString(1),
                        url = c.getString(2),
                        filePath = c.getString(3),
                        mimeType = c.getString(4),
                        sizeBytes = c.getLong(5),
                        status = c.getString(6),
                        createdAt = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    fun updateDownloadStatus(id: Long, status: String, sizeBytes: Long? = null, filePath: String? = null) {
        val cv = ContentValues().apply {
            put("status", status)
            if (sizeBytes != null && sizeBytes >= 0) put("size_bytes", sizeBytes)
            if (!filePath.isNullOrBlank()) put("file_path", filePath)
        }
        writableDatabase.update("downloads", cv, "id=?", arrayOf(id.toString()))
    }

    fun removeDownload(id: Long) {
        writableDatabase.delete("downloads", "id=?", arrayOf(id.toString()))
    }

    fun clearDownloads() {
        writableDatabase.delete("downloads", null, null)
    }

    // --- Speed Dial ---
    fun getSpeedDial(): List<SpeedDialItem> {
        val list = mutableListOf<SpeedDialItem>()
        readableDatabase.rawQuery("SELECT id,title,url,color_hex FROM speed_dial ORDER BY id ASC", null).use { c ->
            while (c.moveToNext()) {
                list.add(SpeedDialItem(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3)))
            }
        }
        return list
    }

    fun addSpeedDial(title: String, url: String, colorHex: Int): Long {
        val cv = ContentValues().apply {
            put("title", title)
            put("url", url)
            put("color_hex", colorHex)
        }
        return writableDatabase.insertWithOnConflict("speed_dial", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeSpeedDial(id: Long) {
        writableDatabase.delete("speed_dial", "id=?", arrayOf(id.toString()))
    }

    // --- Session tabs persistence (non-private only) ---
    fun saveTabs(tabs: List<BrowserTab>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("tabs", null, null)
            tabs.filter { !it.isPrivate }.forEachIndexed { idx, t ->
                val cv = ContentValues().apply {
                    put("id", t.id)
                    put("url", t.url)
                    put("title", t.title)
                    put("is_desktop", if (t.isDesktop) 1 else 0)
                    put("engine", t.engine.id)
                    put("group_name", t.groupName)
                    put("position", idx)
                }
                db.insert("tabs", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadTabs(): List<BrowserTab> {
        val list = mutableListOf<BrowserTab>()
        readableDatabase.rawQuery(
            "SELECT id,url,title,is_desktop,engine,group_name FROM tabs ORDER BY position ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    BrowserTab(
                        id = c.getString(0),
                        url = c.getString(1),
                        title = c.getString(2),
                        isPrivate = false,
                        isDesktop = c.getInt(3) == 1,
                        engine = EngineMode.fromId(c.getString(4)),
                        groupName = c.getString(5)
                    )
                )
            }
        }
        return list
    }
}
