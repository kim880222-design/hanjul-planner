package com.hanjul.planner.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface PlannerDao {
    @Query("SELECT * FROM items ORDER BY createdAt DESC")
    fun observeItems(): Flow<List<Item>>

    @Query("SELECT * FROM items")
    suspend fun allItems(): List<Item>

    @Query("SELECT * FROM steps ORDER BY projectId, position")
    fun observeSteps(): Flow<List<Step>>

    @Query("SELECT * FROM steps")
    suspend fun allSteps(): List<Step>

    @Query("SELECT * FROM steps WHERE projectId = :projectId ORDER BY position")
    suspend fun stepsOf(projectId: Long): List<Step>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun item(id: Long): Item?

    @Insert suspend fun insert(item: Item): Long
    @Update suspend fun update(item: Item)
    @Delete suspend fun delete(item: Item)

    @Insert suspend fun insertStep(step: Step): Long
    @Insert suspend fun insertSteps(steps: List<Step>)
    @Update suspend fun updateStep(step: Step)
    @Update suspend fun updateSteps(steps: List<Step>)
    @Delete suspend fun deleteStep(step: Step)

    @Transaction
    suspend fun insertProject(project: Item, steps: List<Pair<String, java.time.LocalDate?>>): Long {
        val id = insert(project)
        insertSteps(steps.mapIndexed { i, (t, d) -> Step(projectId = id, title = t, position = i, date = d) })
        return id
    }
}

@Database(entities = [Item::class, Step::class], version = 3, exportSchema = false)
@TypeConverters(Converters::class)
abstract class PlannerDatabase : RoomDatabase() {
    abstract fun dao(): PlannerDao

    companion object {
        @Volatile private var instance: PlannerDatabase? = null

        fun get(context: Context): PlannerDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, PlannerDatabase::class.java, "planner.db",
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
        }

        /** 2: QR로 가져온 항목의 대시보드 고유 번호(extId), 일정 장소(location) 칸 추가 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN extId TEXT")
                db.execSQL("ALTER TABLE steps ADD COLUMN extId TEXT")
                db.execSQL("ALTER TABLE items ADD COLUMN location TEXT NOT NULL DEFAULT ''")
                // 예전 QR 가져오기는 장소를 메모에 "장소: ..."로 넣었음 → 장소 칸으로 옮김
                db.execSQL("UPDATE items SET location = substr(note, 5), note = '' WHERE type = 'EVENT' AND note LIKE '장소: %' AND instr(note, char(10)) = 0")
            }
        }

        /** 3: 여러 날 일정의 마지막 날(endDate) 칸 추가. 기존 일정은 하루짜리 그대로 */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN endDate INTEGER")
            }
        }
    }
}
