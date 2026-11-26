package com.example.cardtracker

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// ---------- Tables ----------

@Entity(tableName = "cards")
data class Card(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val last4: String? = null,
    val smsSender: String? = null,
    val cycleStartDay: Int,   // statement period starts on this day (1 or 16)
    val lastPayDay: Int,      // last day to pay (26 or 1)
    val creditLimit: Double
)

val Card.label: String
    get() = if (last4 != null) "$name-$last4" else name

@Entity(
    tableName = "purchases",
    foreignKeys = [ForeignKey(
        entity = Card::class,
        parentColumns = ["id"],
        childColumns = ["cardId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("cardId"), Index(value = ["smsKey"], unique = true)]
)
data class Purchase(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val cardId: Int,
    val amount: Double,
    val purchaseDate: String,            // yyyy-MM-dd
    val settlementDate: String? = null,  // null = same as purchaseDate
    val description: String = "",
    val months: Int = 1,                 // 1 = normal purchase, >1 = installments
    val paidInstallments: Int = 0,
    val delayReason: String? = null,
    val smsKey: String? = null           // set when imported from an SMS (used for dedupe)
)

@Entity(tableName = "sms_log")
data class SmsLog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val status: String          // ADDED, UNPARSED, IGNORED, DUPLICATE
)

// ---------- DAOs ----------

@Dao
interface CardDao {
    @Insert suspend fun insert(card: Card)
    @Update suspend fun update(card: Card)
    @Delete suspend fun delete(card: Card)

    @Query("SELECT * FROM cards ORDER BY id")
    fun observeAll(): Flow<List<Card>>

    @Query("SELECT * FROM cards ORDER BY id")
    suspend fun all(): List<Card>
}

@Dao
interface PurchaseDao {
    @Insert suspend fun insert(purchase: Purchase)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(purchase: Purchase): Long
    @Update suspend fun update(purchase: Purchase)
    @Update suspend fun updateAll(purchases: List<Purchase>)
    @Delete suspend fun delete(purchase: Purchase)

    @Query("SELECT * FROM purchases ORDER BY purchaseDate DESC, id DESC")
    fun observeAll(): Flow<List<Purchase>>
}

@Dao
interface SmsLogDao {
    @Insert suspend fun insert(log: SmsLog)

    @Query("SELECT * FROM sms_log ORDER BY receivedAt DESC, id DESC LIMIT 200")
    fun observeRecent(): Flow<List<SmsLog>>

    @Query("DELETE FROM sms_log")
    suspend fun clear()

    @Query("DELETE FROM sms_log WHERE id NOT IN (SELECT id FROM sms_log ORDER BY receivedAt DESC, id DESC LIMIT 300)")
    suspend fun trim()
}

// ---------- Database ----------

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN smsKey TEXT")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_purchases_smsKey ON purchases (smsKey)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS sms_log (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "sender TEXT NOT NULL, body TEXT NOT NULL, " +
                "receivedAt INTEGER NOT NULL, status TEXT NOT NULL)"
        )
    }
}

@Database(entities = [Card::class, Purchase::class, SmsLog::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun smsLogDao(): SmsLogDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "cards.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}
