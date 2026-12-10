package com.example.myapplication

import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.entity.Product
import com.example.myapplication.data.model.PaymentStatus
import com.example.myapplication.data.model.StateType
import org.junit.Assert.assertEquals
import org.junit.Test

class DatabaseUnitTest {

    @Test
    fun companySettings_defaultValues_areCorrect() {
        val settings = CompanySettings()
        assertEquals("SAI INFOTECH", settings.businessName)
        assertEquals("32GDEPR4446G1ZH", settings.gstin)
        assertEquals("INV-2026-", settings.invoicePrefix)
        assertEquals("QUO-2026-", settings.quotationPrefix)
        assertEquals("#1976D2", settings.primaryColorHex)
        assertEquals("#FF9800", settings.secondaryColorHex)
    }

    @Test
    fun product_instantiation_isCorrect() {
        val product = Product(
            name = "Test Product",
            hsn = "8471",
            purchasePrice = 100.0,
            sellingPrice = 150.0,
            gstRate = 18.0,
            currentStock = 10.0
        )
        assertEquals("Test Product", product.name)
        assertEquals(150.0, product.sellingPrice, 0.01)
        assertEquals(18.0, product.gstRate, 0.01)
    }

    @Test
    fun stateType_enum_values() {
        assertEquals(2, StateType.values().size)
        assertEquals(StateType.INTRA_STATE, StateType.valueOf("INTRA_STATE"))
        assertEquals(StateType.INTER_STATE, StateType.valueOf("INTER_STATE"))
    }

    @Test
    fun paymentStatus_enum_values() {
        assertEquals(3, PaymentStatus.values().size)
        assertEquals(PaymentStatus.PAID, PaymentStatus.valueOf("PAID"))
        assertEquals(PaymentStatus.UNPAID, PaymentStatus.valueOf("UNPAID"))
        assertEquals(PaymentStatus.PARTIAL, PaymentStatus.valueOf("PARTIAL"))
    }
}
