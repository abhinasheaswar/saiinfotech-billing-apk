package com.example.myapplication.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.database.AppDatabase
import com.example.myapplication.data.entity.CompanySettings
import com.example.myapplication.data.remote.CloudSyncState
import com.example.myapplication.data.remote.NeonServerConfig
import com.example.myapplication.data.repository.BackupRestoreRepository
import com.example.myapplication.data.repository.BillingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

class SettingsViewModel(
    private val repository: BillingRepository
) : ViewModel() {

    val companySettings: StateFlow<CompanySettings?> = repository.getSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val neonServerConfig: StateFlow<NeonServerConfig> = repository.neonServerConfig
    val cloudSyncState: StateFlow<CloudSyncState> = repository.cloudSyncState

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    fun saveNeonServerConfig(enabled: Boolean, databaseUrl: String, apiKey: String) {
        repository.updateNeonServerConfig(enabled, databaseUrl, apiKey)
        _userMessage.value = if (enabled) {
            "Neon database server saved!"
        } else {
            "Cloud sync disabled."
        }
    }

    fun testNeonConnection(databaseUrl: String) {
        viewModelScope.launch {
            val result = repository.testNeonConnection(databaseUrl)
            _userMessage.value = result.fold(
                onSuccess = { stats ->
                    "Connected to ${stats.databaseName}! Products: ${stats.productsCount}, Stock: ${stats.inventoryCount}, Customers: ${stats.customersCount}, Bills: ${stats.invoicesCount}"
                },
                onFailure = { err ->
                    "Connection failed: ${err.localizedMessage}"
                }
            )
        }
    }

    fun syncWithNeonNow(enabled: Boolean, databaseUrl: String, apiKey: String) {
        viewModelScope.launch {
            repository.updateNeonServerConfig(enabled, databaseUrl, apiKey)
            val result = repository.syncWithNeon()
            _userMessage.value = result.fold(
                onSuccess = { it },
                onFailure = { "Sync failed: ${it.localizedMessage}" }
            )
        }
    }

    fun saveSettings(settings: CompanySettings, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (settings.businessName.isBlank()) {
                    _userMessage.value = "Business name cannot be empty."
                    return@launch
                }
                repository.updateSettings(settings.copy(id = 1L))
                _userMessage.value = "Settings saved successfully!"
                onComplete()
            } catch (e: Exception) {
                _userMessage.value = "Error saving settings: ${e.localizedMessage}"
            }
        }
    }

    fun saveLogoFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    val appContext = context.applicationContext
                    val inputStream = appContext.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Unable to read selected image.")
                    val originalBitmap = inputStream.use { BitmapFactory.decodeStream(it) }
                        ?: throw IllegalStateException("Selected file is not a valid image.")

                    val maxDim = 512
                    val maxSide = max(originalBitmap.width, originalBitmap.height)
                    val finalBitmap = if (maxSide > maxDim) {
                        val scale = maxDim.toFloat() / maxSide.toFloat()
                        val targetW = (originalBitmap.width * scale).roundToInt().coerceAtLeast(1)
                        val targetH = (originalBitmap.height * scale).roundToInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(originalBitmap, targetW, targetH, true).also {
                            if (it !== originalBitmap) originalBitmap.recycle()
                        }
                    } else {
                        originalBitmap
                    }

                    val mediaDir = File(appContext.filesDir, "media").apply { mkdirs() }
                    // Remove any old logo files
                    mediaDir.listFiles { file -> file.name.startsWith("company_logo_") }?.forEach { it.delete() }

                    val logoFile = File(mediaDir, "company_logo_${System.currentTimeMillis()}.png")
                    FileOutputStream(logoFile).use { out ->
                        finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    finalBitmap.recycle()
                    logoFile.absolutePath
                }

                val current = repository.getSettingsSync() ?: CompanySettings()
                repository.updateSettings(current.copy(id = 1L, logoPath = savedPath))
                _userMessage.value = "Logo updated for Bills & Quotations!"
            } catch (e: Exception) {
                _userMessage.value = "Failed to save logo: ${e.localizedMessage}"
            }
        }
    }

    fun removeLogo() {
        viewModelScope.launch {
            try {
                val current = repository.getSettingsSync() ?: CompanySettings()
                withContext(Dispatchers.IO) {
                    current.logoPath?.let { path ->
                        val file = File(path)
                        if (file.exists()) file.delete()
                    }
                }
                repository.updateSettings(current.copy(id = 1L, logoPath = null))
                _userMessage.value = "Logo removed."
            } catch (e: Exception) {
                _userMessage.value = "Failed to remove logo: ${e.localizedMessage}"
            }
        }
    }

    fun saveUpiQrFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    val appContext = context.applicationContext
                    val inputStream = appContext.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Unable to read selected QR image.")
                    val originalBitmap = inputStream.use { BitmapFactory.decodeStream(it) }
                        ?: throw IllegalStateException("Selected file is not a valid image.")

                    val maxDim = 512
                    val maxSide = max(originalBitmap.width, originalBitmap.height)
                    val finalBitmap = if (maxSide > maxDim) {
                        val scale = maxDim.toFloat() / maxSide.toFloat()
                        val targetW = (originalBitmap.width * scale).roundToInt().coerceAtLeast(1)
                        val targetH = (originalBitmap.height * scale).roundToInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(originalBitmap, targetW, targetH, true).also {
                            if (it !== originalBitmap) originalBitmap.recycle()
                        }
                    } else {
                        originalBitmap
                    }

                    val mediaDir = File(appContext.filesDir, "media").apply { mkdirs() }
                    mediaDir.listFiles { file -> file.name.startsWith("upi_qr_") }?.forEach { it.delete() }

                    val qrFile = File(mediaDir, "upi_qr_${System.currentTimeMillis()}.png")
                    FileOutputStream(qrFile).use { out ->
                        finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    finalBitmap.recycle()
                    qrFile.absolutePath
                }

                val current = repository.getSettingsSync() ?: CompanySettings()
                repository.updateSettings(
                    current.copy(
                        id = 1L,
                        upiEnabled = true,
                        upiQrPath = savedPath
                    )
                )
                _userMessage.value = "UPI QR code image saved for Bills!"
            } catch (e: Exception) {
                _userMessage.value = "Failed to save UPI QR image: ${e.localizedMessage}"
            }
        }
    }

    fun removeUpiQr() {
        viewModelScope.launch {
            try {
                val current = repository.getSettingsSync() ?: CompanySettings()
                withContext(Dispatchers.IO) {
                    current.upiQrPath?.let { path ->
                        val file = File(path)
                        if (file.exists()) file.delete()
                    }
                }
                repository.updateSettings(current.copy(id = 1L, upiQrPath = null))
                _userMessage.value = "UPI QR code image removed."
            } catch (e: Exception) {
                _userMessage.value = "Failed to remove UPI QR image: ${e.localizedMessage}"
            }
        }
    }

    fun exportBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            val backupRepo = BackupRestoreRepository(
                context.applicationContext,
                AppDatabase.getDatabase(context.applicationContext)
            )
            val result = backupRepo.createBackupToUri(uri)
            _userMessage.value = if (result.isSuccess) {
                "Backup saved successfully!"
            } else {
                "Backup failed: ${result.exceptionOrNull()?.localizedMessage}"
            }
        }
    }

    fun restoreBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            val backupRepo = BackupRestoreRepository(
                context.applicationContext,
                AppDatabase.getDatabase(context.applicationContext)
            )
            val result = backupRepo.restoreFromUri(uri)
            _userMessage.value = if (result.isSuccess) {
                "Backup restored! Please restart the app to reload all data."
            } else {
                "Restore failed: ${result.exceptionOrNull()?.localizedMessage}"
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }
}
