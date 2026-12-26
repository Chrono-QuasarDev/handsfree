package com.handsfree.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetActionRouterTest {

    @Test
    fun parsesKnownWidgetActions() {
        assertEquals(WidgetAction.OPEN_TELECEL_FLEXI, WidgetActionRouter.parse("flexi_data"))
        assertEquals(WidgetAction.CHECK_AIRTIME_BALANCE, WidgetActionRouter.parse("check_balance"))
        assertEquals(WidgetAction.OPEN_MTN_DATA_BALANCE, WidgetActionRouter.parse("mtn_data"))
    }

    @Test
    fun rejectsUnknownOrNullWidgetActions() {
        assertNull(WidgetActionRouter.parse(null))
        assertNull(WidgetActionRouter.parse(""))
        assertNull(WidgetActionRouter.parse("auto_send_money"))
    }
}
