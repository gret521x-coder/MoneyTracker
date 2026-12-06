// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE transactions ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE transactions ADD COLUMN owner TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE budgets ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE budgets ADD COLUMN owner TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS category_budgets (" +
                "month TEXT NOT NULL, category TEXT NOT NULL, " +
                "limitCentavos INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL DEFAULT 0, " +
                "owner TEXT NOT NULL DEFAULT '', " +
                "PRIMARY KEY(month, category))"
        )
    }
}

val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS recurring_rules (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "name TEXT NOT NULL, amountCentavos INTEGER NOT NULL, " +
                "type TEXT NOT NULL, category TEXT NOT NULL, note TEXT NOT NULL, " +
                "dayOfMonth INTEGER NOT NULL, " +
                "lastPostedMonth INTEGER NOT NULL DEFAULT 0, " +
                "enabled INTEGER NOT NULL DEFAULT 1)"
        )
    }
}

@Database(
    entities = [TransactionEntity::class, BudgetEntity::class, CategoryBudgetEntity::class, RecurringRule::class],
    version = 4,
    exportSchema = false
)
abstract class MoneyDatabase : RoomDatabase() {
    abstract fun moneyDao(): MoneyDao

    companion object {
        @Volatile
        private var instance: MoneyDatabase? = null

        fun get(context: Context): MoneyDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MoneyDatabase::class.java,
                    "money_tracker.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
            }
        }
    }
}
