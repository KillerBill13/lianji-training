package cn.lianji

import android.content.*
import android.os.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import java.time.LocalDate
import kotlin.math.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight

@Composable fun ClockPanel(a:Session) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(a.running) {while(isActive && a.running) { now=SystemClock.elapsedRealtime();delay(250) }}
    val title=when(a.stage) {
        Stage.READY -> "准备";Stage.WORK -> "动作中";Stage.REST -> "组间休息"
        Stage.INTERRUPTED -> "已中断";Stage.DONE -> "已结束"
    }
    val extra=a.due?.let{"剩余 "+clock(it-now+999)}?:a.start?.let{"本组 "+clock(now-it)}?:""
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.SpaceBetween) {
        Text(clock(a.length(now)),style=MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings="tnum"),fontWeight=FontWeight.SemiBold)
        if(extra.isNotEmpty())Text(extra,style=MaterialTheme.typography.titleMedium.copy(fontFeatureSettings="tnum"),color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Medium)
    }
    Note(title+" · 已记 "+a.rows.count{it.saved}+" 组 · 待确认 "+a.rows.count{!it.saved}+
        (if(a.autoLeft>0)" · 间歇剩 "+a.autoLeft+" 轮" else "")+(if(a.steps>0)" · "+a.steps+" 步" else ""))
}
@Composable fun TimerSetup(app:Lianji,a:Session,onClose:()->Unit) {
    var m by remember { mutableStateOf("") }
    var s by remember { mutableStateOf((a.rx.limit.takeIf{it>0}?:30).toString()) }
    var rm by remember { mutableStateOf("") }
    var rs by remember { mutableStateOf(a.rx.rest.toString()) }
    var rounds by remember { mutableStateOf((a.rx.sets-a.count(a.index)).coerceAtLeast(1).toString()) }
    Popup("间歇计时",onClose) {
        DurationFields("运动",m,s){x,y->m=x;s=y}
        DurationFields("休息",rm,rs){x,y->rm=x;rs=y}
        Field("轮数",rounds,true){rounds=it}
        Note("各阶段自动切换。完成后逐组确认，计划次数不会自动算为实绩。")
        MainButton("开始间歇"){app.safe{
            val w=span(m,s,7200);val r=span(rm,rs,7200);val n=rounds.toInt()
            require(n in 1..100 && w>0)
            app.action(a.token){q,t->Machine.intervals(q,t.t,w,r,n)};onClose()
        }}
    }
}
fun Book.summary(r:SetEntry):String {
    val time=if(r.workMs==null)"—" else clock(r.workMs)
    val prefix=if(!r.saved)"待确认 · " else ""
    return prefix+(if(r.guessed)"估时 " else "")+(r.reps?.let{"$it 次 · "}?:"")+
        (if(r.kg!=null)weight(r.kg)+" · " else "")+time+
        (if(r.quick)"" else " · 休 "+(if(r.restEstimated)"约" else "")+(r.actualMs?.let(::clock)?:"—")+"/"+clock(r.expectedMs))+
        (r.rpe?.let{" · 难度 "+fmt(it)}?:"")
}
@Composable fun RowEditor(app:Lianji,s:State,a:Session,r:SetEntry,close:()->Unit) {
    val b=s.book
    val m=b.moves.getValue(r.rx.id)
    var reps by rememberSaveable(r.key){mutableStateOf(r.reps?.toString()?:if(a.lesson.test==0)r.rx.lo.toString() else "")}
    var kg by rememberSaveable(r.key){mutableStateOf(r.kg?.let{fmt(shown(it,b.pounds),4)}?:"")}
    var effort by rememberSaveable(r.key){mutableStateOf(r.rpe?.let{fmt(it)}?:"")}
    var vel by rememberSaveable(r.key){mutableStateOf(r.speed?.let{fmt(it,3)}?:"")}
    val calibration=b.profiles[m.id]
    var source by rememberSaveable(r.key){mutableStateOf(r.source.ifEmpty{calibration?.source?:""})}
    var excluded by remember(r.key){mutableStateOf(r.exclude)}
    var expanded by remember {mutableStateOf(false)}
    var remove by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf("")}
    val life=rememberCoroutineScope()
    val importRep=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)life.launch {
            try {
                val rep=withContext(Dispatchers.IO){codec.decodeFromString<RepEvent>(app.loadText(uri))}
                vel=fmt(rep.meanVelocity(r),5);source=rep.source;error=""
            } catch(_:Exception) {error="测速记录与本组时间、动作或协议不符"}
        }
    }
    fun weight():Double? {
        if(kg.isBlank() || m.mode.timed)return null
        if(r.kg!=null && kg==fmt(shown(r.kg,b.pounds),4))return r.kg
        return kilograms(kg.toDouble(),b.pounds)
    }
    val candidate=r.copy(reps=reps.toIntOrNull(),kg=runCatching{weight()}.getOrNull(),
        rpe=effort.toDoubleOrNull(),speed=vel.toDoubleOrNull(),source=source)
    val prior=remember(r.key,s.logs){
        s.logs.filter{it.epoch<a.epoch && it.lesson.test==0}.flatMap{it.rows}.filter{it.rx.id==r.rx.id}
    }
    val estimate=Model.signal(candidate,prior,calibration,b.plan().tune)
    Popup(m.title+" · "+(if(r.saved)"修正记录" else "确认本组"),close) {
        if(a.running)ClockPanel(a)
        Note(b.dose(r.rx)+" "+m.note)
        if(r.workMs!=null)Text("动作 "+clock(r.workMs)+(if(r.quick)"" else " · 预期休息 "+clock(r.expectedMs)))
        if(r.guessed)Note("已按上一组休息终点推算。本组降权，不参与速度校准。")
        if(!m.mode.timed) {
            Field("实际次数",reps,true){reps=it}
            Field((if(m.mode==Mode.ASSIST)"辅助重量" else "重量")+(if(b.pounds)"（磅）" else "（公斤）"),kg,true){kg=it}
        }
        MainButton("确定保存") {
            try {
                val n=if(m.mode.timed)null else reps.toInt()
                val v=if(vel.isBlank())null else vel.toDouble()
                val e=if(effort.isBlank())null else effort.toDouble()
                val w=weight()
                Machine.confirm(a,r.key,n,w,e,v,source,m.mode)
                app.saveRow(a.id,r.key,n,w,e,v,source,excluded);close()
            } catch(ex:Exception){error="请检查次数、重量或可选数据。"+ex.message.orEmpty().take(45)}
        }
        if(!r.saved && a.stage!=Stage.WORK && a.autoLeft==0) {
            if(remove)Line {
                Action("确认移除这组"){
                    app.action(a.token){q,_->Machine.discardDraft(q,r.key)};close()
                }
                Action("取消"){remove=false}
            } else TextButton(onClick={remove=true}){Text("这组没有做，移除草稿")}
        }
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        Model.pace(candidate)?.let{Note("整组均值 "+fmt(it)+" 秒/次 · "+(estimate.tempo?.let{v->
            "较可比组"+if(v>0)"慢 "+fmt(v*100)+"%" else "快 "+fmt(-v*100)+"%"
        }?:"暂无可比组"))}
        if(estimate.effort!=null && candidate.rpe==null)Note("节奏参考难度 "+fmt(estimate.effort,1))
        if(estimate.relative!=null)Note("估算相对负荷 "+fmt(estimate.relative,1)+"%")
        else if(m.mode==Mode.LOAD)Note("未取得有效标定速度，无法给出最大单次重量百分比。")
        TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起可选项 ▴" else "可选数据 ▾")}
        if(expanded) {
            Field("主观难度 1–10（选填）",effort,true){effort=it}
            Note("留空也可保存。手填难度会提高本组在趋势中的权重。")
            if(m.mode==Mode.LOAD && !r.guessed && !r.quick) {
                Action("读入设备向心段"){importRep.launch(arrayOf("*/*"))}
                Field("首个有效重复的平均向心速度（米/秒）",vel,true){vel=it}
                Field("测速设备和动作协议",source){source=it}
            }
            Row(verticalAlignment=Alignment.CenterVertically){Checkbox(excluded,{excluded=it});Text("从拟合中排除本组")}
        }
    }
}
@Composable fun Workout(app:Lianji,s:State,a:Session) {
    var edit by rememberSaveable(a.id){mutableStateOf<String?>(null)}
    var seen by rememberSaveable(a.id){mutableStateOf<String?>(null)}
    var panel by remember {mutableStateOf("")}
    var expanded by remember(a.id){mutableIntStateOf(-1)}
    var note by rememberSaveable(a.id){mutableStateOf(a.note)}
    var showImage by rememberSaveable { mutableStateOf(true) }
    val b=s.book
    val active by app.foreground.collectAsStateWithLifecycle()
    val m=b.moves.getValue(a.rx.id)
    val work=a.stage==Stage.WORK
    val last=a.rows.lastOrNull()
    LaunchedEffect(last?.key,a.autoLeft) {
        if(last!=null && !last.saved && a.autoLeft==0 && last.key!=seen && a.running) {
            seen=last.key;edit=last.key
        }
    }
    Column(Modifier.fillMaxSize().padding(top=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Boxed {
            ClockPanel(a)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                Text(m.title+" · 已做 "+a.count(a.index)+"/"+a.rx.sets,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Medium)
                TextButton(onClick={showImage=!showImage},modifier=Modifier.heightIn(min=48.dp).testTag("workout_toggle_image_button")) {
                    Text(if(showImage)"收起图示" else "查看图示")
                }
            }
            Note(b.dose(a.rx))
            AnimatedVisibility(visible=showImage) {
                ExerciseFrameViewer(moveId=m.id,title=m.title,compact=true)
            }
            if(!active && a.running)Note("后台服务未运行，请保持前台或检查设置。")
            if(a.running) {
                if(a.autoLeft==0)MainButton(if(work)"结束动作" else "开始动作",modifier=Modifier.testTag("workout_primary_button")){
                    app.action(a.token){q,t->if(work)Machine.end(q,t.t) else Machine.start(q,t.t)}
                }
                Line {
                    if(!work && a.autoLeft==0) {
                        if(a.stage==Stage.READY && last!=null && !last.separated && last.expectedMs>0 && last.actualMs==null)
                            TextButton(onClick={app.action(a.token){q,t->Machine.missed(q,t.t)}}){Text("漏按开始 · 现在结束")}
                        Action("间歇"){panel="hi"}
                        Action("换动作"){panel="swap"}
                    }
                    if(a.stage==Stage.REST)Action("加 15 秒"){app.action(a.token){q,_->Machine.extend(q,15000)}}
                    Action("中断"){panel="break"}
                    if(!work && a.autoLeft==0)Action("结束训练"){panel="finish"}
                }
            } else {
                MainButton("恢复训练",modifier=Modifier.testTag("workout_resume_button")){app.action(a.token){q,t->Machine.resume(q,t)}}
                Line {Action("结束训练"){panel="finish"}}
            }
        }
        Note("本次清单 · 休息显示实际 / 预期 · 展开可修正")
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            itemsIndexed(a.lesson.items,key={i,_->i}) { i,x ->
                val rows=a.rows.filter{it.index==i}
                Boxed {
                    Line {
                        TextButton(onClick={expanded=if(expanded==i)-1 else i}) {
                            Text((if(i==a.index)"● " else "")+b.moves.getValue(x.id).title+" "+rows.size+"/"+x.sets+
                                if(rows.any{!it.saved})" · 待确认" else "")
                        }
                        if(!work && a.running && i!=a.index && a.autoLeft==0 && !x.skip)
                            Action("选中"){app.action(a.token){q,_->Machine.select(q,i)}}
                    }
                    if(rows.isEmpty())Note(b.dose(x))
                    if(expanded!=i && rows.isNotEmpty())Note(b.summary(rows.last()))
                    if(expanded==i)rows.forEachIndexed { n,r ->
                        TextButton(onClick={edit=r.key}){Text((n+1).toString()+"  "+b.summary(r))}
                    }
                }
            }
        }
    }
    a.rows.find{it.key==edit}?.let{r->key(r.key){RowEditor(app,s,a,r){edit=null}}}
    when(panel) {
        "hi" -> TimerSetup(app,a){panel=""}
        "swap" -> Picker(app,b,a.rx.id,{panel=""}){move->
            app.action(a.token){q,_->
                require(q.stage!=Stage.WORK && q.autoLeft==0)
                val old=q.rx
                val done=q.count(q.index)
                val added=old.replaced(move).copy(sets=max(1,old.sets-done))
                val list=if(done==0)q.lesson.items.at(q.index,added)
                    else q.lesson.items.at(q.index,old.copy(sets=done))+added
                q.copy(lesson=q.lesson.copy(items=list),index=if(done==0)q.index else list.lastIndex,revision=q.revision+1)
            }
            panel=""
        }
        "break" -> Popup("中断训练",{panel=""}){
            Text("保留已完成组和待确认组，停止提醒。未结束的动作不计入记录，恢复时重新开始该组。")
            MainButton("确认中断"){app.action(a.token){q,t->Machine.interrupt(q,t.t)};panel=""}
        }
        "finish" -> Popup("结束训练",{panel=""}) {
            Note("已确认 "+a.rows.count{it.saved}+" 组。请先修正或确认其余记录。")
            Field("本次备注",note){note=it}
            MainButton("保存并结束",a.rows.isNotEmpty() && a.rows.all{it.saved}) {
                app.action(a.token){q,t->Machine.finish(q,t.t,note)};panel=""
            }
            if(a.rows.isEmpty())Action("放弃本次空训练"){
                app.update { if(it.live?.let { s1->s1.token==a.token && s1.rows.isEmpty() }==true)it.copy(live=null) else it };panel=""
            }
        }
    }
}
