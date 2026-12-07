package com.triggstech.tream

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Private, transactional cache. Stream URLs and profile credentials are encrypted per row. */
internal class CatalogStore(context: Context, private val key: () -> SecretKey) :
    SQLiteOpenHelper(context.applicationContext, java.io.File(context.noBackupFilesDir, "catalog-v2.db").absolutePath, null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE catalog (position INTEGER PRIMARY KEY, kind TEXT NOT NULL, payload BLOB NOT NULL)")
        db.execSQL("CREATE INDEX catalog_kind ON catalog(kind, position)")
        db.execSQL("CREATE TABLE metadata (id INTEGER PRIMARY KEY, payload BLOB NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    private fun encrypt(text: String, secret: SecretKey): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret)
        return cipher.iv + cipher.doFinal(text.toByteArray(Charsets.UTF_8))
    }
    private fun decrypt(data: ByteArray, secret: SecretKey): String {
        require(data.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, data.copyOfRange(0, 12)))
        return String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
    }
    @Synchronized fun save(profile: String?, items: List<MainActivity.Channel>) {
        require(items.isNotEmpty())
        val secret = key()
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("catalog", null, null)
            db.delete("metadata", null, null)
            db.compileStatement("INSERT INTO catalog(position,kind,payload) VALUES(?,?,?)").use { stmt ->
                items.forEachIndexed { i, c ->
                    val row = JSONArray().put(c.name).put(c.group).put(c.url).put(c.kind).put(c.seriesId).put(c.logo).put(c.epgId).put(c.description).put(c.archiveDays)
                    stmt.bindLong(1, i.toLong()); stmt.bindString(2, c.kind); stmt.bindBlob(3, encrypt(row.toString(), secret)); stmt.executeInsert()
                }
            }
            db.insertOrThrow("metadata", null, ContentValues().apply { put("id", 1); put("payload", encrypt(JSONObject().put("provider", profile ?: JSONObject.NULL).toString(), secret)) })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun load(): Pair<JSONObject?, List<MainActivity.Channel>>? {
        val db = readableDatabase
        val secret = key()
        val profile = db.rawQuery("SELECT payload FROM metadata WHERE id=1", null).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val obj = JSONObject(decrypt(cursor.getBlob(0), secret))
            if (obj.isNull("provider")) null else JSONObject(obj.getString("provider"))
        }
        val items = ArrayList<MainActivity.Channel>()
        db.rawQuery("SELECT payload FROM catalog ORDER BY position", null).use { cursor ->
            while (cursor.moveToNext()) {
                val a = JSONArray(decrypt(cursor.getBlob(0), secret))
                items.add(MainActivity.Channel(a.getString(0),a.getString(1),a.getString(2),a.getString(3),a.getString(4),a.getString(5),a.getString(6),a.getString(7),a.getInt(8)))
            }
        }
        return if (items.isEmpty()) null else Pair(profile, items)
    }
}
