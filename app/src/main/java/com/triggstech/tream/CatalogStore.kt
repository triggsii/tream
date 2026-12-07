package com.triggstech.tream

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class CatalogStore(
    context: Context,
    private val key: () -> SecretKey
) : SQLiteOpenHelper(
    context.applicationContext,
    File(context.noBackupFilesDir, "catalog-v2.db").absolutePath,
    null,
    1
) {
    init { setWriteAheadLoggingEnabled(true) }

    @Synchronized fun clear() {
        val db = writableDatabase
        db.beginTransaction()
        try { db.delete("catalog", null, null); db.delete("metadata", null, null); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE catalog (position INTEGER PRIMARY KEY, kind TEXT NOT NULL, payload BLOB NOT NULL)")
        db.execSQL("CREATE INDEX catalog_kind ON catalog(kind, position)")
        db.execSQL("CREATE TABLE metadata (id INTEGER PRIMARY KEY, payload BLOB NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun save(providerJson: String?, items: List<Channel>) {
        require(items.isNotEmpty())
        val masterKey = key()
        val dek = generateDek()
        val wrappedDek = encryptBytes(dek.encoded, masterKey)

        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("catalog", null, null)
            db.delete("metadata", null, null)

            val stmt = db.compileStatement("INSERT INTO catalog(position,kind,payload) VALUES(?,?,?)")
            stmt.use { insert ->
                var chunkIndex = 0L
                val chunkSize = 500
                var i = 0
                while (i < items.size) {
                    var end = i
                    var bytes = 2
                    val chunkArray = JSONArray()
                    while (end < items.size && end - i < chunkSize) {
                        val row = channelToJson(items[end])
                        val size = row.toString().toByteArray(Charsets.UTF_8).size + 1
                        require(size < 900_000) { "Catalog record exceeds safe storage size" }
                        if (end > i && bytes + size > 900_000) break
                        chunkArray.put(row); bytes += size; end++
                    }
                    insert.clearBindings()
                    insert.bindLong(1, chunkIndex++)
                    insert.bindString(2, "chunk")
                    insert.bindBlob(3, encryptString(chunkArray.toString(), dek))
                    insert.executeInsert()
                    i = end
                }
            }

            val meta = JSONObject().apply {
                put("provider", providerJson ?: JSONObject.NULL)
                put("format", 2)
                put("dek", Base64.encodeToString(wrappedDek, Base64.NO_WRAP))
            }
            val cv = ContentValues().apply {
                put("id", 1)
                put("payload", encryptString(meta.toString(), masterKey))
            }
            db.insertOrThrow("metadata", null, cv)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun load(): Pair<JSONObject?, List<Channel>>? {
        val db = readableDatabase
        val masterKey = key()

        val metaJson: JSONObject = db.rawQuery("SELECT payload FROM metadata WHERE id=1", null).use { c ->
            if (!c.moveToFirst()) return null
            JSONObject(decryptString(c.getBlob(0), masterKey))
        }

        val provider = if (metaJson.isNull("provider")) null else JSONObject(metaJson.getString("provider"))
        val format = metaJson.optInt("format", 1)
        val rowKey: SecretKey = if (format >= 2 && !metaJson.isNull("dek")) {
            val wrappedDek = Base64.decode(metaJson.getString("dek"), Base64.NO_WRAP)
            SecretKeySpec(decryptBytes(wrappedDek, masterKey), "AES")
        } else {
            masterKey
        }

        val items = ArrayList<Channel>()
        db.rawQuery("SELECT kind, payload FROM catalog ORDER BY position", null).use { c ->
            while (c.moveToNext()) {
                val kind = c.getString(0)
                val decrypted = decryptString(c.getBlob(1), rowKey)
                val arr = JSONArray(decrypted)
                if (kind == "chunk" || format >= 2) {
                    for (idx in 0 until arr.length()) {
                        items.add(jsonToChannel(arr.getJSONArray(idx)))
                    }
                } else {
                    items.add(jsonToChannel(arr))
                }
            }
        }

        return if (items.isEmpty()) null else Pair(provider, items)
    }

    private fun channelToJson(ch: Channel): JSONArray = JSONArray().apply {
        put(ch.name)
        put(ch.group)
        put(ch.url)
        put(ch.kind)
        put(ch.seriesId)
        put(ch.logo)
        put(ch.epgId)
        put(ch.description)
        put(ch.archiveDays)
    }

    private fun jsonToChannel(arr: JSONArray): Channel = Channel(
        arr.getString(0),
        arr.getString(1),
        arr.getString(2),
        arr.getString(3),
        arr.getString(4),
        arr.getString(5),
        arr.getString(6),
        arr.getString(7),
        arr.getInt(8)
    )

    private fun generateDek(): SecretKey {
        val raw = ByteArray(32)
        SecureRandom().nextBytes(raw)
        return SecretKeySpec(raw, "AES")
    }

    private fun encryptString(text: String, secretKey: SecretKey): ByteArray =
        encryptBytes(text.toByteArray(Charsets.UTF_8), secretKey)

    private fun decryptString(blob: ByteArray, secretKey: SecretKey): String =
        String(decryptBytes(blob, secretKey), Charsets.UTF_8)

    private fun encryptBytes(plain: ByteArray, secretKey: SecretKey): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ct = cipher.doFinal(plain)
        return iv + ct
    }

    private fun decryptBytes(blob: ByteArray, secretKey: SecretKey): ByteArray {
        require(blob.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(128, blob.copyOfRange(0, 12))
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        return cipher.doFinal(blob, 12, blob.size - 12)
    }
}
