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

fun parseDay(t:String)=LocalDate.parse(t.trim()).toEpochDay().toInt()
@Composable fun PlanEditor(app:Lianji,b:Book,p:Plan,close:()->Unit) {
    var draft by remember{mutableStateOf(p)}
    var selected by remember{mutableIntStateOf(-1)}
    var phase by remember{mutableIntStateOf(-1)}
    var advanced by remember{mutableStateOf(false)}
    var raw by remember{mutableStateOf("")}
    Popup("总计划与参数",close) {
        Field("计划名称",draft.title){draft=draft.copy(title=it)}
        Note("每轮 "+draft.days.size+" 天，共 "+draft.length+" 天。调整前可在设置中单独导出计划。")
        draft.phases.forEachIndexed { j,v->
            TextButton(onClick={phase=j}){Text(v.title+" · "+v.rounds+" 轮 · 强度 "+fmt(v.intensity)+" · 容量 "+fmt(v.volume)+" · 影响 "+fmt(v.influence))}
        }
        Line {
            Action("新增阶段"){draft=draft.copy(phases=draft.phases+Phase("新阶段"))}
            Action("删末阶段",draft.phases.size>1 && draft.patches.isEmpty()){draft=draft.copy(phases=draft.phases.dropLast(1))}
        }
        Head("每轮模板")
        draft.days.forEachIndexed { j,v -> TextButton(onClick={selected=j}){Text("第 "+(j+1)+" 天 · "+v.title+" · "+v.items.size+" 项")}}
        Line{
            Action("增加一天",draft.patches.isEmpty()){draft=draft.copy(days=draft.days+Lesson())}
            Action("删末日",draft.patches.isEmpty() && draft.days.size>1){draft=draft.copy(days=draft.days.dropLast(1))}
        }
        if(draft.patches.isNotEmpty())Note("有 "+draft.patches.size+" 天单独编排，优先于轮模板。可从日历编辑指定日，调整周期长度前先另存副本并处理覆盖。")
        Action("调整模型、目标及逐日参数"){
            raw=codec.encodeToString(draft)
            advanced=true
        }
        MainButton("保存总计划"){app.safe{
            verifyPlan(draft,b.moves)
            app.book{it.withPlan(draft)};close()
        }}
        Action("另存为独立副本"){app.safe{
            verifyPlan(draft,b.moves);app.book{it.withPlan(draft.copy(id=uid(),title=draft.title.take(60)+" · 副本"))};close()
        }}
    }
    if(selected>=0)LessonEditor(app,b,draft.days[selected],{selected=-1}){
        draft=draft.copy(days=draft.days.at(selected,it));selected=-1
    }
    if(phase>=0) {
        val v=draft.phases[phase]
        var name by remember{mutableStateOf(v.title)}
        var rounds by remember{mutableStateOf(v.rounds.toString())}
        var intensity by remember{mutableStateOf(fmt(v.intensity,3))}
        var volume by remember{mutableStateOf(fmt(v.volume,3))}
        var mix by remember{mutableStateOf(fmt(v.influence,3))}
        Popup("阶段参数",{phase=-1}) {
            Field("名称",name){name=it}
            Field("轮数",rounds,true){rounds=it}
            Field("强度倍率 0.5–1.5",intensity,true){intensity=it}
            Field("容量倍率 0.2–2",volume,true){volume=it}
            Field("计划影响 0–1",mix,true){mix=it}
            Note("实际倍率 = 1 ＋ 计划影响 ×（阶段倍率 − 1）。设为 0 后不叠加倍率。固定项目、模拟和正式测试保持原值。")
            MainButton("应用到草稿"){app.safe{
                val a=Phase(name,rounds.toInt(),intensity.toDouble(),volume.toDouble(),mix.toDouble())
                val next=draft.copy(phases=draft.phases.at(phase,a))
                verifyPlan(next,b.moves);draft=next;phase=-1
            }}
        }
    }
    if(advanced)Popup("模型与高级参数",{advanced=false}){
        val t=draft.tune
        var gain by remember{mutableStateOf(fmt(t.gain,4))}
        var manual by remember{mutableStateOf(fmt(t.manual))}
        var estimated by remember{mutableStateOf(fmt(t.estimated))}
        var trend by remember{mutableStateOf(fmt(t.trend))}
        var tempo by remember{mutableStateOf(fmt(t.tempo))}
        var history by remember{mutableStateOf(t.history.toString())}
        var weekly by remember{mutableStateOf(draft.weekly.toString())}
        var goals by remember{mutableStateOf(codec.encodeToString(draft.goals))}
        Field("负重递增比例 0.02–0.10",gain,true){gain=it}
        Field("手填难度权重 1.3–5",manual,true){manual=it}
        Field("漏按开始权重 0.01–0.49",estimated,true){estimated=it}
        Field("拟合趋势影响 0–1",trend,true){trend=it}
        Field("节奏异常降权 0–0.8",tempo,true){tempo=it}
        Field("近期训练次数 2–30",history,true){history=it}
        Field("每周目标次数",weekly,true){weekly=it}
        Note("测试标准按动作编号、次数或秒、公斤和时限填写。改测试标准不会改写历史。")
        OutlinedTextField(goals,{goals=it},label={Text("测试目标列表")},maxLines=6)
        MainButton("应用到草稿"){app.safe{
            val next=draft.copy(weekly=weekly.toInt(),goals=codec.decodeFromString<List<Goal>>(goals),
                tune=Tune(gain.toDouble(),manual.toDouble(),estimated.toDouble(),history.toInt(),trend.toDouble(),tempo.toDouble()))
            verifyPlan(next,b.moves);draft=next;advanced=false
        }}
        Note("完整计划数据是进入本页时的快照，下面的按钮单独应用。")
        OutlinedTextField(raw,{raw=it},label={Text("计划数据")},maxLines=8)
        Action("校验并用文本覆盖草稿"){app.safe{
            val next=codec.decodeFromString<Plan>(raw).copy(id=p.id)
            verifyPlan(next,b.moves);draft=next;advanced=false
        }}
    }
}
@Composable fun Schedule(app:Lianji,b:Book,d:Int,close:()->Unit) {
    var n by remember{mutableStateOf("1")}
    var to by remember{mutableStateOf(date(d+1))}
    var op by remember{mutableStateOf<Op?>(null)}
    fun count()=n.toInt().also{require(it in 1..365)}
    Popup("调整 "+date(d),close) {
        Field("天数",n,true){n=it}
        Line {
            Action("插入休息并顺延"){app.safe{op=Op(Kind.INSERT,d,count())}}
            Action("整体前移"){app.safe{op=Op(Kind.ADVANCE,d,count())}}
            Action("接续漏练"){app.safe{op=Op(Kind.RESUME,d,count())}}
        }
        Field("目标日期（年-月-日）",to){to=it}
        Line {
            Action("移动"){app.safe{op=Op(Kind.MOVE,d,to=parseDay(to))}}
            Action("互换"){app.safe{op=Op(Kind.SWAP,d,to=parseDay(to))}}
            Action("仅当日休息"){op=Op(Kind.REPLACE,d,lesson=Lesson())}
        }
        Text("临时插入计划，结束后接续")
        b.plans.forEach{p->Action(p.title){app.safe{op=Op(Kind.INSERT,d,count().coerceAtMost(p.length),planId=p.id)}}}
        b.templates.forEach { l->Line {
            Action("插入 "+l.title){app.safe{op=Op(Kind.INSERT,d,count(),lesson=l)}}
            Action("替换当日"){op=Op(Kind.REPLACE,d,lesson=l)}
        }}
        val x=op
        if(x!=null) {
            val next=runCatching{b.withOp(x)}.getOrNull()
            if(next==null)Note("只能调整今天及以后的日期。") else {
                Note("实际记录保持原日期。以下是调整预览。")
                val start=if(x.kind==Kind.MOVE||x.kind==Kind.SWAP)min(d,x.to) else d
                ((start..start+3).toList()+listOfNotNull(x.to.takeIf{it>0},d,d+x.count)).distinct().sorted().forEach { day->
                    Note(date(day)+"  "+b.slot(day).lesson.title+" → "+next.slot(day).lesson.title)
                }
                MainButton("确认调整"){app.book{it.withOp(x)};close()}
            }
        }
        val last=b.run.ops.lastOrNull()
        if(last!=null && last.at>=today() && (last.to==0 || last.to>=today()))Action("撤销上一次调序"){
            app.book{it.copy(run=it.run.copy(ops=it.run.ops.dropLast(1)))};close()
        }
    }
}
@Composable fun Planner(app:Lianji,s:State) {
    val b=s.book
    val p=b.plan()
    var d by rememberSaveable{mutableIntStateOf(today())}
    var input by remember(d){mutableStateOf(date(d))}
    val slot=b.slot(d)
    val l=remember(s,d){s.preview(d)}
    var panel by remember{mutableStateOf("")}
    var draft by remember{mutableStateOf<Plan?>(null)}
    var pending by remember{mutableStateOf<Plan?>(null)}
    val list=rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("top"){
            Head("计划日历")
            Text(p.title+" · "+p.length+" 天")
            Field("指定日期（年-月-日）",input){input=it}
            Line {
                Action("前一天"){d--};Action("预览"){app.safe{d=parseDay(input)}};Action("后一天"){d++}
                Action("今天"){d=today()}
            }
            Note(date(d)+" · "+slot.label)
        }
        item("rhythm") {
            val n=p.days.size
            val count=p.length/n
            val selected=((d-b.run.start)/n).coerceIn(0,count-1)
            val first=(selected-10).coerceIn(0,max(0,count-21))
            val data=remember(b,s.logs,first){(first until min(count,first+21)).map{r->
                (0 until n).sumOf{j->b.plannedSets(b.run.start+r*n+j)}
            }}
            val maxValue=max(1,data.maxOrNull()?:0)
            Boxed {
                Text("训练节奏 · 每 "+n+" 天计划组数")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.Bottom){
                    data.forEachIndexed { i,value ->
                        val r=i+first
                        Column(Modifier.width(44.dp).clickable{d=b.run.start+r*n},horizontalAlignment=Alignment.CenterHorizontally) {
                            Note(value.toString())
                            Box(Modifier.width(17.dp).height((2+70*value/maxValue).dp)
                                .background(if(r==selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer))
                            Note((r+1).toString())
                        }
                    }
                }
                Note("点击柱形预览首日。按实际日历分段，有氧另计。")
            }
        }
        item("lesson") {
            Boxed {
                Head(l.title)
                if(d>=today())Line {
                    Action("调整日程",s.live==null||d>today()){panel="schedule"}
                    Action("编辑指定日",s.live==null||d>today()){panel="day"}
                }
                if(d<=today())Action("补记当天训练"){panel="quick"}
                if(d>today())Note("预填基于当前实绩，不把未来计划当作训练记录。")
                l.items.forEach{ x->Text(b.moves.getValue(x.id).title+" · "+b.dose(x)) }
                s.logs.filter{it.day==d}.forEach{Note("实练 "+it.lesson.title+" · "+it.rows.size+" 组")}
            }
        }
        item("library"){Line{Head("总计划");Action("新建空白"){draft=blank()};Action("新增单日模板"){panel="new"}}}
        items(b.plans,key={it.id}){v->
            Boxed {
                Text(v.title+(if(p.id==v.id)" · 当前" else ""))
                Note(v.phases.joinToString(" → "){it.title})
                Line{Action("编辑"){draft=v};Action("从所选日开始",s.live==null && d>=today()){pending=v}}
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
    draft?.let { PlanEditor(app,b,it){draft=null} }
    pending?.let { v-> Popup("切换主计划",{pending=null}){
        Text(date(d)+" 设为「"+v.title+"」的第一天。原临时调序将清空，已完成的训练保留。")
        MainButton("确认重新排期"){app.book{it.copy(run=Run(v.id,d))};pending=null}
    }}
    when(panel){
        "schedule" -> Schedule(app,b,d){panel=""}
        "quick" -> Quick(app,s,d){panel=""}
        "new" -> LessonEditor(app,b,Lesson("单日模板"),{panel=""}){x->app.book{it.copy(templates=it.templates+x)};panel=""}
        "day" -> LessonEditor(app,b,slot.lesson,{panel=""}){x->app.book{it.withOp(Op(Kind.REPLACE,d,lesson=x))};panel=""}
    }
}
