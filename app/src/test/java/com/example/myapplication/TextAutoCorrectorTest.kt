package com.example.myapplication

import com.example.myapplication.data.entity.Product
import com.example.myapplication.util.TextAutoCorrector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextAutoCorrectorTest {

    @Test
    fun correctsCommonHardwareAndBillingTypos() {
        assertEquals("HP Wireless Keyboard", TextAutoCorrector.correctProductName("hp wirless keybord"))
        assertEquals("256GB NVMe SSD", TextAutoCorrector.correctProductName("256gb nvme ssd"))
        assertEquals("Laptop Charger Adapter", TextAutoCorrector.correctProductName("labtop chargar adaptr"))
        assertEquals("LaserJet Toner Cartridge", TextAutoCorrector.correctProductName("lazerjet tonar cartrige"))
        assertEquals("USB Mouse Pad", TextAutoCorrector.correctProductName("usb mous pad"))
    }

    @Test
    fun fuzzyMatchesExistingInventoryWithoutMergingDifferentCapacities() {
        val inventory = listOf(
            Product(id = 1, name = "HP LaserJet Toner", sellingPrice = 850.0, currentStock = 10.0),
            Product(id = 2, name = "256GB NVMe SSD", sellingPrice = 1800.0, currentStock = 5.0),
            Product(id = 3, name = "512GB NVMe SSD", sellingPrice = 3200.0, currentStock = 4.0)
        )

        val matchedToner = TextAutoCorrector.findBestInventoryMatch("hp lazerjet tonner", inventory)
        assertNotNull(matchedToner)
        assertEquals(1L, matchedToner?.id)

        // Must NOT confuse 128GB with 256GB
        val noMismatch = TextAutoCorrector.findBestInventoryMatch("128GB NVMe SSD", inventory)
        assertNull(noMismatch)
    }

    @Test
    fun matchesPhoneNumbersAcrossFormats() {
        assertTrue(TextAutoCorrector.phonesMatch("+91 98765-43210", "9876543210"))
        assertTrue(TextAutoCorrector.phonesMatch("09876543210", "98765 43210"))
        assertFalse(TextAutoCorrector.phonesMatch("9876543210", "9876543211"))
    }
}
