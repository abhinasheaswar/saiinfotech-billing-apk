package com.example.myapplication

import com.example.myapplication.data.remote.NeonServerConfig
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI

class NeonSchemaInspectTest {

    private fun postNeonSql(jsonPayload: String): String {
        val raw = NeonServerConfig.DEFAULT_DATABASE_URL
        val host = raw.substringAfterLast("@").substringBefore("/").substringBefore("?").substringBefore(":")
        val normalizedConn = raw.substringBefore("?") + "?sslmode=require"
        val conn = (URI("https://$host/sql").toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Neon-Connection-String", normalizedConn)
        }
        conn.outputStream.use { it.write(jsonPayload.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        assertTrue("Expected HTTP 2xx from Neon /sql, got $code: $body", code in 200..299)
        return body
    }

    @Test
    fun testNeonConnectionReadsLiveDatabaseStats() {
        val body = postNeonSql("""{"query":"SELECT current_database() AS db_name","params":[]}""")
        assertTrue("Expected neondb database in response, got: $body", body.contains("neondb"))
    }

    @Test
    fun testCompanySettingsUpiQrColumnsExistInNeon() {
        val createAndAlterPayload = """
            {
              "queries": [
                {
                  "query": "CREATE TABLE IF NOT EXISTS company_settings (id INTEGER PRIMARY KEY, business_name TEXT NOT NULL DEFAULT 'SAI INFOTECH', gstin TEXT NOT NULL DEFAULT '', address TEXT NOT NULL DEFAULT '', phone TEXT NOT NULL DEFAULT '', email TEXT NOT NULL DEFAULT '', invoice_prefix TEXT NOT NULL DEFAULT 'INV-2026-', quotation_prefix TEXT NOT NULL DEFAULT 'QUO-2026-', default_gst_rate DOUBLE PRECISION NOT NULL DEFAULT 18.0, terms_and_conditions TEXT NOT NULL DEFAULT '', bank_details_enabled BOOLEAN NOT NULL DEFAULT FALSE, bank_name TEXT NOT NULL DEFAULT '', account_number TEXT NOT NULL DEFAULT '', ifsc_code TEXT NOT NULL DEFAULT '', branch TEXT NOT NULL DEFAULT '', upi_enabled BOOLEAN NOT NULL DEFAULT TRUE, upi_id TEXT NOT NULL DEFAULT '', upi_name TEXT NOT NULL DEFAULT '', upi_qr_base64 TEXT NOT NULL DEFAULT '', updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)",
                  "params": []
                },
                {"query": "ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS upi_enabled BOOLEAN NOT NULL DEFAULT TRUE", "params": []},
                {"query": "ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS upi_id TEXT NOT NULL DEFAULT ''", "params": []},
                {"query": "ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS upi_name TEXT NOT NULL DEFAULT ''", "params": []},
                {"query": "ALTER TABLE company_settings ADD COLUMN IF NOT EXISTS upi_qr_base64 TEXT NOT NULL DEFAULT ''", "params": []}
              ]
            }
        """.trimIndent()
        postNeonSql(createAndAlterPayload)

        val colsBody = postNeonSql(
            """{"query":"SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'company_settings'","params":[]}"""
        )
        assertTrue("Missing upi_enabled column: $colsBody", colsBody.contains("upi_enabled"))
        assertTrue("Missing upi_id column: $colsBody", colsBody.contains("upi_id"))
        assertTrue("Missing upi_name column: $colsBody", colsBody.contains("upi_name"))
        assertTrue("Missing upi_qr_base64 column: $colsBody", colsBody.contains("upi_qr_base64"))
    }

    @Test
    fun testProductsBarcodeColumnExistsInNeon() {
        postNeonSql(
            """{"query":"ALTER TABLE products ADD COLUMN IF NOT EXISTS barcode TEXT NOT NULL DEFAULT ''","params":[]}"""
        )
        val colsBody = postNeonSql(
            """{"query":"SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'products'","params":[]}"""
        )
        assertTrue("Missing barcode column on products: $colsBody", colsBody.contains("barcode"))
    }

    @Test
    fun testDeletedRecordsTombstoneTableWorksInNeon() {
        postNeonSql(
            """
                {
                  "query": "CREATE TABLE IF NOT EXISTS deleted_records (entity_type TEXT NOT NULL, record_key TEXT NOT NULL, deleted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (entity_type, record_key))",
                  "params": []
                }
            """.trimIndent()
        )
        val colsBody = postNeonSql(
            """{"query":"SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deleted_records'","params":[]}"""
        )
        assertTrue("Missing entity_type column: $colsBody", colsBody.contains("entity_type"))
        assertTrue("Missing record_key column: $colsBody", colsBody.contains("record_key"))
        assertTrue("Missing deleted_at column: $colsBody", colsBody.contains("deleted_at"))

        // Round-trip upsert -> select -> cleanup sentinel tombstone
        val sentinelKey = "__unit_test_tombstone_check__"
        postNeonSql(
            """
                {
                  "query": "INSERT INTO deleted_records (entity_type, record_key, deleted_at) VALUES ($1, $2, CURRENT_TIMESTAMP) ON CONFLICT (entity_type, record_key) DO UPDATE SET deleted_at = CURRENT_TIMESTAMP",
                  "params": ["product", "$sentinelKey"]
                }
            """.trimIndent()
        )
        val selectBody = postNeonSql(
            """{"query":"SELECT entity_type, record_key FROM deleted_records WHERE entity_type = $1 AND record_key = $2","params":["product","$sentinelKey"]}"""
        )
        assertTrue("Expected sentinel tombstone in deleted_records: $selectBody", selectBody.contains(sentinelKey))

        postNeonSql(
            """{"query":"DELETE FROM deleted_records WHERE entity_type = $1 AND record_key = $2","params":["product","$sentinelKey"]}"""
        )
    }

    @Test
    fun testServerSideTombstoneTriggersBlockResurrectionInNeon() {
        val escapeJson: (String) -> String = { s ->
            s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
        }

        val ddlStatements = mutableListOf(
            """
            CREATE TABLE IF NOT EXISTS deleted_records (
                entity_type TEXT NOT NULL,
                record_key TEXT NOT NULL,
                deleted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                PRIMARY KEY (entity_type, record_key)
            )
            """.trimIndent(),
            """
            CREATE TABLE IF NOT EXISTS quotations (
                id SERIAL PRIMARY KEY,
                quotation_no TEXT UNIQUE NOT NULL,
                quotation_date TEXT NOT NULL,
                validity_date TEXT,
                customer TEXT,
                customer_phone TEXT,
                customer_address TEXT,
                customer_gstin TEXT,
                tax_mode TEXT,
                subtotal DOUBLE PRECISION DEFAULT 0,
                discount_amount DOUBLE PRECISION DEFAULT 0,
                gst DOUBLE PRECISION DEFAULT 0,
                total DOUBLE PRECISION DEFAULT 0,
                status TEXT DEFAULT 'PENDING',
                terms TEXT,
                items TEXT DEFAULT '[]',
                updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """.trimIndent(),
            """
            CREATE OR REPLACE FUNCTION sai_extract_tombstone_key(p_table TEXT, p_row JSONB)
            RETURNS TABLE(entity_type TEXT, record_key TEXT, phone_digits TEXT)
            LANGUAGE plpgsql
            AS ${'$'}${'$'}
            DECLARE
                v_raw_date TEXT;
                v_norm_date TEXT;
                v_cat TEXT;
                v_desc TEXT;
                v_amt DOUBLE PRECISION;
                v_phone_key TEXT;
                v_digits TEXT;
            BEGIN
                IF p_table = 'products' THEN
                    RETURN QUERY SELECT 'product'::TEXT, LOWER(TRIM(COALESCE(p_row->>'name', ''))), ''::TEXT;
                ELSIF p_table = 'inventory' THEN
                    RETURN QUERY SELECT 'product'::TEXT, LOWER(TRIM(COALESCE(p_row->>'product_name', ''))), ''::TEXT;
                ELSIF p_table = 'suppliers' THEN
                    RETURN QUERY SELECT 'supplier'::TEXT, LOWER(TRIM(COALESCE(p_row->>'name', ''))), ''::TEXT;
                ELSIF p_table = 'invoices' THEN
                    RETURN QUERY SELECT 'invoice'::TEXT, LOWER(TRIM(COALESCE(p_row->>'invoice_no', ''))), ''::TEXT;
                ELSIF p_table = 'quotations' THEN
                    RETURN QUERY SELECT 'quotation'::TEXT, LOWER(TRIM(COALESCE(p_row->>'quotation_no', ''))), ''::TEXT;
                ELSIF p_table = 'customers' THEN
                    v_digits := REGEXP_REPLACE(COALESCE(p_row->>'phone', ''), '[^0-9]', '', 'g');
                    v_phone_key := LOWER(TRIM(COALESCE(p_row->>'phone_key', '')));
                    IF v_phone_key = '' THEN
                        IF v_digits <> '' THEN
                            v_phone_key := v_digits;
                        ELSE
                            v_phone_key := 'name:' || LOWER(TRIM(COALESCE(p_row->>'name', '')));
                        END IF;
                    END IF;
                    RETURN QUERY SELECT 'customer'::TEXT, v_phone_key, v_digits;
                ELSIF p_table = 'expenses' THEN
                    v_raw_date := TRIM(COALESCE(p_row->>'expense_date', ''));
                    IF v_raw_date ~ '^\d{4}-\d{2}-\d{2}${'$'}' THEN
                        v_norm_date := SUBSTRING(v_raw_date, 9, 2) || '-' || SUBSTRING(v_raw_date, 6, 2) || '-' || SUBSTRING(v_raw_date, 1, 4);
                    ELSE
                        v_norm_date := v_raw_date;
                    END IF;
                    v_cat := LOWER(TRIM(COALESCE(NULLIF(TRIM(COALESCE(p_row->>'category', '')), ''), 'general')));
                    v_desc := LOWER(TRIM(COALESCE(NULLIF(TRIM(COALESCE(p_row->>'description', '')), ''), v_cat)));
                    v_amt := ABS(COALESCE(NULLIF(p_row->>'amount', '')::DOUBLE PRECISION, 0));
                    RETURN QUERY SELECT 'expense'::TEXT,
                        v_norm_date || '|' || v_cat || '|' || v_desc || '|' || TO_CHAR(v_amt, 'FM999999999990.00'),
                        ''::TEXT;
                END IF;
            END;
            ${'$'}${'$'}
            """.trimIndent(),
            """
            CREATE OR REPLACE FUNCTION sai_tombstone_block_insert()
            RETURNS TRIGGER
            LANGUAGE plpgsql
            AS ${'$'}${'$'}
            DECLARE
                v_type TEXT;
                v_key TEXT;
                v_digits TEXT;
            BEGIN
                SELECT entity_type, record_key, phone_digits
                  INTO v_type, v_key, v_digits
                  FROM sai_extract_tombstone_key(TG_TABLE_NAME, to_jsonb(NEW));

                IF v_type IS NOT NULL AND v_key IS NOT NULL AND v_key <> '' THEN
                    IF EXISTS (
                        SELECT 1 FROM deleted_records d
                        WHERE d.entity_type = v_type
                          AND (
                              d.record_key = v_key
                              OR (
                                  v_type = 'customer'
                                  AND LENGTH(v_digits) >= 10
                                  AND LENGTH(REGEXP_REPLACE(d.record_key, '[^0-9]', '', 'g')) >= 10
                                  AND RIGHT(REGEXP_REPLACE(d.record_key, '[^0-9]', '', 'g'), 10) = RIGHT(v_digits, 10)
                              )
                          )
                    ) THEN
                        RETURN NULL;
                    END IF;
                END IF;
                RETURN NEW;
            END;
            ${'$'}${'$'}
            """.trimIndent(),
            """
            CREATE OR REPLACE FUNCTION sai_tombstone_record_delete()
            RETURNS TRIGGER
            LANGUAGE plpgsql
            AS ${'$'}${'$'}
            DECLARE
                v_type TEXT;
                v_key TEXT;
                v_digits TEXT;
            BEGIN
                SELECT entity_type, record_key, phone_digits
                  INTO v_type, v_key, v_digits
                  FROM sai_extract_tombstone_key(TG_TABLE_NAME, to_jsonb(OLD));

                IF v_type IS NOT NULL AND v_key IS NOT NULL AND v_key <> '' THEN
                    INSERT INTO deleted_records (entity_type, record_key, deleted_at)
                    VALUES (v_type, v_key, CURRENT_TIMESTAMP)
                    ON CONFLICT (entity_type, record_key) DO UPDATE SET
                        deleted_at = CURRENT_TIMESTAMP;
                END IF;
                RETURN OLD;
            END;
            ${'$'}${'$'}
            """.trimIndent()
        )
        listOf("products", "inventory", "customers", "suppliers", "invoices", "quotations", "expenses").forEach { table ->
            ddlStatements += "DROP TRIGGER IF EXISTS trg_sai_block_insert_$table ON $table"
            ddlStatements += "CREATE TRIGGER trg_sai_block_insert_$table BEFORE INSERT ON $table FOR EACH ROW EXECUTE FUNCTION sai_tombstone_block_insert()"
            ddlStatements += "DROP TRIGGER IF EXISTS trg_sai_record_delete_$table ON $table"
            ddlStatements += "CREATE TRIGGER trg_sai_record_delete_$table AFTER DELETE ON $table FOR EACH ROW EXECUTE FUNCTION sai_tombstone_record_delete()"
        }
        // Also purge any rows already resurrected before triggers were installed
        ddlStatements += "DELETE FROM invoices WHERE LOWER(TRIM(invoice_no)) IN (SELECT record_key FROM deleted_records WHERE entity_type = 'invoice')"
        ddlStatements += "DELETE FROM products WHERE LOWER(TRIM(name)) IN (SELECT record_key FROM deleted_records WHERE entity_type = 'product')"
        ddlStatements += "DELETE FROM inventory WHERE LOWER(TRIM(product_name)) IN (SELECT record_key FROM deleted_records WHERE entity_type = 'product')"
        ddlStatements += "DELETE FROM suppliers WHERE LOWER(TRIM(name)) IN (SELECT record_key FROM deleted_records WHERE entity_type = 'supplier')"
        ddlStatements += "DELETE FROM quotations WHERE LOWER(TRIM(quotation_no)) IN (SELECT record_key FROM deleted_records WHERE entity_type = 'quotation')"
        ddlStatements += "DELETE FROM customers WHERE LOWER(TRIM(phone_key)) IN (SELECT record_key FROM deleted_records WHERE entity_type = 'customer')"

        val queriesJson = ddlStatements.joinToString(",") { sql ->
            """{"query":"${escapeJson(sql)}","params":[]}"""
        }
        postNeonSql("""{"queries":[$queriesJson]}""")

        // End-to-end live trigger verification using a temporary sentinel invoice
        val testInvNo = "__TEST_TRIGGER_INV_999__"
        val testInvKey = testInvNo.lowercase()
        try {
            // 1. Clean any prior sentinel tombstone & insert sentinel invoice
            postNeonSql("""{"query":"DELETE FROM deleted_records WHERE entity_type = 'invoice' AND record_key = $1","params":["$testInvKey"]}""")
            postNeonSql(
                """{"query":"INSERT INTO invoices (invoice_no, invoice_date, customer, bill_type, payment_mode, subtotal, gst, total, notes, items, tax_rate, tax_mode, discount_pct, discount_amount) VALUES ($1, '11-12-2026', 'Test', 'GST Invoice', 'Cash', 100, 18, 118, '', '[]', 18, 'Intra-state (CGST + SGST)', 0, 0)","params":["$testInvNo"]}"""
            )

            // 2. Delete sentinel invoice with plain DELETE (simulating PC / Neon Console) -> AFTER DELETE trigger must create tombstone automatically
            postNeonSql("""{"query":"DELETE FROM invoices WHERE invoice_no = $1","params":["$testInvNo"]}""")
            val tombBody = postNeonSql("""{"query":"SELECT record_key FROM deleted_records WHERE entity_type = 'invoice' AND record_key = $1","params":["$testInvKey"]}""")
            assertTrue("Expected AFTER DELETE trigger to auto-record tombstone: $tombBody", tombBody.contains(testInvKey))

            // 3. Simulate an OLD device attempting to resurrect the deleted invoice -> BEFORE INSERT trigger must silently block it!
            postNeonSql(
                """{"query":"INSERT INTO invoices (invoice_no, invoice_date, customer, bill_type, payment_mode, subtotal, gst, total, notes, items, tax_rate, tax_mode, discount_pct, discount_amount) VALUES ($1, '11-12-2026', 'Stale Device', 'GST Invoice', 'Cash', 100, 18, 118, '', '[]', 18, 'Intra-state (CGST + SGST)', 0, 0) ON CONFLICT (invoice_no) DO UPDATE SET customer = EXCLUDED.customer","params":["$testInvNo"]}"""
            )
            val countBody = postNeonSql("""{"query":"SELECT COUNT(*) AS cnt FROM invoices WHERE invoice_no = $1","params":["$testInvNo"]}""")
            assertTrue("Expected BEFORE INSERT trigger to block stale resurrection (cnt=0), got: $countBody", countBody.contains("\"cnt\":\"0\"") || countBody.contains("\"cnt\":0"))
        } finally {
            postNeonSql("""{"query":"DELETE FROM invoices WHERE invoice_no = $1","params":["$testInvNo"]}""")
            postNeonSql("""{"query":"DELETE FROM deleted_records WHERE entity_type = 'invoice' AND record_key = $1","params":["$testInvKey"]}""")
        }
    }
}
