@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
package cn.lianji

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID
import java.util.Locale

val codec = Json { encodeDefaults = false; ignoreUnknownKeys = false; allowSpecialFloatingPointValues = false }
fun uid() = UUID.randomUUID().toString()
fun today() = LocalDate.now().toEpochDay().toInt()
fun date(day: Int): String = LocalDate.ofEpochDay(day.toLong()).toString()
const val LB = 0.45359237
fun kilograms(display: Double, pounds: Boolean) = if (pounds) display * LB else display
fun shown(kg: Double, pounds: Boolean) = if (pounds) kg / LB else kg
fun fmt(v: Double, digits: Int = 2) = String.format(Locale.ROOT, "%."+digits+"f",v).trimEnd('0').trimEnd('.')
fun clock(ms: Long): String {
    val t = ms.coerceAtLeast(0) / 1000
    return if (t >= 3600) "%d:%02d:%02d".format(t/3600,t/60%60,t%60) else "%02d:%02d".format(t/60,t%60)
}
fun span(minutes: String, seconds: String, max: Int = 86400): Int {
    fun part(s: String) = if (s.isBlank()) 0L else s.trim().toLong().also { require(it in 0L..max.toLong()) }
    return (part(minutes)*60 + part(seconds)).also { require(it <= max) { "时长超过上限" } }.toInt()
}
@Serializable enum class Mode { LOAD, BODY, ASSIST, HOLD, CARDIO }
val Mode.timed get() = this == Mode.HOLD || this == Mode.CARDIO
fun Mode.label() = when(this) {
    Mode.LOAD -> "负重"; Mode.BODY -> "自重"; Mode.ASSIST -> "辅助重量"
    Mode.HOLD -> "计时"; Mode.CARDIO -> "有氧"
}
@Serializable data class Move(
    val id:String, val title:String, val family:String, val mode:Mode = Mode.BODY,
    val gear:List<String> = emptyList(), val risk:List<String> = emptyList(),
    val step:Double = 2.5, val note:String = "", val search:String = ""
)
// lo、hi 对计时类是秒，对其他动作是次数。limit 为限时组的工作秒数。
@Serializable data class Rx(
    val id:String, val sets:Int=3, val lo:Int=5, val hi:Int=8, val kg:Double?=null,
    val rest:Int=90, val goal:Double=7.0, val limit:Int=0,
    val interval:Boolean=false, val easy:Boolean=false, val fixed:Boolean=false,
    val skip:Boolean=false, val factor:Double=1.0
)
@Serializable data class Lesson(val title:String="休息日", val items:List<Rx> = emptyList(), val test:Int=0)
@Serializable data class Phase(val title:String, val rounds:Int=1,
    val intensity:Double=1.0, val volume:Double=1.0, val influence:Double=0.0)
@Serializable data class Tune(
    val gain:Double=0.025, val manual:Double=2.0, val estimated:Double=0.25,
    val history:Int=8, val trend:Double=0.35, val tempo:Double=0.15
)
@Serializable data class Goal(val id:String,val value:Int,val kg:Double?=null,val limit:Int=0)
@Serializable data class Plan(
    val id:String, val title:String, val days:List<Lesson>, val phases:List<Phase>,
    val patches:Map<Int,Lesson> = emptyMap(), val tune:Tune=Tune(),
    val goals:List<Goal> = emptyList(), val weekly:Int=3
) {
    val length get() = phases.sumOf { it.rounds } * days.size
}
@Serializable data class Pack(@kotlinx.serialization.EncodeDefault val type:String="lianji.plan",@kotlinx.serialization.EncodeDefault val schema:Int=1,val plan:Plan,val moves:List<Move>)
@Serializable data class Calibration(val source:String, val oneMaxKg:Double, val points:List<Point>)
@Serializable data class Point(val speed:Double, val kg:Double)
// 每个日历操作记录实际日期，历史记录不随排程移动。
@Serializable enum class Kind { INSERT, ADVANCE, RESUME, MOVE, SWAP, REPLACE }
@Serializable data class Op(val kind:Kind, val at:Int, val count:Int=1, val to:Int=0,
    val lesson:Lesson?=null, val planId:String?=null, val offset:Int=0)
@Serializable data class Run(val id:String, val start:Int, val ops:List<Op> = emptyList())
@Serializable data class Book(
    val moves:Map<String,Move>, val plans:List<Plan>, val run:Run, val templates:List<Lesson> = emptyList(),
    val profiles:Map<String,Calibration> = emptyMap(), val palette:Int=0, val pounds:Boolean=false,
    val unavailable:List<String> = emptyList(), val pain:List<String> = emptyList(),
    val fatigue:Int=0, val stateDay:Int=0, val dark:Boolean=false
) {
    fun plan(id:String=run.id) = plans.first { it.id == id }
}
@Serializable enum class Stage { READY, WORK, REST, INTERRUPTED, DONE }
@Serializable data class SetEntry(
    val key:String, val index:Int, val rx:Rx, val begin:Long?, val end:Long?,
    val workMs:Long?, val expectedMs:Long, val actualMs:Long?=null,
    val reps:Int?=null, val kg:Double?=null, val rpe:Double?=null,
    val speed:Double?=null, val source:String="", val guessed:Boolean=false,
    val saved:Boolean=false, val quick:Boolean=false, val separated:Boolean=false,
    val exclude:Boolean=false, val restEstimated:Boolean=false, val endedAt:Long?=null
)
@Serializable data class Session(
    val id:String, val day:Int, val series:String, val lesson:Lesson, val stage:Stage,
    val epoch:Long, val boot:Int, val base:Long, val carry:Long=0, val checked:Long=base,
    val index:Int=0, val start:Long?=null, val due:Long?=null, val revision:Int=0,
    val rows:List<SetEntry> = emptyList(), val note:String="", val steps:Int=0, val quick:Boolean=false,
    val fatigue:Int=0, val pain:List<String> = emptyList(), val phase:String="",
    val autoLeft:Int=0, val autoWork:Int=0, val autoRest:Int=0, val breakCount:Int=0, val segmentEpoch:Long=epoch
) {
    val running get() = stage!=Stage.INTERRUPTED && stage!=Stage.DONE
    val rx get() = lesson.items[index]
    fun length(t:Long) = carry + if (running) (t-base).coerceAtLeast(0L) else 0L
    fun count(j:Int) = rows.count { it.index==j }
    val token get() = id + ":" + revision
}
@Serializable data class State(val book:Book, val live:Session?=null, val logs:List<Session> = emptyList())
@Serializable data class Backup(@kotlinx.serialization.EncodeDefault val type:String="lianji.full", @kotlinx.serialization.EncodeDefault val schema:Int=1, val state:State)
data class Slot(val plan:Plan,val pos:Int,val phase:Phase?,val lesson:Lesson,val label:String)
data class Stamp(val t:Long, val wall:Long, val boot:Int)
fun <T> List<T>.at(i:Int,x:T) = toMutableList().also { it[i]=x }.toList()
fun List<Session>.ordered() = sortedWith(compareByDescending<Session>{it.day}.thenByDescending{it.epoch})
