package com.jarvis.ai

import android.content.Context
import androidx.room.*
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

@Entity(tableName = "sales")
data class Sale(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, val fuel: String, val litres: Double, val amount: Double
)

@Dao
interface SaleDao {
    @Insert suspend fun insert(s: Sale): Long
    @Query("SELECT * FROM sales WHERE date BETWEEN :from AND :to ORDER BY date")
    suspend fun range(from: String, to: String): List<Sale>
    @Query("SELECT * FROM sales ORDER BY date") suspend fun all(): List<Sale>
}

@Database(entities = [Sale::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun sales(): SaleDao
    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "jarvis.db")
                .build().also { inst = it }
        }
    }
}

class SecureStore(ctx: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        ctx, "jarvis_secure",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    var apiKey: String
        get() = prefs.getString("api_key", "") ?: ""
        set(v) { prefs.edit().putString("api_key", v.trim()).apply() }
}
