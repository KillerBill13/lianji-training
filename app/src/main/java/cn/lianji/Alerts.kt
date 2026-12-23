package cn.lianji

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import android.annotation.SuppressLint
import com.example.R

fun <T:Any> Context.requiredService(type:Class<T>):T = requireNotNull(getSystemService(type))

object Alerts {
    const val CONTROL=3101
    const val CUE=3102
    const val LOW="workout.control.v1"
    const val HIGH="workout.cue.v1"
    fun canRun(c:Context)=Build.VERSION.SDK_INT<34 ||
        c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)==PackageManager.PERMISSION_GRANTED
    fun exact(c:Context)=Build.VERSION.SDK_INT<31 || c.requiredService(AlarmManager::class.java).canScheduleExactAlarms()
    fun channels(c:Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val control=NotificationChannel(LOW,c.getString(R.string.notif_channel_control),NotificationManager.IMPORTANCE_LOW)
        control.setSound(null,null);control.enableVibration(false);control.setShowBadge(false)
        val cue=NotificationChannel(HIGH,c.getString(R.string.notif_channel_cue),NotificationManager.IMPORTANCE_HIGH)
        cue.enableVibration(true);cue.setShowBadge(false)
        c.requiredService(NotificationManager::class.java).createNotificationChannels(listOf(control,cue))
    }
    private fun open(c:Context)=PendingIntent.getActivity(c,7,Intent(c,MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun command(c:Context,token:String,action:String):PendingIntent {
        val intent=Intent(c,TrainingService::class.java).setAction(action)
            .setData(android.net.Uri.Builder().scheme("lianji").authority("command").appendPath(token).build())
            .putExtra("token",token)
        return PendingIntent.getService(c,10,intent,PendingIntent.FLAG_IMMUTABLE)
    }
    fun controller(c:Context,state:State?):Notification {
        val a=state?.live
        val builder=NotificationCompat.Builder(c,LOW)
            .setSmallIcon(R.drawable.ic_lj_notify)
            .setContentTitle("练迹 · 训练中").setContentIntent(open(c))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setShowWhen(false)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if(a==null || !a.running)return builder.setContentText("读取训练进度").build()
        val item=requireNotNull(state).book.moves.getValue(a.rx.id)
        val title=when(a.stage) {
            Stage.WORK -> "动作中"; Stage.REST -> "休息"; else -> "待开始"
        }+" · "+item.title+" · "+a.count(a.index)+"/"+a.rx.sets+" 组"
        val views=RemoteViews(c.packageName,R.layout.controller)
        views.setTextViewText(R.id.caption,title)
        views.setChronometer(R.id.total,a.base-a.carry,"总计 %s",true)
        val due=a.due
        if(due!=null) {
            views.setChronometerCountDown(R.id.remaining,true)
            views.setChronometer(R.id.remaining,due,if(a.stage==Stage.REST)"休息 %s" else "剩余 %s",true)
        } else if(a.start!=null) {
            views.setChronometerCountDown(R.id.remaining,false)
            views.setChronometer(R.id.remaining,a.start,"本组 %s",true)
        } else views.setViewVisibility(R.id.remaining,View.GONE)
        builder.setContentText(title).setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views).setCustomBigContentView(views)
        if(a.autoLeft==0) {
            val work=a.stage==Stage.WORK
            builder.addAction(0,if(work)"结束动作" else "开始动作",command(c,a.token,if(work)"end" else "start"))
        }
        builder.addAction(0,"记录 / 修正",open(c))
        if(a.stage==Stage.REST)builder.addAction(0,"加 15 秒",command(c,a.token,"extend"))
        return builder.build()
    }
    fun clearAlert(c:Context)=c.requiredService(NotificationManager::class.java).cancel(CUE)
    @SuppressLint("MissingPermission")
    fun beep(c:Context,msg:String) {
        if(!NotificationManagerCompat.from(c).areNotificationsEnabled())return
        val n=NotificationCompat.Builder(c,HIGH).setSmallIcon(R.drawable.ic_lj_notify)
            .setContentTitle(msg).setContentText("点按返回练迹")
            .setContentIntent(open(c)).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setTimeoutAfter(9000)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).build()
        c.requiredService(NotificationManager::class.java).notify(CUE,n)
    }
    // 最多挂一个兜底唤醒，常规短间歇由前台服务驱动。
    fun schedule(c:Context,target:Pair<String,Long>?) {
        val manager=c.requiredService(AlarmManager::class.java)
        val base=Intent(c,DueReceiver::class.java).setAction("cn.lianji.DUE")
        val old=PendingIntent.getBroadcast(c,13,base,PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if(old!=null){manager.cancel(old);old.cancel()}
        if(target==null || !exact(c))return
        val pi=PendingIntent.getBroadcast(c,13,base.putExtra("token",target.first),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        try { manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,target.second,pi) }
        catch(_:SecurityException){ pi.cancel() }
    }
}
