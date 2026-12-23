package cn.lianji

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import android.app.Notification

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun defaultPlanAndChannels() {
        val s=defaults(context)
        assertEquals(3,s.book.plan().phases.size)
        assertTrue(s.book.plan().days.all{it.items.isEmpty()})
        assertEquals(2,s.book.plans.size)
        assertTrue(s.book.templates.any{it.items.any{r->r.interval}})
        val n=Alerts.controller(context,s)
        assertEquals(Alerts.LOW,n.channelId)
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT !=0)
        assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE !=0)
    }
    @Test fun activeControllerHasControls() {
        val s=defaults(context)
        val a=Machine.fresh(today(),"演示",s.book.plans.last().days.first(),context.stamp())
        val n=Alerts.controller(context,s.copy(live=a))
        assertTrue(n.actions.any{it.title=="开始动作"})
        val m=Alerts.controller(context,s.copy(live=Machine.start(a,a.base+1000)))
        assertTrue(m.actions.any{it.title=="结束动作"})
    }
}
