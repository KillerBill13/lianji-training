package cn.lianji

// 除了创建唯一标识，没有 Android 或持久化依赖。所有时间计算基于单调毫秒。
object Machine {
    fun fresh(day:Int,series:String,lesson:Lesson,stamp:Stamp,phase:String="",fatigue:Int=0,pain:List<String> = emptyList()):Session {
        val i=lesson.items.indexOfFirst { !it.skip }
        require(i>=0) { "没有可用动作" }
        return Session(uid(),day,series,lesson,Stage.READY,stamp.wall,stamp.boot,stamp.t,
            index=i,phase=phase,fatigue=fatigue,pain=pain)
    }
    private fun Session.next() = lesson.items.indices.firstOrNull {
        !lesson.items[it].skip && count(it)<lesson.items[it].sets
    } ?: index

    fun select(s:Session,j:Int):Session {
        require(s.running && s.stage!=Stage.WORK && s.autoLeft==0 && !s.lesson.items[j].skip)
        return s.copy(index=j,revision=s.revision+1)
    }
    fun start(s:Session,t:Long):Session {
        require(s.stage==Stage.READY || s.stage==Stage.REST)
        require(s.rows.size<2000 && t>=s.base && !s.rx.skip)
        val prev=s.rows.lastOrNull()
        val linked=prev?.end?.let { end ->
            if (prev.actualMs==null && !prev.separated) {
                require(t>=end)
                s.rows.dropLast(1)+prev.copy(actualMs=t-end)
            } else null
        }
        val limit=if(s.autoLeft>0) s.autoWork else s.rx.limit
        return s.copy(stage=Stage.WORK,start=t,rows=linked?:s.rows,due=if(limit>0)t+limit*1000L else null,
            revision=s.revision+1,checked=t)
    }
    fun intervals(s:Session,t:Long,work:Int,rest:Int,count:Int):Session {
        require(s.rows.size+count<=2000)
        require(work in 1..7200 && rest in 0..7200 && count in 1..100 && s.autoLeft==0)
        return start(s.copy(autoLeft=count,autoWork=work,autoRest=rest),t)
    }
    fun end(s:Session,t:Long,guessed:Boolean=false):Session {
        val from=requireNotNull(s.start)
        require(s.stage==Stage.WORK && t>from && s.rows.size<2000)
        val left=(s.autoLeft-1).coerceAtLeast(0)
        val rest=when { left>0 -> s.autoRest; s.autoLeft==1 -> 0; else -> s.rx.rest }
        val x=SetEntry(uid(),s.index,s.rx,from,t,t-from,rest*1000L,kg=s.rx.kg,guessed=guessed,endedAt=s.segmentEpoch+t-s.base)
        val a=s.copy(rows=s.rows+x,stage=if(rest>0)Stage.REST else Stage.READY,
            start=null,due=if(rest>0)t+rest*1000L else null,checked=t,autoLeft=left,revision=s.revision+1)
        return when {
            left==0 -> a.copy(index=a.next(),autoWork=0,autoRest=0)
            rest==0 -> start(a,t)
            else -> a
        }
    }
    fun missed(s:Session,t:Long):Session {
        require(s.autoLeft==0 && s.stage==Stage.READY)
        val r=requireNotNull(s.rows.lastOrNull()) { "首组没有上次休息终点，请用补记" }
        require(!r.separated && r.actualMs==null && r.expectedMs>0)
        val begin=requireNotNull(r.end)+r.expectedMs
        require(t>begin) { "预定休息还没结束" }
        // 前一组实际休息来自推断，复盘时单独标记。
        val linked=start(s,begin)
        return end(linked.copy(rows=linked.rows.dropLast(1)+linked.rows.last().copy(restEstimated=true)),t,true)
    }
    fun extend(s:Session,ms:Long):Session {
        require(s.stage==Stage.REST && ms in 1..600000)
        val r=s.rows.last()
        require(r.expectedMs+ms<=86400000L)
        return s.copy(due=requireNotNull(s.due)+ms,revision=s.revision+1,
            rows=s.rows.dropLast(1)+r.copy(expectedMs=r.expectedMs+ms))
    }
    // 每个到点事件只消费一次。落后多个间隔时按原边界追赶，仅通知最后一个。
    fun advance(s:Session,t:Long):Pair<Session,String?> {
        var a=s
        var msg:String?=null
        var n=0
        while(a.running) {
            val at=a.due ?: break
            if(at>t) break
            require(++n<=202)
            when {
                a.stage==Stage.REST && a.autoLeft>0 -> { a=start(a,at); msg="开始下一轮" }
                a.stage==Stage.REST -> {
                    a=a.copy(stage=Stage.READY,due=null,checked=at,revision=a.revision+1)
                    msg="休息结束"
                }
                a.stage==Stage.WORK && a.autoLeft>0 -> {
                    a=end(a,at)
                    msg=if(a.autoLeft==0)"间歇完成" else if(a.stage==Stage.REST)"开始休息" else "开始下一轮"
                }
                a.stage==Stage.WORK -> {
                    a=a.copy(due=null,checked=at,revision=a.revision+1)
                    msg="达到目标时间，请结束动作"
                }
                else -> error("无效计时状态")
            }
        }
        return a to msg
    }
    fun confirm(s:Session,key:String,reps:Int?,kg:Double?,rpe:Double?,speed:Double?,source:String,mode:Mode):Session {
        val i=s.rows.indexOfFirst { it.key==key }
        require(i>=0)
        val r=s.rows[i]
        if(mode.timed)require((r.workMs?:0L)>0) else require(reps!=null && reps in 1..9999) { "请填实际次数" }
        require(kg==null || kg in 0.0..3000.0)
        if(mode==Mode.LOAD)require(kg!=null && kg>0) { "请填写工作重量" }
        if(mode==Mode.ASSIST)require(kg!=null) { "请填写辅助重量" }
        require(rpe==null || rpe in 1.0..10.0)
        require(speed==null || (mode==Mode.LOAD && speed in 0.01..6.0 && source.isNotBlank() && !r.guessed))
        val x=r.copy(saved=true,reps=if(mode.timed)null else reps,kg=kg,rpe=rpe,
            speed=speed,source=if(speed==null)"" else source.trim())
        return s.copy(rows=s.rows.at(i,x))
    }
    fun discardDraft(s:Session,key:String):Session {
        val i=s.rows.indexOfFirst{it.key==key}
        require(i>=0 && !s.rows[i].saved && s.stage!=Stage.DONE && s.stage!=Stage.WORK && s.autoLeft==0)
        val last=i==s.rows.lastIndex
        val list=s.rows.filterNot{it.key==key}.mapIndexed { j,r->
            if(j==i-1)r.copy(actualMs=null,restEstimated=false,separated=true) else r
        }
        val clear=last && s.stage==Stage.REST
        return s.copy(rows=list,stage=if(clear)Stage.READY else s.stage,due=if(clear)null else s.due,
            index=if(last)s.rows[i].index else s.index,revision=s.revision+1)
    }
    fun interrupt(s:Session,t:Long):Session {
        require(s.running)
        val rows=if(s.rows.isEmpty())s.rows else s.rows.dropLast(1)+s.rows.last().copy(separated=true)
        return s.copy(stage=Stage.INTERRUPTED,carry=s.length(t),checked=t,rows=rows,start=null,due=null,
            breakCount=s.breakCount+1,revision=s.revision+1,autoLeft=0,autoWork=0,autoRest=0)
    }
    fun resume(s:Session,stamp:Stamp):Session {
        require(s.stage==Stage.INTERRUPTED)
        return s.copy(stage=Stage.READY,segmentEpoch=stamp.wall,base=stamp.t,checked=stamp.t,boot=stamp.boot,revision=s.revision+1)
    }
    fun finish(s:Session,t:Long,note:String):Session {
        require(s.stage!=Stage.WORK && s.autoLeft==0)
        require(s.rows.isNotEmpty() && s.rows.all{it.saved}) { "请先确认未保存的组" }
        return s.copy(stage=Stage.DONE,carry=s.length(t),checked=t,start=null,due=null,note=note,revision=s.revision+1)
    }
}
