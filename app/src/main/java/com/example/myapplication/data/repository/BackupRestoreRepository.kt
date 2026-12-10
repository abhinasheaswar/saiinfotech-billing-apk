package com.example.myapplication.data.repository

import android.content.Context
import android.net.Uri
import com.example.myapplication.data.database.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupRestoreRepository(
    private val context: Context,
    private val database: AppDatabase
) {

    suspend fun createBackup(targetStream: OutputStream): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // Step 1: Force SQLite WAL Checkpoint so main DB file is up to date
            runCatching {
                database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
            }

            val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
            val dbWalFile = File("${dbFile.path}-wal")
            val dbShmFile = File("${dbFile.path}-shm")

            val mediaDir = File(context.filesDir, "media")

            ZipOutputStream(BufferedOutputStream(targetStream)).use { zipOut ->
                // Add DB main file
                if (dbFile.exists()) {
                    addFileToZip(zipOut, dbFile, dbFile.name)
                }
                // Add DB WAL file if exists
                if (dbWalFile.exists()) {
                    addFileToZip(zipOut, dbWalFile, dbWalFile.name)
                }
                // Add DB SHM file if exists
                if (dbShmFile.exists()) {
                    addFileToZip(zipOut, dbShmFile, dbShmFile.name)
                }
                // Add Media / Images directory files
                if (mediaDir.exists() && mediaDir.isDirectory) {
                    mediaDir.walkTopDown().forEach { file ->
                        if (file.isFile) {
                            val relativePath = "media/${file.relativeTo(mediaDir).path.replace('\\', '/')}"
                            addFileToZip(zipOut, file, relativePath)
                        }
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createBackupToUri(targetUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val outputStream = context.contentResolver.openOutputStream(targetUri)
                ?: return@withContext Result.failure(Exception("Cannot open output stream for Uri: $targetUri"))
            createBackup(outputStream)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun restoreFromUri(sourceUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: return@withContext Result.failure(Exception("Cannot open input stream for Uri: $sourceUri"))

            val tempDir = File(context.cacheDir, "backup_temp_${System.currentTimeMillis()}")
            if (tempDir.exists()) tempDir.deleteRecursively()
            tempDir.mkdirs()

            // Step 1: Unzip files to temp folder
            ZipInputStream(BufferedInputStream(inputStream)).use { zipIn ->
                var entry: ZipEntry? = zipIn.nextEntry
                val buffer = ByteArray(8192)
                while (entry != null) {
                    val file = File(tempDir, entry.name)
                    if (entry.isDirectory) {
                        file.mkdirs()
                    } else {
                        file.parentFile?.mkdirs()
                        FileOutputStream(file).use { out ->
                            var len: Int
                            while (zipIn.read(buffer).also { len = it } > 0) {
                                out.write(buffer, 0, len)
                            }
                        }
                    }
                    zipIn.closeEntry()
                    entry = zipIn.nextEntry
                }
            }

            // Step 2: Validate temp files for valid database file
            val tempDbFile = File(tempDir, AppDatabase.DATABASE_NAME)
            if (!tempDbFile.exists()) {
                tempDir.deleteRecursively()
                return@withContext Result.failure(IllegalArgumentException("Invalid backup file: database file not found in backup."))
            }

            // Step 3: Close database instance
            runCatching {
                database.close()
            }

            // Step 4: Overwrite database files
            val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
            val dbWalFile = File("${dbFile.path}-wal")
            val dbShmFile = File("${dbFile.path}-shm")

            // Delete existing DB files
            if (dbFile.exists()) dbFile.delete()
            if (dbWalFile.exists()) dbWalFile.delete()
            if (dbShmFile.exists()) dbShmFile.delete()

            // Copy restored DB main file
            tempDbFile.copyTo(dbFile, overwrite = true)

            // Copy restored DB WAL file if present
            val tempWalFile = File(tempDir, "${AppDatabase.DATABASE_NAME}-wal")
            if (tempWalFile.exists()) {
                tempWalFile.copyTo(dbWalFile, overwrite = true)
            }

            // Copy restored DB SHM file if present
            val tempShmFile = File(tempDir, "${AppDatabase.DATABASE_NAME}-shm")
            if (tempShmFile.exists()) {
                tempShmFile.copyTo(dbShmFile, overwrite = true)
            }

            // Step 5: Restore media directory files
            val tempMediaDir = File(tempDir, "media")
            val targetMediaDir = File(context.filesDir, "media")
            if (tempMediaDir.exists() && tempMediaDir.isDirectory) {
                targetMediaDir.mkdirs()
                tempMediaDir.copyRecursively(targetMediaDir, overwrite = true)
            }

            // Clean temp directory
            tempDir.deleteRecursively()

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun addFileToZip(zipOut: ZipOutputStream, file: File, entryName: String) {
        FileInputStream(file).use { fis ->
            val zipEntry = ZipEntry(entryName)
            zipOut.putNextEntry(zipEntry)
            val buffer = ByteArray(8192)
            var length: Int
            while (fis.read(buffer).also { length = it } > 0) {
                zipOut.write(buffer, 0, length)
            }
            zipOut.closeEntry()
        }
    }
}
