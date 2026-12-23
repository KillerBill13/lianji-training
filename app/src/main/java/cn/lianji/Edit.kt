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
import androidx.compose.ui.platform.testTag

fun List<String>.toggle(x:String)=if(x in this)this-x else this+x
@Composable fun Picker(app:Lianji,b:Book,id:String,close:()->Unit,select:(Move)->Unit) {
    var q by remember{mutableStateOf("")}
    var custom by remember{mutableStateOf(false)}
    var mode by remember{mutableStateOf(Mode.BODY)}
    var name by remember{mutableStateOf("")}
    var family by remember{mutableStateOf(b.moves[id]?.family?:"其他")}
    var gear by remember{mutableStateOf("")}
    var risk by remember{mutableStateOf("")}
    var step by remember{mutableStateOf("2.5")}
    Popup("动作库",close) {
        Field("搜索动作、肌群、器材或英文别名",q){q=it}
        Note("优先列出同类动作。最多显示 60 条，请输入关键词缩小范围。替换不会沿用其他动作的重量。")
        Action(if(custom)"收起" else "自建动作"){custom=!custom}
        if(custom) {
            Field("中文名称",name){name=it}
            Field("动作类型",family){family=it}
            Field("所需器材，逗号分隔",gear){gear=it}
            Field("涉及关节，逗号分隔",risk){risk=it}
            Line { Mode.entries.forEach{m->FilterChip(mode==m,{mode=m},{Text(m.label())})} }
            Field("最小步长（公斤）",step,true){step=it}
            MainButton("加入动作库"){app.safe{
                fun tags(x:String)=x.split(',', '，').map{it.trim()}.filter{it.isNotEmpty()}
                val m=Move(uid(),name.trim(),family.trim(),mode,tags(gear),tags(risk),step.toDouble())
                validateMove(m);app.book{it.copy(moves=it.moves+(m.id to m))};q=name;custom=false
            }}
        }
        val options=remember(b,id,q){b.choices(id,q)}
        if(options.isEmpty())Note("没有匹配，可核对器材限制或先导入动作库。")
        options.forEach{m->
            TextButton(onClick={select(m)}) {Text(m.title+" · "+m.mode.label()+" · "+m.gear.ifEmpty{listOf("徒手")}.joinToString("、"))}
        }
    }
}
@Composable fun Condition(app:Lianji,b:Book,close:()->Unit) {
    val d=today()
    var fatigue by remember {mutableIntStateOf(if(b.stateDay==d)b.fatigue else 0)}
    var pain by remember {mutableStateOf(if(b.stateDay==d)b.pain else emptyList())}
    var gear by remember {mutableStateOf(if(b.stateDay==d)b.unavailable else emptyList())}
    Popup("当日状态",close) {
        Text("疲劳程度")
        Line{listOf("正常","疲劳","很累").forEachIndexed { i,t-> FilterChip(i==fatigue,{fatigue=i},{Text(t)}) }}
        Text("不适部位")
        (b.moves.values.flatMap{it.risk}+listOf("肩部","手腕","肘部","腰背","髋部","膝盖","脚踝")).distinct().chunked(3).forEach { group ->
            Line {group.forEach{x->FilterChip(x in pain,{pain=pain.toggle(x)},{Text(x)})}}
        }
        Text("不可用器材")
        b.moves.values.flatMap{it.gear}.distinct().sorted().chunked(2).forEach { group->
            Line {group.forEach{x->FilterChip(x in gear,{gear=gear.toggle(x)},{Text(x)})}}
        }
        Note("只影响今天。很累时先跳过间歇和测试，有不适时先跳过测试。标记不适后，涉及相关部位或缺少关节信息的动作先跳过。替换建议不代表安全许可。")
        MainButton("应用到今天"){app.book{it.copy(stateDay=d,unavailable=gear,pain=pain,fatigue=fatigue)};close()}
    }
}
@Composable fun Prescription(app:Lianji,b:Book,x:Rx,close:()->Unit,save:(Rx)->Unit) {
    val m=b.moves.getValue(x.id)
    var sets by remember{mutableStateOf(x.sets.toString())}
    var lo by remember{mutableStateOf(x.lo.toString())}
    var hi by remember{mutableStateOf(x.hi.toString())}
    var kg by remember{mutableStateOf(x.kg?.let{fmt(shown(it,b.pounds),4)}?:"")}
    var goal by remember{mutableStateOf(fmt(x.goal))}
    var rm by remember{mutableStateOf("")}
    var rs by remember{mutableStateOf(x.rest.toString())}
    var wm by remember{mutableStateOf("")}
    var ws by remember{mutableStateOf(x.limit.toString())}
    var fixed by remember{mutableStateOf(x.fixed)}
    var easy by remember{mutableStateOf(x.easy)}
    var interval by remember{mutableStateOf(x.interval)}
    Popup(m.title,close) {
        Note(m.note)
        Field("组数",sets,true){sets=it}
        Field(if(m.mode.timed)"最低秒数" else "最低次数",lo,true){lo=it}
        Field(if(m.mode.timed)"上限秒数" else "上限次数",hi,true){hi=it}
        if(!m.mode.timed)Field("预填重量"+if(b.pounds)"（磅）" else "（公斤）",kg,true){kg=it}
        Field("目标难度",goal,true){goal=it}
        DurationFields("组间休息",rm,rs){u,v->rm=u;rs=v}
        DurationFields("工作限时，0 为不限时",wm,ws){u,v->wm=u;ws=v}
        Line{
            FilterChip(fixed,{fixed=!fixed},{Text("固定")})
            FilterChip(easy,{easy=!easy},{Text("轻练")})
            FilterChip(interval,{interval=!interval},{Text("间歇")})
        }
        MainButton("保存处方"){app.safe{
            val q=x.copy(sets=sets.toInt(),lo=lo.toInt(),hi=hi.toInt(),rest=span(rm,rs),limit=span(wm,ws),
                kg=if(kg.isBlank())null else kilograms(kg.toDouble(),b.pounds),goal=goal.toDouble(),
                easy=easy,fixed=fixed,interval=interval)
            checkLesson(Lesson(items=listOf(q)),b.moves);save(q)
        }}
    }
}
@Composable fun LessonEditor(app:Lianji,b:Book,source:Lesson,close:()->Unit,save:(Lesson)->Unit) {
    var l by remember{mutableStateOf(source)}
    var add by remember{mutableIntStateOf(-2)}
    var edit by remember{mutableIntStateOf(-1)}
    Popup("编辑训练日",close) {
        Field("名称",l.title){l=l.copy(title=it)}
        Line{listOf("训练","模拟","正式测试").forEachIndexed {j,t->FilterChip(l.test==j,{l=l.copy(test=j)},{Text(t)})}}
        l.items.forEachIndexed { i,x ->
            Text(b.moves.getValue(x.id).title+" · "+b.dose(x))
            Line {
                Action("编辑"){edit=i};Action("替换"){add=i}
                Action("上移",i>0){l=l.copy(items=l.items.at(i-1,x).at(i,l.items[i-1]))}
                Action("移除"){l=l.copy(items=l.items.filterIndexed{j,_->i!=j})}
            }
        }
        Action("添加动作"){add=-1}
        Note("空清单表示休息。计划日按周期调整，另存为模板可重复使用。")
        MainButton("完成编辑"){app.safe{checkLesson(l,b.moves);save(l)}}
        Action("另存为单日模板"){app.book{it.copy(templates=it.templates+l)}}
    }
    if(add>=-1)Picker(app,b,l.items.getOrNull(add)?.id?:"",{add=-2}) {m ->
        val rx=(l.items.getOrNull(add)?:Rx(m.id)).replaced(m)
        l=l.copy(items=if(add<0)l.items+rx else l.items.at(add,rx))
        edit=if(add<0)l.items.lastIndex else add
        add=-2
    }
    if(edit>=0)Prescription(app,b,l.items[edit],{edit=-1}){x->l=l.copy(items=l.items.at(edit,x));edit=-1}
}
@Composable fun Today(app:Lianji,s:State) {
    val b=s.book
    val d=today()
    val slot=b.slot(d)
    val forecast=remember(s,d){s.preview(d)}
    var draft by remember(forecast,d){mutableStateOf(forecast)}
    var panel by remember{mutableStateOf("")}
    var replace by remember{mutableIntStateOf(-1)}
    var permission by remember{mutableIntStateOf(0)}
    val weekly=s.logs.count{ it.day in (d-LocalDate.now().dayOfWeek.value+1)..d }
    LazyColumn(contentPadding=PaddingValues(top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {
            LianjiHero(date(d)+" · 本周 "+weekly+" / "+b.plan().weekly+" 次")
        }
        item {
            Boxed {
                Note(slot.plan.title+" · "+slot.label)
                Head(draft.title)
                if(draft.items.isNotEmpty()) {
                    MainButton("开始训练",draft.items.any{!it.skip},Modifier.testTag("start_workout_button")){
                        val targets=draft.copy(items=draft.items.map{x->
                            if(b.moves.getValue(x.id).mode.timed && x.limit==0)x.copy(limit=x.lo) else x
                        })
                        app.startSession(targets,slot.plan.title,slot.label)
                    }
                } else Note("今天没有安排动作。在计划中选择示例、导入计划或编辑当天。")
                Line{
                    Action("今日状态",modifier=Modifier.testTag("today_condition_button")){panel="condition"}
                    Action("编辑今天",modifier=Modifier.testTag("today_edit_button")){panel="edit"}
                    Action("快速补记",modifier=Modifier.testTag("today_quick_button")){panel="quick"}
                }
            }
        }
        itemsIndexed(draft.items){i,x->
            Boxed{
                val m=b.moves.getValue(x.id)
                Text(m.title+" · "+b.dose(x))
                if(m.note.isNotBlank())Note(m.note)
                Line{Action("替换"){replace=i};Action(if(x.skip)"恢复" else "跳过",!x.skip || !b.blocked(m)){
                    draft=draft.copy(items=draft.items.at(i,x.copy(skip=!x.skip)))
                }}
            }
        }
        item {
            Boxed {
                Head("下一次")
                val next=(1..30).firstOrNull{b.slot(d+it).lesson.items.isNotEmpty()}
                if(next!=null) {
                    val plan=s.preview(d+next)
                    Text(date(d+next)+" · "+plan.title)
                    plan.items.take(3).forEach{Note(b.moves.getValue(it.id).title+" · "+b.dose(it))}
                } else Note("接下来 30 天暂无训练。")
            }
        }
        item{Boxed{key(permission){PermissionBar(app){permission++}}}}
    }
    if(panel=="condition")Condition(app,b){panel=""}
    if(panel=="edit")LessonEditor(app,b,draft,{panel=""}){l->
        draft=l.copy(items=l.items.map {it.copy(skip=it.skip||b.blocked(b.moves.getValue(it.id)))})
        panel=""
    }
    if(panel=="quick")Quick(app,s,d){panel=""}
    if(replace>=0 && replace<draft.items.size)Picker(app,b,draft.items[replace].id,{replace=-1}){m->
        draft=draft.copy(items=draft.items.at(replace,draft.items[replace].replaced(m)));replace=-1
    }
}
