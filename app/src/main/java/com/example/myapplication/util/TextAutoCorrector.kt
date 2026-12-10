package com.example.myapplication.util

import com.example.myapplication.data.entity.Product
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Automatic spelling corrector, formatter, and fuzzy inventory matcher
 * tailored for SAI INFOTECH Billing, IT/Electronics, and general retail items.
 */
object TextAutoCorrector {

    private val uppercaseAcronyms = setOf(
        "USB", "HDMI", "VGA", "DVI", "DP", "SSD", "HDD", "NVME", "RAM", "ROM",
        "DDR", "DDR3", "DDR4", "DDR5", "CPU", "GPU", "UPS", "SMPS", "PSU", "PCB",
        "CCTV", "DVR", "NVR", "POE", "LED", "LCD", "OLED", "IPS", "WIFI", "LAN",
        "WAN", "RJ45", "CAT5", "CAT6", "CAT6A", "CAT7", "OTG", "AUX", "AV", "AC",
        "DC", "HP", "LG", "TV", "PC", "IT", "IP", "OS", "IC", "IO", "GST", "HSN",
        "SAC", "GSTIN", "UPI", "NEFT", "RTGS", "IMPS", "IFSC", "A4", "A5", "2D",
        "3D", "4K", "8K", "HD", "FHD", "UHD", "5G", "4G", "LTE", "BT", "NFC",
        "GB", "TB", "MB", "KB", "GHZ", "MHZ", "MM", "CM", "MTR", "PCS", "NOS",
        "BOX", "SET", "PKT", "DPI", "RGB", "DVD", "CD", "SD", "TF", "SIM",
        "AMD", "MSI", "ASUS", "ACER", "DELL", "IBM", "WD", "APC", "TP", "DLINK",
        "MI", "JBL", "BOAT", "SONY", "BOYA", "DJI", "ATX", "ITX"
    )

    private val specialCasing = mapOf(
        "wifi" to "WiFi",
        "nvme" to "NVMe",
        "iphone" to "iPhone",
        "ipad" to "iPad",
        "imac" to "iMac",
        "macbook" to "MacBook",
        "laserjet" to "LaserJet",
        "deskjet" to "DeskJet",
        "inkjet" to "InkJet",
        "ecotank" to "EcoTank",
        "thinkpad" to "ThinkPad",
        "ideapad" to "IdeaPad",
        "powerbank" to "Power Bank",
        "pendrive" to "Pen Drive",
        "harddisk" to "Hard Disk",
        "hardisk" to "Hard Disk",
        "sandisk" to "SanDisk",
        "tp-link" to "TP-Link",
        "tplink" to "TP-Link",
        "d-link" to "D-Link",
        "dlink" to "D-Link",
        "quickheal" to "Quick Heal",
        "kaspersky" to "Kaspersky",
        "logitech" to "Logitech",
        "zebronics" to "Zebronics",
        "frontech" to "Frontech",
        "lapcare" to "Lapcare",
        "portronics" to "Portronics",
        "quantum" to "Quantum",
        "hikvision" to "Hikvision",
        "cpplus" to "CP Plus",
        "dahua" to "Dahua",
        "epson" to "Epson",
        "canon" to "Canon",
        "brother" to "Brother",
        "samsung" to "Samsung",
        "lenovo" to "Lenovo",
        "seagate" to "Seagate",
        "crucial" to "Crucial",
        "kingston" to "Kingston",
        "corsair" to "Corsair",
        "intel" to "Intel",
        "nvidia" to "NVIDIA",
        "seznik" to "Seznik",
        "saiinfotech" to "Sai Infotech"
    )

    private val typoDictionary = mapOf(
        // Computer & IT Hardware
        "keybord" to "keyboard",
        "keybaord" to "keyboard",
        "keybard" to "keyboard",
        "keboard" to "keyboard",
        "keyboad" to "keyboard",
        "mous" to "mouse",
        "mose" to "mouse",
        "muose" to "mouse",
        "mause" to "mouse",
        "mousepad" to "mouse pad",
        "moniter" to "monitor",
        "monitr" to "monitor",
        "monter" to "monitor",
        "montior" to "monitor",
        "laptp" to "laptop",
        "labtop" to "laptop",
        "loptop" to "laptop",
        "latop" to "laptop",
        "laptob" to "laptop",
        "desktp" to "desktop",
        "dekstop" to "desktop",
        "destop" to "desktop",
        "compuer" to "computer",
        "computr" to "computer",
        "compter" to "computer",
        "comuter" to "computer",
        "printr" to "printer",
        "priter" to "printer",
        "prnter" to "printer",
        "scannr" to "scanner",
        "scaner" to "scanner",
        "projctor" to "projector",
        "projecter" to "projector",
        "cabel" to "cable",
        "cabls" to "cables",
        "cabl" to "cable",
        "cabels" to "cables",
        "adaptr" to "adapter",
        "adpter" to "adapter",
        "adaptor" to "adapter",
        "adpater" to "adapter",
        "chargar" to "charger",
        "chargr" to "charger",
        "chrger" to "charger",
        "chager" to "charger",
        "battry" to "battery",
        "batery" to "battery",
        "baterry" to "battery",
        "batry" to "battery",
        "pendrv" to "pendrive",
        "pendirve" to "pendrive",
        "pendriv" to "pendrive",
        "speker" to "speaker",
        "speakar" to "speaker",
        "spekar" to "speaker",
        "spekers" to "speakers",
        "hedphone" to "headphone",
        "headfone" to "headphone",
        "hedfone" to "headphone",
        "headphn" to "headphone",
        "earfone" to "earphone",
        "earphn" to "earphone",
        "microfone" to "microphone",
        "micrphone" to "microphone",
        "roter" to "router",
        "routr" to "router",
        "ruoter" to "router",
        "modam" to "modem",
        "tonar" to "toner",
        "tonner" to "toner",
        "cartrige" to "cartridge",
        "catridge" to "cartridge",
        "cartidge" to "cartridge",
        "cartrdge" to "cartridge",
        "motherbord" to "motherboard",
        "motheboard" to "motherboard",
        "mothrboard" to "motherboard",
        "proccessor" to "processor",
        "procesor" to "processor",
        "proccesor" to "processor",
        "cabinate" to "cabinet",
        "cabnet" to "cabinet",
        "grafics" to "graphics",
        "grapics" to "graphics",
        "graphic" to "graphics",
        "lazer" to "laser",
        "lazerjet" to "laserjet",
        "antivrus" to "antivirus",
        "antiviris" to "antivirus",
        "antivirous" to "antivirus",
        "softwar" to "software",
        "softwre" to "software",
        "hardwar" to "hardware",
        "hardwre" to "hardware",
        "netwrk" to "network",
        "netwrok" to "network",
        "swich" to "switch",
        "swtich" to "switch",
        "extention" to "extension",
        "extenshon" to "extension",
        "extenstion" to "extension",
        "bord" to "board",
        "scren" to "screen",
        "screne" to "screen",
        "dispaly" to "display",
        "disply" to "display",
        "tempred" to "tempered",
        "temprad" to "tempered",
        "covr" to "cover",
        "poch" to "pouch",
        "stnd" to "stand",
        "coolng" to "cooling",
        "coling" to "cooling",
        "therml" to "thermal",
        "thrmal" to "thermal",
        "papr" to "paper",
        "ppr" to "paper",
        "lable" to "label",
        "labl" to "label",
        "ribon" to "ribbon",
        "refil" to "refill",
        "refll" to "refill",
        "blak" to "black",
        "colr" to "color",
        "wirless" to "wireless",
        "wireles" to "wireless",
        "wirels" to "wireless",
        "blutooth" to "bluetooth",
        "bluetoth" to "bluetooth",
        "blutoth" to "bluetooth",
        "opticl" to "optical",
        "gamming" to "gaming",
        "orignal" to "original",
        "origional" to "original",
        "compatble" to "compatible",
        "compatable" to "compatible",
        "powr" to "power",
        "suply" to "supply",
        "conector" to "connector",
        "connetor" to "connector",
        "convertor" to "converter",
        "convrter" to "converter",
        "spliter" to "splitter",
        "camra" to "camera",
        "cemera" to "camera",
        "webcame" to "webcam",
        "tripode" to "tripod",
        "bakpack" to "backpack",
        "sleave" to "sleeve",
        "clening" to "cleaning",
        "screwdrivr" to "screwdriver",
        "hing" to "hinge",
        "hinges" to "hinges",
        "bezel" to "bezel",
        "touchpd" to "touchpad",
        "tuchpad" to "touchpad",
        "memry" to "memory",
        "memroy" to "memory",
        "storge" to "storage",
        "extrnal" to "external",
        "intrnal" to "internal",
        "portble" to "portable",
        "rechargable" to "rechargeable",
        "recargable" to "rechargeable",
        "standrd" to "standard",
        "premum" to "premium",
        "proffesional" to "professional",
        "accesory" to "accessory",
        "accesories" to "accessories",
        "acessories" to "accessories",
        "elektronic" to "electronic",
        "electroncs" to "electronics",
        "statoinery" to "stationery",
        "statonery" to "stationery",

        // Services & Billing Terms
        "servce" to "service",
        "servis" to "service",
        "servise" to "service",
        "servicing" to "servicing",
        "repari" to "repair",
        "repiar" to "repair",
        "repaire" to "repair",
        "reparing" to "repairing",
        "instalation" to "installation",
        "instaltion" to "installation",
        "installtion" to "installation",
        "maintanance" to "maintenance",
        "maintenence" to "maintenance",
        "maintance" to "maintenance",
        "waranty" to "warranty",
        "warenty" to "warranty",
        "warrnty" to "warranty",
        "formating" to "formatting",
        "formatng" to "formatting",
        "upgrde" to "upgrade",
        "upgard" to "upgrade",
        "replacment" to "replacement",
        "replcement" to "replacement",
        "configration" to "configuration",
        "trubleshooting" to "troubleshooting",
        "recovry" to "recovery",
        "bakup" to "backup",
        "quatation" to "quotation",
        "qoutation" to "quotation",
        "quotaton" to "quotation",
        "invoce" to "invoice",
        "invioce" to "invoice",
        "prouduct" to "product",
        "proudvt" to "product",
        "prodcut" to "product",
        "pruduct" to "product",
        "inventry" to "inventory",
        "inventoy" to "inventory",
        "custmer" to "customer",
        "costumer" to "customer",
        "custmor" to "customer",
        "suplier" to "supplier",
        "suplyer" to "supplier",
        "expence" to "expense",
        "expanse" to "expense",
        "reciept" to "receipt",
        "recipt" to "receipt",
        "paymnt" to "payment",
        "payemnt" to "payment",
        "discont" to "discount",
        "discout" to "discount",
        "balence" to "balance",
        "balnce" to "balance",
        "adress" to "address",
        "addres" to "address",
        "moblie" to "mobile",
        "mobil" to "mobile",
        "numbr" to "number",
        "nuber" to "number",
        "genral" to "general",
        "miscellanous" to "miscellaneous",
        "miscelaneous" to "miscellaneous",
        "electrcity" to "electricity",
        "electricty" to "electricity",
        "intenet" to "internet",
        "internt" to "internet",
        "transprt" to "transport",
        "delivry" to "delivery",
        "delivary" to "delivery",
        "salry" to "salary",
        "salery" to "salary",
        "ofice" to "office",
        "offce" to "office",
        "charg" to "charge",
        "chargs" to "charges",
        "chrges" to "charges"
    )

    private val canonicalDictionaryWords: List<String> by lazy {
        (typoDictionary.values + specialCasing.keys).distinct()
    }

    /**
     * Auto-corrects spelling, normalizes spaces, preserves acronyms, and applies clean Title Case
     * for product names, categories, and service descriptions.
     */
    fun correctProductName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return ""
        return cleaned.split(" ").joinToString(" ") { token ->
            correctSingleToken(token, titleCase = true)
        }
    }

    /**
     * Auto-corrects spelling and applies clean Title Case for customer/supplier names or addresses.
     */
    fun correctNameOrAddress(raw: String): String {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return ""
        return cleaned.split(" ").joinToString(" ") { token ->
            correctSingleToken(token, titleCase = true, useFuzzyDictionary = false)
        }
    }

    /**
     * Auto-corrects spelling for general text like expense titles, categories, and notes.
     */
    fun correctGeneralText(raw: String, titleCase: Boolean = false): String {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return ""
        val words = cleaned.split(" ").mapIndexed { index, token ->
            val shouldCap = titleCase || index == 0
            correctSingleToken(token, titleCase = shouldCap)
        }
        return words.joinToString(" ")
    }

    /**
     * Strips everything except digits from a phone string.
     */
    fun normalizePhoneDigits(rawPhone: String): String = rawPhone.filter { it.isDigit() }

    /**
     * Returns true if two phone strings refer to the same mobile/phone number
     * (exact digits match, or same last 10 digits when both have >= 10 digits).
     */
    fun phonesMatch(phoneA: String, phoneB: String): Boolean {
        val a = normalizePhoneDigits(phoneA)
        val b = normalizePhoneDigits(phoneB)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        if (a.length >= 10 && b.length >= 10) {
            return a.takeLast(10) == b.takeLast(10)
        }
        return false
    }

    /**
     * Finds an existing inventory product matching [rawName] via:
     * 1. Exact case-insensitive match
     * 2. Exact match after spelling auto-correction
     * 3. Close Levenshtein fuzzy match (prevents misspelled duplicate inventory items)
     */
    fun findBestInventoryMatch(rawName: String, products: List<Product>): Product? {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty() || products.isEmpty()) return null

        val rawNorm = normalizeForMatch(trimmed)
        products.firstOrNull { normalizeForMatch(it.name) == rawNorm }?.let { return it }

        val corrected = correctProductName(trimmed)
        val correctedNorm = normalizeForMatch(corrected)
        products.firstOrNull { normalizeForMatch(it.name) == correctedNorm }?.let { return it }

        // Fuzzy Levenshtein match only for names >= 5 characters to avoid false merges on short codes
        if (correctedNorm.length < 5) return null

        var bestProduct: Product? = null
        var bestScore = 0.0
        for (product in products) {
            val candidateNorm = normalizeForMatch(product.name)
            if (candidateNorm.length < 5) continue
            // Don't merge items that have different numbers/sizes (e.g. "256GB SSD" vs "512GB SSD")
            val inputNumbers = extractNumberTokens(correctedNorm)
            val candidateNumbers = extractNumberTokens(candidateNorm)
            if (inputNumbers != candidateNumbers) continue

            val dist = levenshteinDistance(correctedNorm, candidateNorm)
            val maxLen = max(correctedNorm.length, candidateNorm.length)
            val similarity = 1.0 - (dist.toDouble() / maxLen.toDouble())
            val maxAllowedDist = if (maxLen >= 10) 2 else 1
            if (dist <= maxAllowedDist && similarity >= 0.84 && similarity > bestScore) {
                bestScore = similarity
                bestProduct = product
            }
        }
        return bestProduct
    }

    private fun correctSingleToken(
        token: String,
        titleCase: Boolean,
        useFuzzyDictionary: Boolean = true
    ): String {
        if (token.isEmpty()) return token

        // Preserve leading/trailing punctuation while correcting core word
        val leadLen = token.indexOfFirst { it.isLetterOrDigit() }.let { if (it < 0) return token else it }
        val trailStart = token.indexOfLast { it.isLetterOrDigit() } + 1
        val prefix = token.substring(0, leadLen)
        val core = token.substring(leadLen, trailStart)
        val suffix = token.substring(trailStart)

        if (core.isEmpty()) return token

        // Keep purely numeric or alphanumeric model codes (e.g. "128GB", "632-L58P", "A123") cleanly uppercased if mixed
        val hasDigits = core.any { it.isDigit() }
        val lower = core.lowercase(Locale.US)

        val resolved: String = when {
            specialCasing.containsKey(lower) -> specialCasing.getValue(lower)
            uppercaseAcronyms.contains(core.uppercase(Locale.US)) -> core.uppercase(Locale.US)
            hasDigits -> {
                // Units like 256gb -> 256GB, 50mm -> 50MM, 12v -> 12V
                if (Regex("^\\d+(gb|tb|mb|kb|mm|cm|kg|gm|ml|mhz|ghz|w|v|a|k)$", RegexOption.IGNORE_CASE).matches(core)) {
                    core.uppercase(Locale.US)
                } else {
                    core
                }
            }
            typoDictionary.containsKey(lower) -> {
                formatWord(typoDictionary.getValue(lower), titleCase)
            }
            useFuzzyDictionary && lower.length >= 5 -> {
                val fuzzy = findCloseDictionaryWord(lower)
                if (fuzzy != null) {
                    formatWord(fuzzy, titleCase)
                } else {
                    formatWord(core, titleCase)
                }
            }
            else -> formatWord(core, titleCase)
        }

        return "$prefix$resolved$suffix"
    }

    private fun formatWord(word: String, titleCase: Boolean): String {
        val lower = word.lowercase(Locale.US)
        specialCasing[lower]?.let { return it }
        if (uppercaseAcronyms.contains(word.uppercase(Locale.US))) {
            return word.uppercase(Locale.US)
        }
        // Handle multi-word replacements like "mouse pad" or "hard disk"
        if (' ' in word) {
            return word.split(' ').joinToString(" ") { formatWord(it, titleCase) }
        }
        if (!titleCase) return word
        // If user intentionally typed ALL CAPS for a short 2-3 letter brand/code, keep it
        if (word.length in 2..3 && word.all { it.isUpperCase() }) return word
        return lower.replaceFirstChar { it.titlecase(Locale.US) }
    }

    private fun findCloseDictionaryWord(lowerWord: String): String? {
        var best: String? = null
        var bestDist = Int.MAX_VALUE
        for (dictWord in canonicalDictionaryWords) {
            if (' ' in dictWord) continue
            if (kotlin.math.abs(dictWord.length - lowerWord.length) > 1) continue
            if (dictWord.first() != lowerWord.first()) continue
            val dist = levenshteinDistance(lowerWord, dictWord)
            if (dist == 1 && dist < bestDist) {
                bestDist = dist
                best = dictWord
            }
        }
        return best
    }

    private fun normalizeForMatch(text: String): String {
        return text.trim()
            .lowercase(Locale.US)
            .replace(Regex("\\s+"), " ")
    }

    private fun extractNumberTokens(text: String): List<String> {
        return Regex("\\d+").findAll(text).map { it.value }.toList()
    }

    internal fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            System.arraycopy(curr, 0, prev, 0, b.length + 1)
        }
        return prev[b.length]
    }
}
