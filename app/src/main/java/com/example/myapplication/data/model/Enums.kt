package com.example.myapplication.data.model

enum class StateType {
    INTRA_STATE, // CGST + SGST
    INTER_STATE  // IGST
}

enum class PaymentStatus {
    PAID,
    UNPAID,
    PARTIAL
}

enum class QuotationStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    CONVERTED
}

enum class StockAdjustmentType {
    ADD,
    DEDUCT
}

enum class PrinterType(val displayName: String) {
    WIFI("Wi-Fi"),
    BLUETOOTH("Bluetooth"),
    IP("IP / Network")
}
