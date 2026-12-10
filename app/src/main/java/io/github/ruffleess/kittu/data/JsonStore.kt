package io.github.ruffleess.kittu.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File

val storeJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

open class JsonStore<T>(
    private val fileName: String,
    private val serializer: KSerializer<T>,
    private val default: T,
    private val noBackup: Boolean = false,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flow = MutableStateFlow(default)
    private lateinit var file: File

    val state: StateFlow<T> get() = flow

    @OptIn(FlowPreview::class)
    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(if (noBackup) context.noBackupFilesDir else context.filesDir, fileName)
        flow.value = runCatching { storeJson.decodeFromString(serializer, file.readText()) }.getOrDefault(default)
        flow.drop(1).debounce(400).onEach { value ->
            val temp = File(file.parentFile, "$fileName.tmp")
            temp.writeText(storeJson.encodeToString(serializer, value))
            temp.renameTo(file)
        }.launchIn(scope)
    }

    fun update(transform: (T) -> T) = flow.update(transform)

    fun set(value: T) {
        flow.value = value
    }
}
