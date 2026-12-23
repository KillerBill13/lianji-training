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

@Composable fun Quick(app:Lianji,s:State,day:Int,close:()->Unit) {
    val b=s.book
    var d by remember{mutableStateOf(date(day))}
    var title by remember{mutableStateOf("补记训练")}
    var kind by remember{mutableIntStateOf(0)}
    var move by remember{mutableStateOf<Move?>(null)}
    var search by remember{mutableStateOf(false)}
    var rows by remember{mutableStateOf(listOf<SetEntry>())}
    var reps by remember{mutableStateOf("")}
    var weights by remember{mutableStateOf("")}
    var effort by remember{mutableStateOf("")}
    var sets by remember{mutableStateOf("1")}
    var error by remember{mutableStateOf("")}
    Popup("快速补记",close) {
        Field("实际日期",d){d=it}
        Field("训练名称",title){title=it}
        Line {listOf("训练","模拟","正式测试").forEachIndexed{i,t->FilterChip(i==kind,{kind=i},{Text(t)})}}
        Action(move?.title?:"选择动作"){search=true}
        val m=move
        if(m!=null) {
            Note("可用斜线分开逐组数值。填写一个数值时，按组数重复。仅补记计时和限时测试时填实际秒数。")
            Field("组数",sets,true){sets=it}
            Field(if(m.mode.timed)"每组秒数" else "次数，限时成绩可填 次数@秒",reps){reps=it}
            if(!m.mode.timed)Field(if(b.pounds)"重量（磅）" else "重量（公斤）",weights){weights=it}
            Field("主观难度（可空）",effort){effort=it}
            Action("添加这几组"){
                try {
                    fun split(t:String)=t.split('/','／',',','，').map{it.trim()}
                    val cols=listOf(split(reps),split(weights),split(effort))
                    val n=max(sets.toInt(),cols.maxOf{it.size})
                    require(n in 1..100 && (sets.toInt()==1 || sets.toInt()==n) && cols.all{it.size==1||it.size==n})
                    fun get(i:Int,j:Int)=cols[i][if(cols[i].size==1)0 else j]
                    val index=(rows.lastOrNull()?.index?:-1)+1
                    val added=List(n){j->
                        val a=get(0,j).split('@')
                        val sec=if(m.mode.timed)a.first().toInt() else a.getOrNull(1)?.toInt()
                        val count=if(m.mode.timed)null else a.first().toInt()
                        val w=get(1,j).takeIf{it.isNotBlank()}?.let{kilograms(it.toDouble(),b.pounds)}
                        val e=get(2,j).takeIf{it.isNotBlank()}?.toDouble()
                        require(count==null||count in 1..9999)
                        require(sec==null||sec in 1..86400)
                        require(w==null||w in 0.0..3000.0)
                        require(m.mode!=Mode.LOAD||w!=null&&w>0)
                        require(m.mode!=Mode.ASSIST||w!=null)
                        require(e==null||e in 1.0..10.0)
                        val value=count?:requireNotNull(sec)
                        SetEntry(uid(),index,Rx(m.id,n,value,value,w),null,null,sec?.times(1000L),0,reps=count,
                            kg=w,rpe=e,saved=true,quick=true,exclude=true)
                    }
                    rows=rows+added;move=null;error="";reps="";weights="";effort="";sets="1"
                } catch(_:Exception){error="请核对各列长度、重量、次数、秒数与难度"}
            }
        }
        if(error.isNotBlank())Text(error)
        rows.groupBy{it.index}.forEach{(i,g)->
            Line{Note(b.moves.getValue(g.first().rx.id).title+" · "+g.size+" 组");Action("移除"){rows=rows.filter{it.index!=i}}}
        }
        Note("补记保留原始数值，默认排除拟合。确认可比后可在记录中取消排除。")
        MainButton("保存补记",rows.isNotEmpty()){
            app.safe {
                val at=parseDay(d);require(at<=today())
                val indexed=rows.groupBy{it.index}.values.mapIndexed{i,g->g.map{it.copy(index=i)}}.flatten()
                val l=Lesson(title,indexed.distinctBy{it.index}.map{it.rx},kind)
                val saved=Session(uid(),at,"补记",l,Stage.DONE,System.currentTimeMillis(),0,0,rows=indexed,quick=true)
                checkSession(saved,b)
                app.update("补记已保存"){it.copy(logs=(it.logs+saved).ordered())};close()
            }
        }
    }
    if(search)Picker(app,b,"",{search=false}){move=it;search=false}
}
@Composable fun History(app:Lianji,s:State) {
    var page by rememberSaveable{mutableIntStateOf(0)}
    var expanded by rememberSaveable{mutableStateOf("")}
    var edit by remember{mutableStateOf("")}
    var quick by remember{mutableStateOf(false)}
    var delete by remember{mutableStateOf("")}
    val maxPage=max(0,(s.logs.size-1)/12)
    val pos=min(page,maxPage)
    LazyColumn(contentPadding=PaddingValues(top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item {
            Line { Head("训练记录");Action("快速补记"){quick=true} }
            Line { Action("上一页",pos>0){page=pos-1};Text((pos+1).toString()+" / "+(maxPage+1));Action("下一页",pos<maxPage){page=pos+1} }
            if(s.logs.isEmpty())Note("保存训练后可在这里回看。")
        }
        items(s.logs.subList(pos*12,min(pos*12+12,s.logs.size)),key={it.id}){a->
            Boxed {
                Text(date(a.day)+" · "+a.lesson.title+" · "+a.rows.size+" 组")
                Note(a.series+"  "+(if(a.quick)"补记" else clock(a.carry))+"  "+a.phase)
                Line{Action(if(expanded==a.id)"收起" else "查看详情"){expanded=if(expanded==a.id)"" else a.id}
                    if(expanded==a.id)Action("删除"){delete=a.id}}
                if(expanded==a.id) {
                    if(a.note.isNotBlank())Note(a.note)
                    Note("组间休息为实际 / 预期。点按可修改。")
                    a.rows.forEachIndexed { j,r->
                        TextButton(onClick={edit=r.key}){
                            Text((j+1).toString()+" "+s.book.moves.getValue(r.rx.id).title+" "+s.book.summary(r))
                        }
                    }
                }
            }
        }
    }
    if(quick)Quick(app,s,today()){quick=false}
    val a=s.logs.find{it.id==expanded}
    if(a!=null)a.rows.find{it.key==edit}?.let {RowEditor(app,s,a,it){edit=""}}
    if(delete.isNotEmpty())Popup("确认删除这次记录？",{delete=""}){
        Note("仅从本机移除，保存过的完整备份仍包含该记录。")
        MainButton("确认删除"){val id=delete;app.update{it.copy(logs=it.logs.filterNot{l->l.id==id})};delete=""}
    }
}
fun Goal.best(s:State):Int {
    val timed=s.book.moves.getValue(id).mode.timed
    return s.logs.asSequence().filter { it.lesson.test==2 }.flatMap { it.rows.asSequence() }
        .filter {r->r.saved && r.rx.id==id && !r.guessed && abs((r.kg?:0.0)-(kg?:0.0))<0.001 &&
            (limit==0 || (r.workMs?:0L) in 1L..(limit*1000L))}
        .maxOfOrNull{if(timed)((it.workMs?:0)/1000).toInt() else it.reps?:0}?:0
}
@Composable fun Progress(app:Lianji,s:State) {
    val b=s.book
    var which by rememberSaveable{mutableStateOf(s.logs.firstOrNull()?.rows?.firstOrNull()?.rx?.id?:"")}
    var choose by remember{mutableStateOf(false)}
    var cal by remember{mutableStateOf(false)}
    val m=b.moves[which]
    val plan=b.plan()
    val monday=today()-LocalDate.now().dayOfWeek.value+1
    val actual=remember(s.logs,which){s.logs.mapNotNull { a->
        a.rows.filter{it.saved && it.rx.id==which}.takeIf{it.isNotEmpty()}?.let{a.day to it}
    }.take(8)}
    val future=produceState<List<Pair<Int,Rx>>>(emptyList(),s,which){
        value=withContext(Dispatchers.Default) {
            (1..168).asSequence().mapNotNull{i->
                val d=today()+i
                if(b.slot(d).lesson.items.none{it.id==which})null
                else s.preview(d).items.firstOrNull{it.id==which && !it.skip}?.let{d to it}
            }.take(8).toList()
        }
    }.value
    LazyColumn(contentPadding=PaddingValues(top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {
            Head("进步分析")
            Boxed {
                Text("最近四周")
                repeat(4){j->
                    val start=monday-j*7
                    val n=s.logs.count{it.day in start..start+6}
                    Note(date(start)+" 起 · "+n+" / "+plan.weekly+" 次")
                    LinearProgressIndicator(progress={min(1f,n.toFloat()/plan.weekly)},modifier=Modifier.fillMaxWidth())
                }
            }
        }
        item {
            Boxed {
                Head("动作进步")
                Line {Action(m?.title?:"选择动作"){choose=true};if(m?.mode==Mode.LOAD)Action("速度标定"){cal=true}}
                if(m!=null) {
                    Note("各次最佳单组 · 仅比较相同条件。辅助量越少通常越难。")
                    actual.forEach{ (d,rs)->
                        val best=rs.maxBy{r->when(m.mode){
                            Mode.LOAD->r.kg?:0.0;Mode.ASSIST-> -(r.kg?:0.0)
                            Mode.BODY->r.reps?.toDouble()?:0.0
                            else->r.workMs?.toDouble()?:0.0
                        }}
                        Text(date(d)+"  "+b.summary(best))
                    }
                    Text("后续预填")
                    future.forEach{ (d,x)->Note(date(d)+"  "+b.dose(x)) }
                }
            }
        }
        item{Head("测试完成度");Note("仅统计匹配重量和时限的正式测试单组。模拟和推算用时不计。")}
        if(plan.goals.isEmpty())item { Note("可在计划的高级参数中添加测试目标。") }
        items(plan.goals){g->
            Boxed {
                val best=g.best(s)
                val percent=best.toFloat()/g.value
                Text(b.moves.getValue(g.id).title+"  "+best+" / "+g.value+"  "+(percent*100).toInt()+"%")
                Note((g.kg?.let{b.weight(it)}?:"自重")+(if(g.limit>0)" · "+g.limit+" 秒内" else ""))
                LinearProgressIndicator(progress={min(1f,percent)},modifier=Modifier.fillMaxWidth())
            }
        }
    }
    if(choose)Picker(app,b.copy(pain=emptyList(),unavailable=emptyList()),"",{choose=false}){which=it.id;choose=false}
    if(cal && m!=null)CalibrationEditor(app,b,m){cal=false}
}
@Composable fun CalibrationEditor(app:Lianji,b:Book,m:Move,close:()->Unit) {
    val c=b.profiles[m.id]
    var source by remember{mutableStateOf(c?.source?:"")}
    var one by remember{mutableStateOf(c?.oneMaxKg?.let{fmt(it,4)}?:"")}
    var pairs by remember{mutableStateOf(c?.points?.joinToString("\n"){fmt(it.kg,4)+","+fmt(it.speed,4)}?:"")}
    val profile=runCatching {
        Calibration(source.trim(),one.toDouble(),pairs.lines().filter{it.isNotBlank()}.map{
            val (kg,v)=it.trim().split(',','，');Point(v.trim().toDouble(),kg.trim().toDouble())
        })
    }.getOrNull()
    Popup(m.title+" · 速度标定",close) {
        Note("同一设备、动作幅度和姿势，使用最大意图时首个有效重复的平均向心速度。只用已有可靠实测数据。")
        Field("设备与动作协议标识",source){source=it}
        Field("参考单次最大重量（固定用公斤）",one,true){one=it}
        OutlinedTextField(pairs,{pairs=it},label={Text("每行填公斤,米/秒")},minLines=4,maxLines=8)
        val line=profile?.let{c1->Model.fit(c1.points.map{Obs(it.speed,100*it.kg/c1.oneMaxKg)})}
        if(line!=null)Note("相对负荷 = "+fmt(line.a)+" + ("+fmt(line.b)+") × 向心速度，拟合优度 "+fmt(line.r2,3))
        MainButton("保存标定",profile!=null && Model.velocity(profile,profile.points.firstOrNull()?.speed,source.trim())!=null){
            app.book { it.copy(profiles=it.profiles+(m.id to requireNotNull(profile))) };close()
        }
        Note("至少三档不同负荷、负斜率、拟合优度达到 0.80 才显示范围内插值。这是软件质量门槛。")
    }
}
