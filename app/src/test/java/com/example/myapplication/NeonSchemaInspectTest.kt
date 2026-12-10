package com.example.myapplication

import com.example.myapplication.data.remote.NeonPostgresClient
import com.example.myapplication.data.remote.NeonServerConfig
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class NeonSchemaInspectTest {
    @Test
    fun testNeonConnectionReadsLiveDatabaseStats() = runTest {
        val client = NeonPostgresClient()
        val result = client.testConnection(NeonServerConfig.DEFAULT_DATABASE_URL)
        assertTrue(
            "Expected Neon connection to succeed, got: ${result.exceptionOrNull()?.message}",
            result.isSuccess
        )
        val stats = result.getOrThrow()
        assertTrue("Expected neondb database, got ${stats.databaseName}", stats.databaseName == "neondb")
    }
}
