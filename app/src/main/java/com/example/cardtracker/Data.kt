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
    val owedOverride: Double? = null,  // owed amount typed by hand; null = calculated from purchases
    @ColumnInfo(defaultValue = "1") val autoImport: Boolean = true,  // live SMS import on/off for this card
    val color: Int? = null,  // free card color; null = automatic
    @ColumnInfo(defaultValue = "0") val prepaid: Double = 0.0,  // paid more than owed; offsets future owed
    // The last statement the bank sent for this card, read from its SMS.
    val statementAmount: Double? = null,
    val statementMinimum: Double? = null,
    val statementDue: String? = null,    // yyyy-MM-dd
    val statementMonth: String? = null,  // yyyy-MM
    val rewardPoints: Int? = null        // points balance; the bank's number, correctable by hand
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
    val category: String? = null,                                  // null/blank = automatic
    @ColumnInfo(defaultValue = "0") val isTransfer: Boolean = false,  // money moved to another account: owed, but not spending
    val photo: String? = null,                                      // file name of the attached photo
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,  // hidden in the Archive
    @ColumnInfo(defaultValue = "0") val rank: Double = 0.0,         // manual drag position; 0 = natural date order
    val smsBody: String? = null       // original SMS text when imported from one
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

    /** Active purchases imported from one exact SMS. */
    @Query("SELECT * FROM purchases WHERE smsKey = :key AND deletedAt IS NULL")
    suspend fun byKey(key: String): List<Purchase>

    /** Candidates for the cross-channel check: same amount, one of the nearby days. */
    @Query("SELECT * FROM purchases WHERE amount = :amount AND purchaseDate IN (:dates)")
    suspend fun byAmountDates(amount: Double, dates: List<String>): List<Purchase>
}

/** SMS keys of entries the user deleted forever, so imports never bring them back. */
@Entity(tableName = "deleted_sms_keys")
data class DeletedSmsKey(@PrimaryKey val smsKey: String, val deletedAt: Long = 0)

@Dao
interface DeletedSmsDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(key: DeletedSmsKey)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addAll(keys: List<DeletedSmsKey>)
    @Query("SELECT COUNT(*) FROM deleted_sms_keys WHERE smsKey = :key") suspend fun has(key: String): Int
    @Query("SELECT smsKey FROM deleted_sms_keys") suspend fun all(): List<String>
    @Query("DELETE FROM deleted_sms_keys") suspend fun clear()
    @Query("DELETE FROM deleted_sms_keys WHERE smsKey = :key") suspend fun remove(key: String)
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
    val deletedAt: Long? = null,    // set when moved to Trash
    @ColumnInfo(defaultValue = "0") val flagged: Boolean = false,  // marked red by the user
    val debitCardId: Int? = null,   // which debit card paid (debit expenses only)
    val photo: String? = null,      // file name of the attached photo
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    @ColumnInfo(defaultValue = "0") val rank: Double = 0.0,         // manual drag position; 0 = natural date order
    val smsBody: String? = null       // original SMS text when imported from one
)

@Entity(tableName = "debit_cards")
data class DebitCard(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val last4: String? = null,
    val smsSender: String? = null,
    val startBalance: Double = 0.0,   // balance = start + deposits - spent
    val color: Int = 0xFF2F7BFF.toInt(),
    @ColumnInfo(defaultValue = "1") val autoImport: Boolean = true,
    @ColumnInfo(defaultValue = "1") val depositsAdd: Boolean = true,
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0
)

@Entity(tableName = "debit_deposits", indices = [Index(value = ["smsKey"], unique = true)])
data class DebitDeposit(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val cardId: Int,
    val amount: Double,
    val date: String,
    val label: String = "",
    val smsKey: String? = null,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    @ColumnInfo(defaultValue = "0") val rank: Double = 0.0,         // manual drag position; 0 = natural date order
    val smsBody: String? = null       // original SMS text when imported from one
)

/** Money moved between accounts. Refs: "C:<cardId>" credit, "D:<cardId>" debit, "CASH", "EXT" (outside the app). */
@Entity(tableName = "transfers", indices = [Index(value = ["smsKey"], unique = true)])
data class Transfer(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val fromRef: String,
    val toRef: String,
    val amount: Double,
    val fee: Double = 0.0,
    val date: String,
    val note: String = "",
    val smsKey: String? = null,
    val purchaseId: Int? = null,     // credit side: the purchase row that raised the owed amount
    val feePurchaseId: Int? = null,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    @ColumnInfo(defaultValue = "0") val rank: Double = 0.0,         // manual drag position; 0 = natural date order
    val smsBody: String? = null       // original SMS text when imported from one
)

@Dao
interface TransferDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(t: Transfer): Long
    @Update suspend fun update(t: Transfer)
    @Delete suspend fun delete(t: Transfer)
    @Query("SELECT * FROM transfers ORDER BY date DESC, id DESC") fun observeAll(): Flow<List<Transfer>>

    @Query("SELECT * FROM transfers WHERE amount = :amount AND date IN (:dates)")
    suspend fun byAmountDates(amount: Double, dates: List<String>): List<Transfer>
    @Query("SELECT * FROM transfers") suspend fun all(): List<Transfer>
    @Query("DELETE FROM transfers") suspend fun deleteAll()
}

/** What a debit card holds: start + deposits + money in - money out - spending. */
fun debitBalanceOf(c: DebitCard, deposits: List<DebitDeposit>, expenses: List<Expense>, transfers: List<Transfer>): Double {
    val ref = "D:" + c.id
    return c.startBalance + deposits.filter { it.cardId == c.id }.sumOf { it.amount } +
        transfers.filter { it.toRef == ref }.sumOf { it.amount } - transfers.filter { it.fromRef == ref }.sumOf { it.amount } -
        expenses.filter { it.debitCardId == c.id && it.deletedAt == null }.sumOf { it.amount }
}

/** Cash in hand: start + money in - money out - cash expenses. */
fun cashBalanceOf(start: Double, expenses: List<Expense>, transfers: List<Transfer>): Double =
    start + transfers.filter { it.toRef == "CASH" }.sumOf { it.amount } - transfers.filter { it.fromRef == "CASH" }.sumOf { it.amount } -
        expenses.filter { it.type != "DEBIT" && it.deletedAt == null }.sumOf { it.amount }

@Dao
interface DebitDao {
    @Insert suspend fun insert(c: DebitCard): Long
    @Update suspend fun update(c: DebitCard)
    @Delete suspend fun delete(c: DebitCard)
    @Query("SELECT * FROM debit_cards ORDER BY sortOrder, id") fun observeAll(): Flow<List<DebitCard>>
    @Query("SELECT * FROM debit_cards ORDER BY sortOrder, id") suspend fun all(): List<DebitCard>
    @Query("DELETE FROM debit_cards") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertDeposit(d: DebitDeposit): Long
    @Update suspend fun updateDeposit(d: DebitDeposit)
    @Delete suspend fun deleteDeposit(d: DebitDeposit)
    @Query("SELECT * FROM debit_deposits ORDER BY date DESC, id DESC") fun observeDeposits(): Flow<List<DebitDeposit>>
    @Query("SELECT * FROM debit_deposits") suspend fun allDeposits(): List<DebitDeposit>
    @Query("DELETE FROM debit_deposits") suspend fun deleteAllDeposits()
    @Query("SELECT * FROM debit_deposits WHERE cardId = :cardId AND amount = :amount AND date = :date")
    suspend fun similarDeposits(cardId: Int, amount: Double, date: String): List<DebitDeposit>

    /** Candidates for the cross-channel check: same amount, one of the nearby days. */
    @Query("SELECT * FROM debit_deposits WHERE amount = :amount AND date IN (:dates)")
    suspend fun depositsByAmountDates(amount: Double, dates: List<String>): List<DebitDeposit>
}

@Entity(tableName = "recurring")
data class Recurring(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val amount: Double,
    val yearly: Boolean,
    val nextDate: String           // first/next due date, yyyy-MM-dd
)

@Entity(tableName = "income")
data class Income(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val label: String,
    val amount: Double,
    val date: String               // yyyy-MM-dd
)

@Dao
interface RecurringDao {
    @Insert suspend fun insert(r: Recurring)
    @Update suspend fun update(r: Recurring)
    @Delete suspend fun delete(r: Recurring)
    @Query("SELECT * FROM recurring ORDER BY nextDate, id") fun observeAll(): Flow<List<Recurring>>
    @Query("SELECT * FROM recurring") suspend fun all(): List<Recurring>
    @Query("DELETE FROM recurring") suspend fun deleteAll()
}

@Dao
interface IncomeDao {
    @Insert suspend fun insert(i: Income)
    @Update suspend fun update(i: Income)
    @Delete suspend fun delete(i: Income)
    @Query("SELECT * FROM income ORDER BY date DESC, id DESC") fun observeAll(): Flow<List<Income>>
    @Query("SELECT * FROM income") suspend fun all(): List<Income>
    @Query("DELETE FROM income") suspend fun deleteAll()
}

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

    /** Candidates for the cross-channel check: same amount, one of the nearby days. */
    @Query("SELECT * FROM expenses WHERE amount = :amount AND date IN (:dates)")
    suspend fun byAmountDates(amount: Double, dates: List<String>): List<Expense>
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

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS recurring (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, amount REAL NOT NULL, yearly INTEGER NOT NULL, nextDate TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS income (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, label TEXT NOT NULL, amount REAL NOT NULL, date TEXT NOT NULL)")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE expenses ADD COLUMN flagged INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cards ADD COLUMN autoImport INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE expenses ADD COLUMN debitCardId INTEGER")
        db.execSQL("CREATE TABLE IF NOT EXISTS debit_cards (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, last4 TEXT, smsSender TEXT, startBalance REAL NOT NULL, color INTEGER NOT NULL, autoImport INTEGER NOT NULL DEFAULT 1, depositsAdd INTEGER NOT NULL DEFAULT 1, sortOrder INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE IF NOT EXISTS debit_deposits (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, cardId INTEGER NOT NULL, amount REAL NOT NULL, date TEXT NOT NULL, label TEXT NOT NULL, smsKey TEXT)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_debit_deposits_smsKey ON debit_deposits (smsKey)")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cards ADD COLUMN color INTEGER")
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN isTransfer INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE purchases ADD COLUMN photo TEXT")
        db.execSQL("ALTER TABLE expenses ADD COLUMN photo TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS transfers (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, fromRef TEXT NOT NULL, toRef TEXT NOT NULL, amount REAL NOT NULL, fee REAL NOT NULL, date TEXT NOT NULL, note TEXT NOT NULL, smsKey TEXT, purchaseId INTEGER, feePurchaseId INTEGER)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_transfers_smsKey ON transfers (smsKey)")
    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE expenses ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE debit_deposits ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE transfers ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN rank REAL NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE expenses ADD COLUMN rank REAL NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE debit_deposits ADD COLUMN rank REAL NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE transfers ADD COLUMN rank REAL NOT NULL DEFAULT 0")
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cards ADD COLUMN prepaid REAL NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE purchases ADD COLUMN smsBody TEXT")
        db.execSQL("ALTER TABLE expenses ADD COLUMN smsBody TEXT")
        db.execSQL("ALTER TABLE debit_deposits ADD COLUMN smsBody TEXT")
        db.execSQL("ALTER TABLE transfers ADD COLUMN smsBody TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS deleted_sms_keys (smsKey TEXT NOT NULL PRIMARY KEY, deletedAt INTEGER NOT NULL DEFAULT 0)")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN flagged INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE purchases ADD COLUMN manualOrder INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_14_15 = object : androidx.room.migration.Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS invest_accounts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, startBalance REAL NOT NULL, color INTEGER NOT NULL, sortOrder INTEGER NOT NULL, archived INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS invest_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, accountId INTEGER NOT NULL, date TEXT NOT NULL, value REAL NOT NULL, note TEXT NOT NULL)")
    }
}

val MIGRATION_15_16 = object : androidx.room.migration.Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE invest_entries ADD COLUMN transfersAtEntry REAL NOT NULL DEFAULT 0")
        // Every existing value gets the snapshot the old rule assumed (transfers on or before its
        // date), so no account changes the number it shows today.
        val entries = mutableListOf<Triple<Int, Int, String>>()
        db.query("SELECT id, accountId, date FROM invest_entries").use { c ->
            while (c.moveToNext()) entries += Triple(c.getInt(0), c.getInt(1), c.getString(2) ?: "")
        }
        if (entries.isEmpty()) return
        val tr = mutableListOf<Transfer>()
        db.query("SELECT fromRef, toRef, amount, date FROM transfers").use { c ->
            while (c.moveToNext()) tr += Transfer(fromRef = c.getString(0) ?: "", toRef = c.getString(1) ?: "", amount = c.getDouble(2), date = c.getString(3) ?: "")
        }
        entries.forEach { (id, accountId, date) ->
            db.execSQL("UPDATE invest_entries SET transfersAtEntry = ? WHERE id = ?", arrayOf(Invest.netThrough(accountId, tr, date), id))
        }
    }
}

val MIGRATION_16_17 = object : androidx.room.migration.Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Investment accounts get a trash: null means live, a timestamp means it sits in the trash.
        db.execSQL("ALTER TABLE invest_accounts ADD COLUMN deletedAt INTEGER")
    }
}

val MIGRATION_17_18 = object : androidx.room.migration.Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // The card keeps the last statement it received, and its points balance.
        db.execSQL("ALTER TABLE cards ADD COLUMN statementAmount REAL")
        db.execSQL("ALTER TABLE cards ADD COLUMN statementMinimum REAL")
        db.execSQL("ALTER TABLE cards ADD COLUMN statementDue TEXT")
        db.execSQL("ALTER TABLE cards ADD COLUMN statementMonth TEXT")
        db.execSQL("ALTER TABLE cards ADD COLUMN rewardPoints INTEGER")
    }
}

@Database(entities = [Card::class, Purchase::class, Expense::class, Recurring::class, Income::class, DebitCard::class, DebitDeposit::class, Transfer::class, DeletedSmsKey::class, InvestAccount::class, InvestEntry::class], version = 18, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao
    abstract fun deletedSmsDao(): DeletedSmsDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun recurringDao(): RecurringDao
    abstract fun incomeDao(): IncomeDao
    abstract fun debitDao(): DebitDao
    abstract fun transferDao(): TransferDao
    abstract fun investDao(): InvestDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "cards.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18).build().also { INSTANCE = it }
            }
    }
}
