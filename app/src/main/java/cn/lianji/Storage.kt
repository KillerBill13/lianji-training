package cn.lianji

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import kotlinx.serialization.encodeToString
import java.io.*
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

fun InputStream.readCapped(cap:Int=32*1024*1024):String {
    val buf=ByteArray(32768)
    val data=ByteArrayOutputStream()
    while(true) {
        val k=read(buf)
        if(k<0)break
        require(data.size()+k<=cap) { "文件过大，请分批处理" }
        data.write(buf,0,k)
    }
    return data.toByteArray().decodeToString(throwOnInvalidSequence=true)
}
fun Context.loadText(uri:Uri):String {
    require(uri.scheme=="content")
    return requireNotNull(contentResolver.openInputStream(uri)).buffered().use { f ->
        f.mark(4)
        val gz=f.read()==31 && f.read()==139
        f.reset()
        if(gz)GZIPInputStream(f).use { it.readCapped() } else f.readCapped()
    }
}
fun Context.writeText(uri:Uri,s:String,gzip:Boolean) {
    require(uri.scheme=="content")
    val bytes=s.encodeToByteArray()
    require(bytes.size<=32*1024*1024) { "超过可恢复的大小，请先按日期导出复盘，扩大并测试恢复上限后再迁移" }
    requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { out ->
        if(gzip)GZIPOutputStream(out).use{it.write(bytes)} else out.write(bytes)
    }
}
fun defaults(c:Context):State {
    val sample=codec.decodeFromString<Pack>(c.assets.open("example.json").bufferedReader().use{it.readText()})
    verifyPack(sample)
    val catalog=if(c.assets.list("")?.contains("catalog.json")==true)
        codec.decodeFromString<List<Move>>(c.assets.open("catalog.json").use{it.readCapped()})
        else emptyList()
    val empty=blank("blank")
    val extras=codec.decodeFromString<List<Lesson>>(c.assets.open("initial_templates.json").use{it.readCapped()})
    val b=Book((catalog+sample.moves).associateBy{it.id}, listOf(empty,sample.plan),Run(empty.id,today()),templates=extras)
    verifyBook(b)
    return State(b)
}
// 分块避免 Android CursorWindow 对单条大 JSON 的限制。每次只改发生变化的文档。
class Db(val c:Context):SQLiteOpenHelper(c,"lianji.db",null,1) {
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE doc(k TEXT NOT NULL,n INTEGER NOT NULL,v BLOB NOT NULL,PRIMARY KEY(k,n))")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
        error("缺少数据库迁移，保留原库")
    }
    fun load():State {
        var book:Book?=null
        var live:Session?=null
        val logs=mutableListOf<Session>()
        val data=ByteArrayOutputStream()
        var key=""
        fun applyRow() {
            if(key.isEmpty())return
            val s=data.toString("UTF-8")
            when(key) {
                "book" -> book=codec.decodeFromString<Book>(s)
                "active" -> live=codec.decodeFromString<Session>(s)
                else -> logs+=codec.decodeFromString<Session>(s)
            }
            data.reset()
        }
        readableDatabase.rawQuery("SELECT k,v FROM doc ORDER BY k,n",null).use { cur ->
            while(cur.moveToNext()) {
                val name=cur.getString(0)
                if(name!=key){ applyRow();key=name }
                data.write(cur.getBlob(1))
            }
        }
        applyRow()
        if(key.isEmpty())return defaults(c).also { commit(null,it) }
        return State(requireNotNull(book),live,logs.ordered())
    }
    fun commit(prev:State?,s:State) {
        val db=writableDatabase
        db.beginTransaction()
        try {
            fun put(key:String,text:String?) {
                db.delete("doc","k=?",arrayOf(key))
                val raw=text?.encodeToByteArray()?:return
                for(i in raw.indices step 196608) {
                    val v=ContentValues()
                    v.put("k",key);v.put("n",i)
                    v.put("v",raw.copyOfRange(i,minOf(raw.size,i+196608)))
                    db.insertOrThrow("doc",null,v)
                }
            }
            if(prev?.book!==s.book) {verifyBook(s.book);put("book",codec.encodeToString(s.book))}
            if(prev?.live!==s.live)put("active",s.live?.let{checkSession(it,s.book);codec.encodeToString(it)})
            if(prev?.logs!==s.logs) {
                val old=prev?.logs.orEmpty().associateBy { it.id }.toMutableMap()
                for(l in s.logs)if(old.remove(l.id)!==l) {
                    checkSession(l,s.book)
                    put("log/"+l.id,codec.encodeToString(l))
                }
                old.keys.forEach { put("log/"+it,null) }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
fun review(s:State,from:Int=Int.MIN_VALUE):String = buildString {
    appendLine("练迹｜每组 重量公斤×次数或秒数 @难度｜历时/计划休息/实际休息均为分秒｜~推算，—未知，*不参与拟合")
    for(l in s.logs.asReversed().filter{it.day>=from}) {
        appendLine(listOf(date(l.day),l.series,l.phase,l.lesson.title,if(l.quick)"补记" else clock(l.carry),
            listOf("常规","模拟","正式")[l.lesson.test],"疲劳"+l.fatigue,l.pain.joinToString()).filter{it.isNotBlank()}.joinToString(" · "))
        var prev=""
        for(r in l.rows) {
            val m=s.book.moves.getValue(r.rx.id)
            if(prev!=m.id) { appendLine();append(m.title+" ");prev=m.id }
            append((if(r.guessed)"~" else "")+(if(r.exclude)"*" else ""))
            append((if(m.mode==Mode.ASSIST)"助" else "")+(r.kg?.let{fmt(it)+"×"}?:"")+(r.reps?.toString()?:"计时"))
            append(r.rpe?.let{"@"+fmt(it)}?:"")
            append("["+(r.workMs?.let(::clock)?:"—")+"/"+(if(r.quick)"—" else clock(r.expectedMs))+"/"+
                (if(r.restEstimated)"~" else "")+(r.actualMs?.let(::clock)?:"—")+"] ")
            if(r.speed!=null)append(fmt(r.speed,3)+"米/秒("+r.source+") ")
        }
        appendLine();if(l.note.isNotBlank())appendLine(l.note)
    }
}
