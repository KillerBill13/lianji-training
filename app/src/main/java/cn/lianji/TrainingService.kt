package cn.lianji

import android.Manifest
import android.app.Service
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.*
import android.os.*
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class TrainingService:Service(), SensorEventListener {
    private val app get() = application as Lianji
    private val scope=CoroutineScope(Dispatchers.Main.immediate+SupervisorJob())
    private var lock:PowerManager.WakeLock?=null
    private var lease:Job?=null
    private var baseline:Float?=null
    private var before=0
    private var steps=0
    private var registered=false
    private var running=false
    private var rendered:String?=null
    private fun render(s:State?) {
        val kind=if(Build.VERSION.SDK_INT>=34)ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
        ServiceCompat.startForeground(this,Alerts.CONTROL,Alerts.controller(this,s),kind)
        rendered=s?.live?.token
        running=true
        app.foreground.value=true
    }
    override fun onCreate() {
        super.onCreate()
        try {
            if(!Alerts.canRun(this)) {stopSelf();return}
            render(app.state.value)
        } catch(e:Exception){app.fail(e);stopSelf();return}
        scope.launch {
            app.state.filterNotNull().distinctUntilChangedBy { it.live?.token }.collect { state ->
                val a=state.live
                if(a==null || !a.running) {
                    release()
                    stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
                } else {
                    if(rendered!=a.token)runCatching { render(state) }.onFailure { app.fail(it);stopSelf() }
                    if(!registered) {
                        before=a.steps;steps=before
                        registerSteps()
                    }
                    hold(a.due)
                }
            }
        }
        scope.launch {
            while(isActive) {
                delay(60000)
                app.state.value?.live?.let { app.checkpoint(it.id,steps) }
            }
        }
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(!running)return START_NOT_STICKY
        val token=intent?.getStringExtra("token")
        val cmd=intent?.action
        if(token!=null)app.action(token){ s,time ->
            when(cmd) {
                "start" -> Machine.start(s,time.t)
                "end" -> Machine.end(s,time.t)
                "extend" -> Machine.extend(s,15000)
                else -> s
            }
        }
        return START_STICKY
    }
    private fun registerSteps() {
        registered=true
        if(Build.VERSION.SDK_INT>=29 && checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)!=PackageManager.PERMISSION_GRANTED)return
        val sm=requiredService(SensorManager::class.java)
        val sensor=sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?:return
        runCatching { sm.registerListener(this,sensor,SensorManager.SENSOR_DELAY_NORMAL) }
    }
    override fun onSensorChanged(event:SensorEvent) {
        val v=event.values[0]
        if(baseline==null)baseline=v
        steps=before+(v-requireNotNull(baseline)).toInt().coerceAtLeast(0)
    }
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) = Unit
    private fun release() {
        lease?.cancel();lease=null
        lock?.let { if(it.isHeld)it.release() };lock=null
    }
    private fun hold(due:Long?) {
        release()
        if(due==null)return
        // 仅限用户正在进行的倒计时。每份租约有超时，离开当前阶段立即释放。
        lease=scope.launch {
            val wl=requiredService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Lianji:Interval")
            wl.setReferenceCounted(false);lock=wl
            while(isActive) {
                val left=due-SystemClock.elapsedRealtime()
                if(left<=0){ app.pulse();break }
                val window=minOf(left,300000L)
                wl.acquire(window+3000)
                delay(window)
            }
        }
    }
    override fun onDestroy() {
        app.foreground.value=false
        requiredService(SensorManager::class.java).unregisterListener(this)
        release();scope.cancel();super.onDestroy()
    }
    override fun onBind(intent:Intent?):IBinder?=null
}
