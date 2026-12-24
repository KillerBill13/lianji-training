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

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.provider.Settings
import android.net.Uri
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { LianjiUi(application as Lianji) }
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        (application as Lianji).openWorkout.value++
    }
}
private data class Palette(val name:String,val primary:Long,val second:Long,val bg:Long,
    val tint:Long,val ink:Long,val night:Long,val vivid:Long)
private val themes=listOf(
    Palette("松绿",0xff08754b,0xff346856,0xfff2f8f4,0xffd1f6e2,0xff102b21,0xff101e18,0xff6df0ae),
    Palette("暖橙",0xffab4700,0xff815333,0xfffff6ef,0xffffdcc0,0xff392012,0xff281c15,0xffffb779),
    Palette("海蓝",0xff105aa6,0xff426276,0xfff1f6ff,0xffd1e5ff,0xff102849,0xff111f31,0xff9fcaff),
    Palette("鸢紫",0xff6541a6,0xff775373,0xfff8f4ff,0xffe9dcff,0xff302049,0xff231933,0xffcdb2ff),
    Palette("莓红",0xffa62d56,0xff875065,0xfffff3f6,0xffffd9e5,0xff45152a,0xff2a141e,0xffffabc6),
    Palette("石墨",0xff3c505e,0xff56636d,0xfff4f6f7,0xffdbe5ec,0xff16232b,0xff161c21,0xffbbd4e6)
)
data class HeroTheme(
    val deepBg: Color,
    val accent: Color,
    val accentMid: Color,
    val accentDim: Color,
    val onAccent: Color
)
fun heroTheme(b: Book?): HeroTheme {
    val p = themes[(b?.palette ?: 0).coerceIn(themes.indices)]
    val deep = androidx.compose.ui.graphics.lerp(Color(p.night), Color.Black, 0.55f)
    val accent = Color(p.vivid)
    val onAccent = androidx.compose.ui.graphics.lerp(Color(p.night), Color.Black, 0.35f)
    val mid = androidx.compose.ui.graphics.lerp(accent, Color(p.primary), 0.52f)
    val dim = androidx.compose.ui.graphics.lerp(Color(p.primary), deep, 0.45f)
    return HeroTheme(deepBg = deep, accent = accent, accentMid = mid, accentDim = dim, onAccent = onAccent)
}
private fun colors(b:Book?):ColorScheme {
    val p=themes[b?.palette?:0]
    val dark=b?.dark==true
    val base=if(dark)darkColorScheme() else lightColorScheme()
    val ink=if(dark)Color(p.tint) else Color(p.ink)
    val bg=if(dark)Color(p.night) else Color(p.bg)
    val surface=if(dark)androidx.compose.ui.graphics.lerp(bg,Color(p.tint),0.06f) else Color.White
    val accent=Color(if(dark)p.vivid else p.primary)
    val container=if(dark)Color(p.ink) else Color(p.tint)
    return base.copy(primary=accent,onPrimary=if(dark)Color(p.night) else Color.White,
        primaryContainer=container,onPrimaryContainer=ink,secondary=if(dark)Color(p.tint) else Color(p.second),
        secondaryContainer=container,onSecondaryContainer=ink,background=bg,onBackground=ink,
        surface=surface,onSurface=ink,surfaceContainer=surface,surfaceContainerLow=surface,
        surfaceVariant=container,onSurfaceVariant=ink,surfaceTint=accent,
        outline=androidx.compose.ui.graphics.lerp(bg,ink,0.55f))
}
@Composable fun Head(t:String)=Text(t,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
@Composable fun Note(t:String)=Text(t,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
@Composable fun Line(content:@Composable RowScope.()->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp),
        verticalAlignment=Alignment.CenterVertically,content=content)
}
@Composable fun Action(t:String,enabled:Boolean=true,modifier:Modifier=Modifier,f:()->Unit) {
    FilledTonalButton(onClick=f,enabled=enabled,modifier=modifier.heightIn(min=48.dp),contentPadding=PaddingValues(horizontal=14.dp,vertical=8.dp)){Text(t)}
}
@Composable fun MainButton(t:String,enabled:Boolean=true,modifier:Modifier=Modifier,f:()->Unit) {
    Button(onClick=f,enabled=enabled,modifier=modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(14.dp)){Text(t,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)}
}
@Composable fun Boxed(body:@Composable ColumnScope.()->Unit) {
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=body)
    }
}
@Composable fun Popup(title:String,close:()->Unit,body:@Composable ColumnScope.()->Unit) {
    Dialog(onDismissRequest=close) {
        Surface(shape=MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f).imePadding().padding(15.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    TextButton(onClick=close){Text("关闭")}
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp),content=body)
            }
        }
    }
}
@Composable fun Field(label:String,value:String,num:Boolean=false,change:(String)->Unit) {
    OutlinedTextField(value,change,label={Text(label)},singleLine=true,modifier=Modifier.fillMaxWidth(),
        keyboardOptions=KeyboardOptions(keyboardType=if(num)KeyboardType.Decimal else KeyboardType.Text))
}
@Composable fun DurationFields(title:String,m:String,s:String,put:(String,String)->Unit) {
    Text(title)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)){Field("分钟",m,true){put(it,s)}}
        Box(Modifier.weight(1.4f)){Field("秒（可填总秒）",s,true){put(m,it)}}
    }
}
fun Lianji.safe(fn:()->Unit) {try { fn() } catch(e:Exception){notice.value="请检查输入。"+e.message.orEmpty().take(75)}}
fun Book.weight(x:Double?):String=if(x==null)"未填" else fmt(shown(x,pounds))+if(pounds)" 磅" else " 公斤"
fun Book.dose(x:Rx):String {
    val m=moves.getValue(x.id)
    return (if(x.skip)"跳过 · " else "")+x.sets+" 组 × "+x.lo+(if(x.hi>x.lo)"–"+x.hi else "")+
        (if(m.mode.timed)" 秒" else " 次")+(if(x.kg==null)"" else " · "+(if(m.mode==Mode.ASSIST)"辅助 " else "")+weight(x.kg))+
        (if(x.limit>0)" / "+x.limit+" 秒" else "")+" · 休 "+clock(1000L*x.rest)+(if(x.easy)" · 轻练" else "")
}
private data class NavTab(val label:String,val tag:String,val selectedIcon:ImageVector,val unselectedIcon:ImageVector)
private val navTabs=listOf(
    NavTab("训练","nav_today",Icons.Rounded.FitnessCenter,Icons.Outlined.FitnessCenter),
    NavTab("计划","nav_plan",Icons.Rounded.CalendarMonth,Icons.Outlined.CalendarMonth),
    NavTab("记录","nav_history",Icons.Rounded.History,Icons.Outlined.History),
    NavTab("进步","nav_progress",Icons.AutoMirrored.Rounded.ShowChart,Icons.AutoMirrored.Outlined.ShowChart),
    NavTab("设置","nav_settings",Icons.Rounded.Settings,Icons.Outlined.Settings)
)
@Composable fun LianjiUi(app:Lianji) {
    val state by app.state.collectAsStateWithLifecycle()
    val message by app.notice.collectAsStateWithLifecycle()
    val cue by app.openWorkout.collectAsStateWithLifecycle()
    val s=state
    var localDay by remember{mutableIntStateOf(today())}
    LaunchedEffect(Unit) { while(isActive){localDay=today();delay(30000)} }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var visible by remember { mutableIntStateOf(0) }
    val ctx=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val host=remember{SnackbarHostState()}
    DisposableEffect(lifecycle) {
        val listener=LifecycleEventObserver { _,e -> if(e==Lifecycle.Event.ON_RESUME){visible++;app.pulse()} }
        lifecycle.addObserver(listener)
        onDispose { lifecycle.removeObserver(listener) }
    }
    LaunchedEffect(cue) {if(cue>0)page=0}
    LaunchedEffect(message) {if(message.isNotEmpty()) {host.showSnackbar(message);app.notice.value=""}}
    LaunchedEffect(s?.live?.id,s?.live?.running,visible) {
        if(s?.live?.running==true && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            && Alerts.canRun(ctx) && !app.foreground.value) {
            runCatching { ContextCompat.startForegroundService(ctx,Intent(ctx,TrainingService::class.java)) }
                .onFailure { app.notice.value="后台服务未能启动，请留在前台并检查权限" }
        }
    }
    MaterialTheme(colorScheme=colors(s?.book)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val wide=maxWidth>=600.dp
            val mainContent:@Composable (Modifier)->Unit = { m ->
                Box(m.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth().widthIn(max=760.dp).padding(horizontal=16.dp)) {
                        if(s==null) {
                            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                                Text(message.ifEmpty{"正在读取训练…"})
                            }
                        } else when(page) {
                            0 -> if(s.live==null) key(localDay){ Today(app,s) } else Workout(app,s,s.live)
                            1 -> Planner(app,s)
                            2 -> History(app,s)
                            3 -> Progress(app,s)
                            else -> SettingsPanel(app,s){visible++}
                        }
                    }
                }
            }
            if(wide && s!=null) {
                Scaffold(snackbarHost={SnackbarHost(host)}) { pad ->
                    Row(Modifier.fillMaxSize().padding(pad).imePadding()) {
                        NavigationRail {
                            Spacer(Modifier.height(12.dp))
                            navTabs.forEachIndexed { i,tab ->
                                NavigationRailItem(
                                    selected=page==i,
                                    onClick={page=i},
                                    modifier=Modifier.testTag(tab.tag),
                                    icon={Icon(if(page==i)tab.selectedIcon else tab.unselectedIcon,contentDescription=tab.label)},
                                    label={Text(tab.label,style=MaterialTheme.typography.labelMedium)}
                                )
                            }
                        }
                        mainContent(Modifier.weight(1f))
                    }
                }
            } else {
                Scaffold(snackbarHost={SnackbarHost(host)},bottomBar={
                    if(s!=null)NavigationBar {
                        navTabs.forEachIndexed { i,tab ->
                            NavigationBarItem(
                                selected=page==i,
                                onClick={page=i},
                                modifier=Modifier.testTag(tab.tag),
                                icon={Icon(if(page==i)tab.selectedIcon else tab.unselectedIcon,contentDescription=tab.label)},
                                label={Text(tab.label,style=MaterialTheme.typography.labelMedium)}
                            )
                        }
                    }
                }) { pad ->
                    mainContent(Modifier.padding(pad).imePadding())
                }
            }
        }
    }
}
@Composable fun PermissionBar(app:Lianji,onChange:()->Unit) {
    val c=LocalContext.current
    val p=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){onChange()}
    val nm=c.requiredService(android.app.NotificationManager::class.java)
    val live by app.foreground.collectAsStateWithLifecycle()
    val ready=Alerts.canRun(c)
    val notifications=nm.areNotificationsEnabled()
    val high=if(Build.VERSION.SDK_INT>=26) nm.getNotificationChannel(Alerts.HIGH)?.importance?:0 else 4
    Note((if(live)"后台控制器运行中" else if(ready)"可启动训练服务" else "仅前台计时，未开启活动识别")+
        (if(!notifications)" · 通知已关闭" else if(high<4)" · 提醒通道非高优先级" else " · 高优先级提醒已启用"))
    Line {
        Action("申请训练权限") {
            val list=buildList {
                if(Build.VERSION.SDK_INT>=33)add(android.Manifest.permission.POST_NOTIFICATIONS)
                if(Build.VERSION.SDK_INT>=29)add(android.Manifest.permission.ACTIVITY_RECOGNITION)
            }
            if(list.isNotEmpty())p.launch(list.toTypedArray()) else onChange()
        }
        Action("通知设置"){app.safe {c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,c.packageName))}}
        if(!Alerts.exact(c) && Build.VERSION.SDK_INT>=31) Action("允许精准提醒") {
            app.safe {c.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+c.packageName)))}
        }
    }
    Note("活动识别用于训练时计步及健康类前台服务。精准提醒是可选兜底。锁屏、免打扰和省电设置可能影响横幅。")
}
@Composable fun ThemePicker(app:Lianji,b:Book) {
    Head("外观和单位")
    Line { themes.forEachIndexed { j,p -> FilterChip(b.palette==j,{app.book{it.copy(palette=j)}},{Text(p.name)}) } }
    Line {
        Action(if(b.dark)"切到浅色" else "切到深色"){app.book{it.copy(dark=!it.dark)}}
        Action(if(b.pounds)"当前为磅 · 改用公斤" else "当前为公斤 · 改用磅"){app.book{it.copy(pounds=!it.pounds)}}
    }
}
