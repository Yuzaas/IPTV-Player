package com.yuzaas.iptvplayer.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class EpgDb(ctx: Context, name: String) : SQLiteOpenHelper(ctx, name, null, 1) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE prog(ch TEXT NOT NULL, start INTEGER NOT NULL, stop INTEGER NOT NULL, title TEXT, descr TEXT)")
        db.execSQL("CREATE INDEX idx_prog ON prog(ch, start)")
        db.execSQL("CREATE TABLE chan(id TEXT NOT NULL, name TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS prog")
        db.execSQL("DROP TABLE IF EXISTS chan")
        onCreate(db)
    }

    class Writer(db: SQLiteDatabase) {
        private val ps = db.compileStatement("INSERT INTO prog(ch,start,stop,title,descr) VALUES(?,?,?,?,?)")
        private val cs = db.compileStatement("INSERT INTO chan(id,name) VALUES(?,?)")
        var count = 0
            private set

        fun channel(id: String, name: String) {
            cs.bindString(1, id)
            cs.bindString(2, name)
            cs.executeInsert()
        }

        fun programme(ch: String, start: Long, stop: Long, title: String, desc: String) {
            ps.bindString(1, ch)
            ps.bindLong(2, start)
            ps.bindLong(3, stop)
            ps.bindString(4, title)
            ps.bindString(5, desc)
            ps.executeInsert()
            count++
        }
    }

    /** Replaces the whole guide atomically; on exception the old data stays. */
    fun replaceAll(block: (Writer) -> Unit): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("prog", null, null)
            db.delete("chan", null, null)
            val w = Writer(db)
            block(w)
            db.setTransactionSuccessful()
            return w.count
        } finally {
            db.endTransaction()
        }
    }

    fun hasData(): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM prog LIMIT 1", null).use { it.moveToFirst() }

    fun programmes(ch: String, from: Long, to: Long): List<Programme> {
        val out = ArrayList<Programme>()
        readableDatabase.rawQuery(
            "SELECT start,stop,title,descr FROM prog WHERE ch=? AND start<? AND stop>? ORDER BY start",
            arrayOf(ch, to.toString(), from.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += Programme(c.getLong(0), c.getLong(1), c.getString(2) ?: "", c.getString(3) ?: "")
            }
        }
        return out
    }

    /** All (id, display-name) pairs plus ids that only appear in programmes. */
    fun channelRows(): Pair<List<Pair<String, String>>, Set<String>> {
        val rows = ArrayList<Pair<String, String>>()
        readableDatabase.rawQuery("SELECT id,name FROM chan", null).use { c ->
            while (c.moveToNext()) rows += (c.getString(0) ?: "") to (c.getString(1) ?: "")
        }
        val ids = HashSet<String>()
        readableDatabase.rawQuery("SELECT DISTINCT ch FROM prog", null).use { c ->
            while (c.moveToNext()) ids += c.getString(0) ?: ""
        }
        return rows to ids
    }
}
