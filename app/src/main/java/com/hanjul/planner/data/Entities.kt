package com.hanjul.planner.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.hanjul.planner.domain.ItemType
import com.hanjul.planner.domain.Repeat
import java.time.LocalDate
import java.time.LocalTime

/**
 * 할 일 / 일정 / 프로젝트를 한 표에 저장한다.
 * - 할 일: date = 마감일(없을 수 있음), time = 마감 시각(선택)
 * - 일정: date = 날짜(여러 날이면 첫날), endDate = 여러 날 일정의 마지막 날(하루짜리면 null), time = 시작 시각(없으면 하루 종일), endTime = 끝 시각
 * - 프로젝트: date = 목표 마감일(선택). 단계는 Step 표에.
 */
@Entity(tableName = "items")
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: ItemType,
    val title: String,
    val note: String = "",
    /** 일정 장소 (없으면 빈칸) */
    val location: String = "",
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val endTime: LocalTime? = null,
    val repeat: Repeat = Repeat.NONE,
    val repeatDays: Int = 0,
    /** 몇 분 전에 알릴지. -1 이면 알림 없음 */
    val remindBefore: Int = 30,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** 회사 PC(메일 업무 대시보드)에서 QR로 가져온 항목의 고유 번호. 다시 가져올 때 이 번호로 찾아 고친다. */
    val extId: String? = null,
    /** 여러 날 일정의 마지막 날 (포함). 하루짜리 일정이나 할 일·프로젝트는 null */
    val endDate: LocalDate? = null,
)

@Entity(
    tableName = "steps",
    foreignKeys = [ForeignKey(
        entity = Item::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId")],
)
data class Step(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val title: String,
    val position: Int,
    val done: Boolean = false,
    val date: LocalDate? = null,
    /** 대시보드 단계의 고유 번호 (QR로 가져온 경우) */
    val extId: String? = null,
)

class Converters {
    @TypeConverter fun dateToLong(d: LocalDate?): Long? = d?.toEpochDay()
    @TypeConverter fun longToDate(v: Long?): LocalDate? = v?.let { LocalDate.ofEpochDay(it) }
    @TypeConverter fun timeToInt(t: LocalTime?): Int? = t?.toSecondOfDay()
    @TypeConverter fun intToTime(v: Int?): LocalTime? = v?.let { LocalTime.ofSecondOfDay(it.toLong()) }
}
