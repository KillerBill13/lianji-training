package cn.lianji

import android.app.Application
import android.content.*
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.Executors

fun Context.stamp()=Stamp(SystemClock.elapsedRealtime(),System.currentTimeMillis(),
    Settings.Global.getInt(contentResolver,Settings.Global.BOOT_COUNT,-1))

class Lianji:Application() {
    val state=MutableStateFlow<State?>(null)
    val notice=MutableStateFlow("")
    val openWorkout=MutableStateFlow(0)
    val foreground=MutableStateFlow(false)
    val io=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val queue=CoroutineScope(SupervisorJob()+Executors.newSingleThreadExecutor().asCoroutineDispatcher())
    private val db by lazy { Db(this) }
    private var timer:Job?=null
    private var armed:Pair<String,Long>?=null
    override fun onCreate() {
        super.onCreate()
        Alerts.channels(this)
        queue.launch {
            runCatching {
                val initial=db.load()
                val stamp=stamp()
                val a=initial.live
                if(a!=null && a.running && (stamp.boot<0 || a.boot!=stamp.boot || stamp.t<a.checked)) {
                    val stopped=initial.copy(live=Machine.interrupt(a,a.checked))
                    db.commit(initial,stopped);state.value=stopped
                    notice.value="设备已重启或时钟不可核实，已保留上次进度"
                } else state.value=initial
                pulse()
            }.onFailure { notice.value="本地数据未能打开，已保留原库。"+it.message.orEmpty() }
        }
    }
    fun fail(e:Throwable) {notice.value=e.message?.take(100)?:"操作未完成，原记录保留"}
    // 定时器、通知和界面共用串行写入队列。到点先写库，提交成功后才发提示。
    private fun publish(s:State,msg:String?=null) {
        val old=state.value
        if(old!==s && old!=s) {
            db.commit(old,s)
            state.value=s
        }
        val live=s.live
        val target=live?.due?.let { live.token to it }
        if(armed!=target) {
            timer?.cancel()
            armed=target
            runCatching { Alerts.schedule(this,target) }.onFailure { fail(it) }
            if(target!=null)timer=io.launch {
                delay((target.second-SystemClock.elapsedRealtime()).coerceAtLeast(0))
                pulse(target.first)
            }
        }
        if(msg!=null)runCatching { Alerts.beep(this,msg) }.onFailure { fail(it) }
        else if(old?.live?.token!=live?.token)Alerts.clearAlert(this)
    }
    private fun consume(t:Long) {
        val s=state.value?:return
        val a=s.live?:return
        if(!a.running || a.due==null || a.due>t)return
        val (next,msg)=Machine.advance(a,t)
        publish(s.copy(live=next),msg)
    }
    fun pulse(token:String?=null,done:()->Unit={}) {
        queue.launch {
            try {
                val s=state.value?:return@launch
                if(token!=null && token!=s.live?.token)return@launch
                consume(SystemClock.elapsedRealtime())
                publish(state.value?:s)
            } catch(e:Exception){ fail(e) } finally { done() }
        }
    }
    fun update(success:String="",op:(State)->State) {
        queue.launch {
            try {
                val old=state.value?:return@launch
                publish(op(old))
                if(success.isNotEmpty())notice.value=success
            } catch(e:Exception) { fail(e) }
        }
    }
    fun book(op:(Book)->Book) = update("已保存"){ s -> s.copy(book=op(s.book)) }
    fun action(token:String,op:(Session,Stamp)->Session) {
        val stamp=stamp()
        queue.launch {
            try {
                val s=state.value?:return@launch
                val a=s.live?:return@launch
                if(a.token!=token)return@launch
                val (ready,_)=Machine.advance(a,stamp.t)
                // 自动分段可能已跨入下一轮，丢弃上一轮的失效按钮。
                if(ready.revision!=a.revision && a.autoLeft>0){consume(stamp.t);return@launch}
                val next=op(ready,stamp)
                if(next.stage==Stage.DONE)
                    publish(s.copy(live=null,logs=(listOf(next)+s.logs).ordered()))
                else publish(s.copy(live=next))
            } catch(e:Exception){fail(e);runCatching{consume(stamp.t)}.onFailure(::fail)}
        }
    }
    fun startSession(lesson:Lesson,series:String,phase:String) {
        val at=stamp()
        update { s ->
            require(s.live==null) { "请先恢复或结束已有训练" }
            val b=s.book
            val valid=b.stateDay==today()
            s.copy(live=Machine.fresh(today(),series,lesson,at,phase,if(valid)b.fatigue else 0,if(valid)b.pain else emptyList()))
        }
    }
    fun saveRow(session:String,key:String,n:Int?,weight:Double?,effort:Double?,speed:Double?,source:String,exclude:Boolean) {
        update("已保存本组") { s ->
            val a=s.live?.takeIf{it.id==session}?:s.logs.first{it.id==session}
            val r=a.rows.first{it.key==key}
            val fixed=Machine.confirm(a,key,n,weight,effort,speed,source,s.book.moves.getValue(r.rx.id).mode)
            val next=fixed.copy(rows=fixed.rows.map{if(it.key==key)it.copy(exclude=exclude) else it})
            if(s.live?.id==session)s.copy(live=next) else s.copy(logs=s.logs.map{if(it.id==session)next else it})
        }
    }
    fun checkpoint(session:String,steps:Int) {
        val now=SystemClock.elapsedRealtime()
        update { s ->
            val a=s.live
            if(a!=null && a.id==session && a.running)s.copy(live=a.copy(checked=maxOf(a.checked,now),steps=maxOf(a.steps,steps))) else s
        }
    }
}
class DueReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val token=intent.getStringExtra("token")?:return
        val pending=goAsync()
        (context.applicationContext as Lianji).pulse(token){pending.finish()}
    }
}
