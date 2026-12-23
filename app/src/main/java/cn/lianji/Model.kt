package cn.lianji

import kotlin.math.*

data class Line(val a:Double,val b:Double,val r2:Double) {
    fun y(x:Double)=a+b*x
}
data class Obs(val x:Double,val y:Double,val w:Double=1.0)
data class Signal(val relative:Double?=null,val tempo:Double?=null,val effort:Double?=null,
    val weight:Double=1.0,val matched:Int=0)
object Model {
    fun round(kg:Double,step:Double)=max(step,kotlin.math.round(kg/step)*step)
    fun fit(v:List<Obs>):Line? {
        if(v.isEmpty())return null
        val w=v.sumOf { it.w }
        if(w<=0)return null
        val x=v.sumOf{it.x*it.w}/w
        val y=v.sumOf{it.y*it.w}/w
        val xx=v.sumOf{it.w*(it.x-x).pow(2)}
        val yy=v.sumOf{it.w*(it.y-y).pow(2)}
        val xy=v.sumOf{it.w*(it.x-x)*(it.y-y)}
        val slope=if(xx>1e-9)xy/xx else 0.0
        return Line(y-slope*x,slope,if(xx*yy>1e-12)(xy*xy/(xx*yy)).coerceIn(0.0,1.0) else 0.0)
    }
    // 个人、同动作、同设备、同向心速度定义。只在标定范围内插值。
    fun velocity(c:Calibration?,speed:Double?,source:String):Double? {
        if(c==null || speed==null || c.source!=source || c.oneMaxKg<=0)return null
        val p=c.points
        if(p.map{it.kg}.distinct().size<3 || speed !in p.minOf{it.speed}..p.maxOf{it.speed})return null
        val line=fit(p.map { Obs(it.speed,100*it.kg/c.oneMaxKg) })?:return null
        return line.y(speed).takeIf { line.b<0 && line.r2>=0.8 && it in 1.0..100.0 }
    }
    fun pace(r:SetEntry):Double? {
        val n=r.reps?:return null
        val ms=r.workMs?:return null
        return if(n>0 && ms>0 && !r.quick && !r.guessed) ms/(1000.0*n) else null
    }
    fun signal(r:SetEntry,prior:List<SetEntry>,c:Calibration?,t:Tune):Signal {
        val v=if(r.guessed)null else velocity(c,r.speed,r.source)
        val sec=pace(r)
        val similar=prior.filter { a -> a.saved && a.key!=r.key && a.rx.id==r.rx.id &&
            abs((a.kg?:0.0)-(r.kg?:0.0))<0.01 && a.reps==r.reps &&
            a.rx.limit==r.rx.limit && a.rx.interval==r.rx.interval && !a.exclude && !a.rx.easy && pace(a)!=null }
            .take(24)
        val sorted=similar.mapNotNull(::pace).sorted()
        val median=if(sorted.isEmpty())null else (sorted[(sorted.size-1)/2]+sorted[sorted.size/2])/2
        val tempo=if(sec!=null && median!=null) sec/median-1 else null
        // 同条件、有人工标签的组才用来估计个人难度。该值不命名为 VBT。
        val labels=similar.mapNotNull { a -> a.rpe?.let { Obs(requireNotNull(pace(a)),it) } }
        val line=fit(labels)
        val estimated=if(t.tempo>0 && sec!=null && labels.size>=5 && line!=null && line.b>0 && line.r2>=0.5 &&
            sec in labels.minOf{it.x}..labels.maxOf{it.x}) line.y(sec).coerceIn(1.0,10.0) else null
        val w=when { r.rpe!=null -> t.manual; v!=null -> 1.25; else -> 1.0 } *
            (if(r.guessed)t.estimated else 1.0) * (if(tempo!=null)1-t.tempo*min(1.0,abs(tempo)) else 1.0)
        return Signal(v,tempo,r.rpe?:estimated,if(r.guessed)min(w,0.95) else w,similar.size)
    }
    data class Trial(val rx:Rx,val rows:List<SetEntry>,val kg:Double?,val w:Double,val hard:Boolean) {
        fun minDone(m:Move)=rows.minOf { if(m.mode.timed)((it.workMs?:0L)/1000).toInt() else it.reps?:0 }
        fun success(m:Move)=rows.size>=rx.sets && minDone(m)>=rx.hi && !hard && rows.none{it.guessed}
    }
    fun propose(x:Rx,m:Move,t:Tune,phase:Phase,history:List<Session>,c:Calibration?,ahead:Int):Rx {
        if(x.fixed || x.interval || x.easy || m.mode==Mode.CARDIO)return x
        val relevant=history.asSequence().filter { it.lesson.test==0 && it.fatigue==0 && it.pain.isEmpty() }.map { s ->
            s.rows.filter { it.rx.id==m.id && it.saved && !it.exclude &&
                (m.mode!=Mode.BODY || abs((it.kg?:0.0)-(x.kg?:0.0))<0.01) && !it.rx.fixed &&
                !it.rx.easy && !it.rx.interval && it.rx.limit==x.limit && ((it.reps?:0)>0 || (it.workMs?:0L)>0) }
        }.filter { it.isNotEmpty() }.take(t.history+8).toList()
        val trials=relevant.take(t.history).mapIndexed { j,rs ->
            val older=relevant.drop(j+1).flatten()
            val group=rs.groupBy { it.index to it.kg }.values.maxBy { it.size }
            val a=group.first()
            val signals=group.map { signal(it,older,c,t) }
            val high=signals.any { (it.effort?:0.0)>min(9.0,a.rx.goal+1) || (it.relative?:0.0)>95 }
            Trial(a.rx,group,a.kg,signals.map{it.weight}.average(),high)
        }
        val last=trials.firstOrNull()
        val f=1+phase.influence*(phase.intensity-1)
        val canRaise=trials.size>=2 && trials.take(2).all { it.success(m) &&
            abs((it.kg?:0.0)-(last?.kg?:0.0))<0.01 && it.rx.lo>=x.lo && it.rx.hi>=x.hi }
        if(m.mode==Mode.BODY || m.mode==Mode.HOLD) {
            val step=if(m.mode.timed)5 else 1
            val eligible=last!=null && !last.hard && last.rows.none{it.guessed}
            val base=if(eligible)max(x.lo,min(requireNotNull(last).rx.lo,requireNotNull(last).minDone(m))) else x.lo
            val sameBand=trials.take(2).map {it.rx.hi}.distinct().size==1
            val raise=eligible && sameBand && canRaise
            val next=if(raise)min(requireNotNull(last).rx.hi,base+step) else base
            val n=(next*f).roundToInt().coerceIn(1,86400)
            return x.copy(lo=n,hi=max(n,min(86400,n+x.hi-x.lo)))
        }
        val direction=if(m.mode==Mode.ASSIST)-1 else 1
        val factor=if(direction==1)f else 1/f
        val prev=last?.kg
        if(last==null || prev==null || prev<=0)return x.copy(kg=x.kg?.let { round(it*factor,m.step) },factor=factor)
        val comparable=trials.filter{ it.kg!=null && it.kg>0 && abs(it.rx.lo-x.lo)<=2 }
        val points=comparable.reversed().mapIndexed { j,a -> Obs(j.toDouble(),ln(requireNotNull(a.kg)/a.rx.factor),a.w) }
        val line=fit(points)
        val anchor=prev/last.rx.factor
        val k=(points.size-1).coerceAtLeast(0)+ln(1.0+ahead.coerceAtLeast(0))
        val suggested=line?.let { exp(it.y(k)).coerceIn(anchor*0.9,anchor*1.1) }?:anchor
        val neutral=anchor+(suggested-anchor)*t.trend
        val attempt=if(canRaise && comparable.size>=2) {
            val inc=max(m.step,anchor*t.gain)
            if(inc<=anchor*0.10+1e-8)anchor+direction*inc else anchor
        } else if(direction>0)min(anchor,neutral) else max(anchor,neutral)
        val planned=round(max(0.0,attempt)*factor,m.step)
        val cap=if(direction>0)planned<=prev*1.10+1e-8 else planned>=prev*0.90-1e-8
        val risk=last.hard || last.rows.any{it.guessed} || last.minDone(m)<last.rx.lo || last.rows.size<last.rx.sets
        val kg=if(!cap || risk && direction*(planned-prev)>0)prev else planned
        return x.copy(kg=kg,factor=if(kg==prev)last.rx.factor else factor)
    }
}
