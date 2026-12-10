package com.example.myapplication.data.converter

import androidx.room.TypeConverter
import com.example.myapplication.data.model.PaymentStatus
import com.example.myapplication.data.model.PrinterType
import com.example.myapplication.data.model.QuotationStatus
import com.example.myapplication.data.model.StateType
import com.example.myapplication.data.model.StockAdjustmentType

class Converters {

    @TypeConverter
    fun fromStateType(value: StateType): String = value.name

    @TypeConverter
    fun toStateType(value: String): StateType = try {
        StateType.valueOf(value)
    } catch (e: Exception) {
        StateType.INTRA_STATE
    }

    @TypeConverter
    fun fromPaymentStatus(value: PaymentStatus): String = value.name

    @TypeConverter
    fun toPaymentStatus(value: String): PaymentStatus = try {
        PaymentStatus.valueOf(value)
    } catch (e: Exception) {
        PaymentStatus.UNPAID
    }

    @TypeConverter
    fun fromQuotationStatus(value: QuotationStatus): String = value.name

    @TypeConverter
    fun toQuotationStatus(value: String): QuotationStatus = try {
        QuotationStatus.valueOf(value)
    } catch (e: Exception) {
        QuotationStatus.PENDING
    }

    @TypeConverter
    fun fromStockAdjustmentType(value: StockAdjustmentType): String = value.name

    @TypeConverter
    fun toStockAdjustmentType(value: String): StockAdjustmentType = try {
        StockAdjustmentType.valueOf(value)
    } catch (e: Exception) {
        StockAdjustmentType.ADD
    }

    @TypeConverter
    fun fromPrinterType(value: PrinterType): String = value.name

    @TypeConverter
    fun toPrinterType(value: String): PrinterType = try {
        PrinterType.valueOf(value)
    } catch (e: Exception) {
        PrinterType.WIFI
    }
}
