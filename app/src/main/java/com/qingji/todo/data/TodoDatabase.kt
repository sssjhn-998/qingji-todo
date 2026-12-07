package com.qingji.todo.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.qingji.todo.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Calendar

@Database(entities = [TodoItem::class], version = 5, exportSchema = false)
abstract class TodoDatabase : RoomDatabase() {

    abstract fun todoDao(): TodoDao

    companion object {
        @Volatile
        private var INSTANCE: TodoDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE todos ADD COLUMN repeatRule TEXT NOT NULL DEFAULT 'NONE'")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE todos ADD COLUMN category TEXT NOT NULL DEFAULT 'GENERAL'")
                db.execSQL("ALTER TABLE todos ADD COLUMN subtasksJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE todos ADD COLUMN syncToCalendar INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE todos ADD COLUMN calendarEventId INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE todos ADD COLUMN systemAlarmAdded INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE todos ADD COLUMN imagePathsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        fun getInstance(context: Context): TodoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(appContext: Context): TodoDatabase {
            lateinit var db: TodoDatabase
            db = Room.databaseBuilder(
                appContext,
                TodoDatabase::class.java,
                "qingji_todo.db"
            )
                .enableMultiInstanceInvalidation()
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .addCallback(object : Callback() {
                    override fun onCreate(supportDb: SupportSQLiteDatabase) {
                        super.onCreate(supportDb)
                        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                            seedStarterTodos(db.todoDao())
                            WidgetUpdater.refreshAll(appContext)
                        }
                    }
                })
                .build()
            return db
        }

        private suspend fun seedStarterTodos(dao: TodoDao) {
            val now = System.currentTimeMillis()
            val todayEvening = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 20)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }.timeInMillis

            dao.insert(
                TodoItem(
                    title = "把「轻记待办卡片」添加到 vivo 桌面",
                    note = "点圆圈直接勾选，点文字进编辑，4×4 支持分组切换",
                    dueAtMillis = null,
                    reminderEnabled = false,
                    createdAtMillis = now,
                    category = TodoCategory.LIFE.name
                )
            )
            dao.insert(
                TodoItem(
                    title = "体验灵动岛、子任务与左滑手势",
                    note = "左滑删除、右滑顺延1天，输入“明天下午3点开会”可智能解析",
                    dueAtMillis = todayEvening,
                    reminderEnabled = false,
                    createdAtMillis = now - 1000L,
                    category = TodoCategory.WORK.name,
                    subtasksJson = SubTaskCodec.encode(
                        listOf(
                            SubTask(title = "在设置中开启悬浮窗体验灵动岛", isDone = false),
                            SubTask(title = "在控制中心添加「轻记快记」磁贴", isDone = false)
                        )
                    )
                )
            )
        }
    }
}
