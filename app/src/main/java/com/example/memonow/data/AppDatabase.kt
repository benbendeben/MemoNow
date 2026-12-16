package com.example.memonow.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [CardEntity::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /** v1 → v2：新增卡片状态字段。用 ALTER TABLE 保留已有卡片，不做破坏性迁移 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN status TEXT NOT NULL DEFAULT 'PENDING'")
                db.execSQL("ALTER TABLE cards ADD COLUMN doneAt INTEGER")
                db.execSQL("ALTER TABLE cards ADD COLUMN snoozeUntil INTEGER")
            }
        }

        /** v2 → v3：新增「是否放到今天」；保留已有卡片，默认都在今天 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN today INTEGER NOT NULL DEFAULT 1")
            }
        }

        /** v3 → v4：新增「是否上屏（锁屏/通知栏常驻）」；保留已有卡片，默认都未上屏 */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 本地 Room 数据库文件名。仅作为磁盘文件标识，与对外产品名解耦；
         * App 的对外身份为显示名「暂记」、英文名 MemoNow、包名 com.example.memonow。
         */
        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "memonow.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { INSTANCE = it }
            }
    }
}
