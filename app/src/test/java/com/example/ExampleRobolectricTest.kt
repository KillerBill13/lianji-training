package com.example

import android.app.Notification
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import cn.lianji.Alerts
import cn.lianji.Machine
import cn.lianji.defaults
import cn.lianji.stamp
import cn.lianji.today
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("练迹", appName)
  }

  @Test
  fun `default plan and controller notification`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    Alerts.channels(context)
    val s = defaults(context)
    assertEquals(3, s.book.plan().phases.size)
    assertTrue(s.book.plan().days.all { it.items.isEmpty() })
    assertEquals(2, s.book.plans.size)
    assertTrue(s.book.templates.any { it.items.any { r -> r.interval } })
    val n = Alerts.controller(context, s)
    assertEquals(Alerts.LOW, n.channelId)
    assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
    assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
  }

  @Test
  fun `active controller has start and end actions`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    Alerts.channels(context)
    val s = defaults(context)
    val a = Machine.fresh(today(), "演示", s.book.plans.last().days.first(), context.stamp())
    val n = Alerts.controller(context, s.copy(live = a))
    assertTrue(n.actions.any { it.title == "开始动作" })
    val m = Alerts.controller(context, s.copy(live = Machine.start(a, a.base + 1000)))
    assertTrue(m.actions.any { it.title == "结束动作" })
  }
}
