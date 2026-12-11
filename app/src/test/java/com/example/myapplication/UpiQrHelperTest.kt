package com.example.myapplication

import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.ui.viewmodel.BillDraftItem
import com.example.myapplication.util.UpiQrHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpiQrHelperTest {

    @Test
    fun buildUpiPaymentUri_formatsAmountAndNote() {
        val uri = UpiQrHelper.buildUpiPaymentUri(
            upiId = "saiinfotech@okicici",
            payeeName = "SAI INFOTECH",
            amount = 1499.5,
            note = "SAI-26-001"
        )
        assertEquals(
            "upi://pay?pa=saiinfotech%40okicici&pn=SAI%20INFOTECH&cu=INR&am=1499.50&tn=SAI-26-001",
            uri
        )
    }

    @Test
    fun hasUpiDisplayContent_respectsToggleAndUpiId() {
        val disabled = CompanySettings(upiEnabled = false, upiId = "shop@upi")
        assertFalse(UpiQrHelper.hasUpiDisplayContent(disabled))

        val empty = CompanySettings(upiEnabled = true, upiId = "", upiQrPath = null)
        assertFalse(UpiQrHelper.hasUpiDisplayContent(empty))

        val enabled = CompanySettings(upiEnabled = true, upiId = "saiinfotech@upi")
        assertTrue(UpiQrHelper.hasUpiDisplayContent(enabled))
    }

    @Test
    fun nonGstBillDraftItems_haveZeroTax() {
        val gstItem = BillDraftItem(
            localId = 1L,
            productName = "Mouse",
            quantity = 2.0,
            rate = 500.0,
            discountAmount = 100.0,
            gstRate = 18.0
        )
        val nonGstItem = gstItem.copy(gstRate = 0.0)
        assertEquals(0.0, nonGstItem.gstAmount(), 0.0001)
        assertEquals(900.0, nonGstItem.lineTotal(), 0.0001)
    }
}
