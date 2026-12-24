@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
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

private val formats=listOf("完整备份","当前计划","复盘文本","个人速度标定","编排权重")
private const val PLAN=1
private const val REVIEW=2
private const val CAL=3
private const val PARAMETERS=4
@kotlinx.serialization.Serializable
data class WeightsFile(@kotlinx.serialization.EncodeDefault val type:String="lianji.weights",@kotlinx.serialization.EncodeDefault val schema:Int=1,
    val phases:List<Phase>,val tune:Tune)
@kotlinx.serialization.Serializable
data class ProfileFile(@kotlinx.serialization.EncodeDefault val type:String="lianji.velocity",@kotlinx.serialization.EncodeDefault val schema:Int=1,
    val profiles:Map<String,Calibration>,val moves:Map<String,Move>)

@Composable fun SettingsPanel(app:Lianji,s:State,permissionsChanged:()->Unit) {
    val b=s.book
    val c=LocalContext.current
    var request by rememberSaveable{mutableIntStateOf(0)}
    var days by rememberSaveable{mutableStateOf("28")}
    var message by remember{mutableStateOf("")}
    var incoming by remember{mutableStateOf<State?>(null)}
    var parent by remember{mutableStateOf<State?>(null)}
    var catalog by remember{mutableStateOf(false)}
    var tick by remember{mutableIntStateOf(0)}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        if(uri!=null) {
            val k=request
            val snapshot=app.state.value?:return@rememberLauncherForActivityResult
            val range=days.toIntOrNull()
            app.io.launch {
                runCatching {
                    val book=snapshot.book
                    val text=when(k) {
                        PLAN->codec.encodeToString(book.pack())
                        PARAMETERS->codec.encodeToString(WeightsFile(phases=book.plan().phases,tune=book.plan().tune))
                        REVIEW->{require(range!=null && range>=0);review(snapshot,if(range==0)Int.MIN_VALUE else today()-range+1)}
                        CAL->codec.encodeToString(ProfileFile(profiles=book.profiles,moves=book.moves.filterKeys{it in book.profiles}))
                        else->{
                            val a=snapshot.live
                            val state=if(a?.running==true)snapshot.copy(live=a.copy(checked=SystemClock.elapsedRealtime())) else snapshot
                            codec.encodeToString(Backup(state=state))
                        }
                    }
                    app.writeText(uri,text,k==0)
                    app.notice.value="已导出"+formats[k]
                }.onFailure(app::fail)
            }
        }
    }
    val load=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) {
            val k=request
            val snap=app.state.value?:return@rememberLauncherForActivityResult
            app.io.launch {
                try {
                    val raw=app.loadText(uri)
                    val old=snap.book
                    val (next,msg)=when(k) {
                        PARAMETERS->{
                            val w=codec.decodeFromString<WeightsFile>(raw)
                            require(w.type=="lianji.weights" && w.schema==1)
                            val target=old.plan()
                            require(target.phases.map{it.title}==w.phases.map{it.title})
                            val updated=target.copy(phases=target.phases.zip(w.phases){a,z->
                                a.copy(intensity=z.intensity,volume=z.volume,influence=z.influence)
                            },tune=w.tune)
                            snap.copy(book=old.withPlan(updated)) to ("覆盖「"+target.title+"」的编排和拟合权重。各阶段轮数和动作不变。")
                        }
                        PLAN->{
                            val p=codec.decodeFromString<Pack>(raw)
                            snap.copy(book=old.addPack(p)) to ("新增「"+p.plan.title+"」，不改变当前排期。")
                        }
                        CAL->{
                            val file=codec.decodeFromString<ProfileFile>(raw)
                            require(file.type=="lianji.velocity" && file.schema==1)
                            require(file.profiles.all{(id,_)->id in old.moves && old.moves[id]==file.moves[id]})
                            snap.copy(book=old.copy(profiles=old.profiles+file.profiles)) to
                                ("覆盖 "+file.profiles.size+" 个动作的个人标定。请核对设备和动作。")
                        }
                        else->{
                            val restored=verified(codec.decodeFromString<Backup>(raw))
                            restored to ("将用 "+restored.logs.size+" 次记录和 "+restored.book.plans.size+" 套计划覆盖本机。请先导出当前完整备份。")
                        }
                    }
                    verifyBook(next.book)
                    withContext(Dispatchers.Main){parent=snap;incoming=next;message=msg}
                } catch(e:Exception){app.notice.value="导入失败，未改本机数据。请检查版本、文件类型和动作编号。"}
            }
        }
    }
    LazyColumn(contentPadding=PaddingValues(top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item{ThemePicker(app,b)}
        item{Boxed {Head("后台提醒");key(tick){PermissionBar(app){tick++;permissionsChanged()}}}}
        item{Boxed {
            Head("训练数据")
            Note("数据保存在本机，导出计划不含训练记录和个人标定。")
            Field("复盘覆盖天数，0 为全部",days,true){days=it}
            formats.forEachIndexed { i,t->
                Line {
                    Action("导出"+t){
                        request=i
                        save.launch("练迹-"+t+"-"+date(today())+when(i){0->".json.gz";REVIEW->".txt";else->".json"})
                    }
                    if(i!=REVIEW)Action("导入",s.live==null){ request=i;load.launch(arrayOf("*/*")) }
                }
            }
            if(s.live!=null)Note("请在完全结束训练后导入，避免覆盖计时状态。")
        }}
        item{Boxed{
            val imageCount by produceState(initialValue=0, c) {
                value=withContext(Dispatchers.IO) {
                    ExerciseMediaIndex.all(c).entries.count { (id, paths) ->
                        id.startsWith("fed:") && paths.any { ExerciseMediaIndex.assetExists(c, it) }
                    }
                }
            }
            Text("动作库 · "+b.moves.size+" 项"+(if(imageCount>0)" · 含示范图 "+imageCount+" 项" else ""))
            Note("支持按名称、肌群、器材离线检索。")
            Action("浏览与自建动作"){catalog=true}
            if(b.moves.keys.none{it.startsWith("fed:")})Note("当前仅包含基础动作，可在此浏览或自建动作。")
        }}
        item{Spacer(Modifier.height(16.dp))}
    }
    if(catalog)Picker(app,b.copy(unavailable=emptyList(),pain=emptyList()),"",{catalog=false}){
        app.notice.value=it.title+"  "+it.note;catalog=false
    }
    if(incoming!=null)Popup("确认导入",{incoming=null;parent=null}){
        Text(message)
        val target=incoming
        val expected=parent
        MainButton("确认写入"){
            app.update("导入完成"){old->
                require(old===expected && old.live==null){"数据已更改，请重新选择文件"}
                requireNotNull(target)
            }
            incoming=null;parent=null
        }
    }
}
