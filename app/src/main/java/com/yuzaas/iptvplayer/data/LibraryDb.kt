package com.yuzaas.iptvplayer.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Per-user edits of a channel: custom name, hidden flag, position inside its group. */
data class ChannelOverride(val name: String? = null, val hidden: Boolean = false, val sort: Int? = null)

/**
 * Per-playlist local library (SQLite, WAL, every write in a transaction):
 * channel cache, user overrides, hidden groups, VOD resume positions.
 */
class LibraryDb(ctx: Context, name: String) : SQLiteOpenHelper(ctx, name, null, 1) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE channels(pos INTEGER PRIMARY KEY, id TEXT NOT NULL, number INTEGER, name TEXT, logo TEXT, grp TEXT, " +
                "url TEXT, tvg_id TEXT, tvg_name TEXT, ctype TEXT, csrc TEXT, cdays INTEGER, ua TEXT, ref TEXT)"
        )
        db.execSQL("CREATE TABLE overrides(id TEXT PRIMARY KEY, name TEXT, hidden INTEGER NOT NULL DEFAULT 0, sort INTEGER)")
        db.execSQL("CREATE TABLE hidden_groups(name TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE progress(key TEXT PRIMARY KEY, pos INTEGER NOT NULL, dur INTEGER NOT NULL, ts INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // future migrations go here; never drop user data (overrides/progress)
    }

    // ------------------------------------------------------------ channels

    fun hasChannels(): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM channels LIMIT 1", null).use { it.moveToFirst() }

    fun loadChannels(): List<Channel> {
        val out = ArrayList<Channel>()
        readableDatabase.rawQuery(
            "SELECT id,number,name,logo,grp,url,tvg_id,tvg_name,ctype,csrc,cdays,ua,ref FROM channels ORDER BY pos",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out += Channel(
                    id = c.getString(0),
                    number = c.getInt(1),
                    name = c.getString(2) ?: "",
                    logo = c.getString(3) ?: "",
                    group = c.getString(4) ?: "",
                    url = c.getString(5) ?: "",
                    tvgId = c.getString(6) ?: "",
                    tvgName = c.getString(7) ?: "",
                    catchupType = c.getString(8) ?: "",
                    catchupSource = c.getString(9) ?: "",
                    catchupDays = c.getInt(10),
                    userAgent = c.getString(11) ?: "",
                    referrer = c.getString(12) ?: "",
                )
            }
        }
        return out
    }

    fun replaceChannels(list: List<Channel>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("channels", null, null)
            val st = db.compileStatement(
                "INSERT INTO channels(pos,id,number,name,logo,grp,url,tvg_id,tvg_name,ctype,csrc,cdays,ua,ref) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
            )
            list.forEachIndexed { i, ch ->
                st.clearBindings()
                st.bindLong(1, i.toLong())
                st.bindString(2, ch.id)
                st.bindLong(3, ch.number.toLong())
                st.bindString(4, ch.name)
                st.bindString(5, ch.logo)
                st.bindString(6, ch.group)
                st.bindString(7, ch.url)
                st.bindString(8, ch.tvgId)
                st.bindString(9, ch.tvgName)
                st.bindString(10, ch.catchupType)
                st.bindString(11, ch.catchupSource)
                st.bindLong(12, ch.catchupDays.toLong())
                st.bindString(13, ch.userAgent)
                st.bindString(14, ch.referrer)
                st.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ------------------------------------------------------------ overrides

    fun overrides(): Map<String, ChannelOverride> {
        val out = HashMap<String, ChannelOverride>()
        readableDatabase.rawQuery("SELECT id,name,hidden,sort FROM overrides", null).use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = ChannelOverride(
                    name = c.getString(1),
                    hidden = c.getInt(2) != 0,
                    sort = if (c.isNull(3)) null else c.getInt(3),
                )
            }
        }
        return out
    }

    fun saveOverride(id: String, o: ChannelOverride) {
        val db = writableDatabase
        if (o.name == null && !o.hidden && o.sort == null) {
            db.delete("overrides", "id=?", arrayOf(id))
            return
        }
        val cv = ContentValues()
        cv.put("id", id)
        if (o.name != null) cv.put("name", o.name) else cv.putNull("name")
        cv.put("hidden", if (o.hidden) 1 else 0)
        if (o.sort != null) cv.put("sort", o.sort) else cv.putNull("sort")
        db.insertWithOnConflict("overrides", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Stores a whole group's order in one transaction. */
    fun saveOrder(ids: List<String>, current: Map<String, ChannelOverride>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEachIndexed { i, id ->
                val o = (current[id] ?: ChannelOverride()).copy(sort = i)
                saveOverride(id, o)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun hiddenGroups(): Set<String> {
        val out = HashSet<String>()
        readableDatabase.rawQuery("SELECT name FROM hidden_groups", null).use { c ->
            while (c.moveToNext()) out += c.getString(0) ?: ""
        }
        return out
    }

    fun setGroupHidden(name: String, hidden: Boolean) {
        if (hidden) {
            val cv = ContentValues()
            cv.put("name", name)
            writableDatabase.insertWithOnConflict("hidden_groups", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        } else {
            writableDatabase.delete("hidden_groups", "name=?", arrayOf(name))
        }
    }

    // ------------------------------------------------------------ VOD resume

    fun progress(key: String): Pair<Long, Long>? =
        readableDatabase.rawQuery("SELECT pos,dur FROM progress WHERE key=?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getLong(0) to c.getLong(1) else null
        }

    fun saveProgress(key: String, pos: Long, dur: Long) {
        val cv = ContentValues()
        cv.put("key", key)
        cv.put("pos", pos)
        cv.put("dur", dur)
        cv.put("ts", System.currentTimeMillis())
        writableDatabase.insertWithOnConflict("progress", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ------------------------------------------------------------ backup helpers

    fun exportOverrides(): List<Pair<String, ChannelOverride>> = overrides().toList()

    fun importOverrides(list: List<Pair<String, ChannelOverride>>, groups: Set<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("overrides", null, null)
            db.delete("hidden_groups", null, null)
            list.forEach { (id, o) -> saveOverride(id, o) }
            groups.forEach { setGroupHidden(it, true) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
