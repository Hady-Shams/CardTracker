package com.example.cardtracker

import android.content.Context
import androidx.room.ColumnInfo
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
    val smsSender: String? = null,    // one or more SMS senders, comma separated
    val cycleStartDay: Int,   // statement period starts on this day (1 or 16)
    val lastPayDay: Int,      // last day to pay (26 or 1)
    val creditLimit: Double,
    val dueOverride: String? = null,  // yyyy-MM-dd, replaces the next due date until marked paid
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,   // position on the main screen
    val owedOverride: Double? = null   // owed amount typed by hand; null = calculated from purchases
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
    val smsKey: String? = null,          // set when imported from an SMS (used for dedupe)
    val installmentAmount: Double? = null, // monthly installment; null = amount / months
    val deletedAt: Long? = null,         // set when moved to Trash
    @ColumnInfo(defaultValue = "0") val refunded: Double = 0.0,  // total refunded so far (full or partial)
    @ColumnInfo(defaultValue = "0") val flagged: Boolean = false,  // marked red by the user
    @ColumnInfo(defaultValue = "0") val manualOrder: Int = 0,      // order among purchases of the same date
    val category: String? = null                                   // null/blank = automatic
)

// ---------- DAOs ----------

@Dao
interface CardDao {
    @Insert suspend fun insert(card: Card)
    @Update suspend fun update(card: Card)
    @Delete suspend fun delete(card: Card)

    @Query("SELECT * FROM cards ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<Card>>

    @Query("SELECT * FROM cards ORDER BY sortOrder, id")
    suspend fun all(): List<Card>

    @Query("DELETE FROM cards")
    suspend fun deleteAll()
}

@Dao
interface PurchaseDao {
    @Insert suspend fun insert(purchase: Purchase)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(purchase: Purchase): Long
    @Update suspend fun update(purchase: Purchase)
    @Update suspend fun updateAll(purchases: List<Purchase>)
    @Delete suspend fun delete(purchase: Purchase)

    @Query("SELECT * FROM purchases WHERE deletedAt IS NULL ORDER BY purchaseDate DESC, id DESC")
    fun observeAll(): Flow<List<Purchase>>

    @Query("SELECT * FROM purchases WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrash(): Flow<List<Purchase>>

    @Query("DELETE FROM purchases WHERE deletedAt IS NOT NULL")
    suspend fun emptyTrash()

    @Query("SELECT * FROM purchases WHERE deletedAt IS NULL")
    suspend fun allActive(): List<Purchase>

    @Query("SELECT * FROM purchases")
    suspend fun everything(): List<Purchase>

    @Query("DELETE FROM purchases")
    suspend fun deleteAll()

    /** Same amount, day and merchant, trashed ones included. */
    @Query("SELECT * FROM purchases WHERE amount = :amount AND purchaseDate = :date AND LOWER(description) = LOWER(:desc)")
    suspend fun similar(amount: Double, date: String, desc: String): List<Purchase>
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

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN refunded REAL NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE cards ADD COLUMN dueOverride TEXT")
        db.execSQL("ALTER TABLE cards ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE purchases ADD COLUMN installmentAmount REAL")
        db.execSQL("ALTER TABLE purchases ADD COLUMN deletedAt INTEGER")
        db.execSQL("DROP TABLE IF EXISTS sms_log")
    }
}

@Entity(tableName = "expenses", indices = [Index(value = ["smsKey"], unique = true)])
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val amount: Double,
    val date: String,              // yyyy-MM-dd
    val merchant: String = "",
    val category: String = "",
    val type: String = "CASH",     // CASH or DEBIT
    val note: String = "",
    val smsKey: String? = null,
    val deletedAt: Long? = null     // set when moved to Trash
)

@Dao
interface ExpenseDao {
    @Insert suspend fun insert(e: Expense)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(e: Expense): Long
    @Update suspend fun update(e: Expense)
    @Update suspend fun updateAll(list: List<Expense>)
    @Delete suspend fun delete(e: Expense)

    @Query("SELECT * FROM expenses WHERE deletedAt IS NULL ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrash(): Flow<List<Expense>>

    @Query("DELETE FROM expenses WHERE deletedAt IS NOT NULL")
    suspend fun emptyTrash()

    @Query("SELECT * FROM expenses")
    suspend fun all(): List<Expense>

    @Query("DELETE FROM expenses")
    suspend fun deleteAll()

    @Query("SELECT * FROM expenses WHERE amount = :amount AND date = :date AND LOWER(merchant) = LOWER(:merchant)")
    suspend fun similar(amount: Double, date: String, merchant: String): List<Expense>
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN category TEXT")
        db.execSQL("ALTER TABLE cards ADD COLUMN owedOverride REAL")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS expenses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, amount REAL NOT NULL, " +
                "date TEXT NOT NULL, merchant TEXT NOT NULL, category TEXT NOT NULL, type TEXT NOT NULL, note TEXT NOT NULL, smsKey TEXT)"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_expenses_smsKey ON expenses (smsKey)")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE expenses ADD COLUMN deletedAt INTEGER")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN flagged INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE purchases ADD COLUMN manualOrder INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(entities = [Card::class, Purchase::class, Expense::class], version = 6, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun expenseDao(): ExpenseDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "cards.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build().also { INSTANCE = it }
            }
    }
}
