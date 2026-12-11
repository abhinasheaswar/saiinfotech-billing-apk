package com.example.myapplication

import com.example.myapplication.data.entity.Product
import com.example.myapplication.util.BarcodeLabelGenerator
import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.Code128Writer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeLabelGeneratorTest {

    @Test
    fun resolveOrGenerateBarcodeUsesExistingWhenPresent() {
        val product = Product(id = 42L, name = "Wireless Keyboard", barcode = "8901234567890")
        assertEquals("8901234567890", BarcodeLabelGenerator.resolveOrGenerateBarcode(product))
    }

    @Test
    fun resolveOrGenerateBarcodeCreatesShortCode128WhenMissing() {
        val product = Product(id = 42L, name = "USB Hub 4-Port", barcode = null)
        val generated = BarcodeLabelGenerator.resolveOrGenerateBarcode(product)
        assertEquals("SI000042", generated)
        val matrix = Code128Writer().encode(generated, BarcodeFormat.CODE_128, 300, 80)
        assertTrue(matrix.width >= 300)
        assertTrue(matrix.height >= 80)
    }

    @Test
    fun sanitizeBarcodeStripsNonAsciiAndKeepsValidCode128() {
        val sanitized = BarcodeLabelGenerator.sanitizeBarcodeForCode128("  SI-1002₹  ")
        assertEquals("SI-1002", sanitized)
    }

    @Test
    fun seznik632L58pStickerSizesRespect203DpiAnd384DotHeadWidth() {
        val s50x25 = BarcodeLabelGenerator.findStickerSizeById("50x25")
        assertEquals(384, s50x25.widthDots203Dpi)
        assertEquals(200, s50x25.heightDots203Dpi)
        assertEquals(0, s50x25.widthDots203Dpi % 8)

        val s40x25 = BarcodeLabelGenerator.findStickerSizeById("40x25")
        assertEquals(320, s40x25.widthDots203Dpi)
        assertEquals(200, s40x25.heightDots203Dpi)

        val s58x40 = BarcodeLabelGenerator.findStickerSizeById("58x40")
        assertEquals(384, s58x40.widthDots203Dpi)
        assertEquals(320, s58x40.heightDots203Dpi)
    }
}
