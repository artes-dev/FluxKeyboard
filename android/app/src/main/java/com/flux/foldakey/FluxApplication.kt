package com.flux.foldakey

import android.app.Application
import com.flux.foldakey.data.ClipboardHistoryStore
import com.flux.foldakey.data.SetupRepository
import com.flux.foldakey.prediction.PredictiveTypingEngine
import com.flux.foldakey.script.ActionExecutor
import com.flux.foldakey.script.FluxScriptEngine
import com.flux.foldakey.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class FluxApplication : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var repository: SetupRepository
        private set
    lateinit var clipboardStore: ClipboardHistoryStore
        private set
    lateinit var predictiveEngine: PredictiveTypingEngine
        private set
    lateinit var scriptEngine: FluxScriptEngine
        private set
    lateinit var actionExecutor: ActionExecutor
        private set
    lateinit var syncManager: SyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        repository = SetupRepository(this)
        clipboardStore = ClipboardHistoryStore(this)
        predictiveEngine = PredictiveTypingEngine()
        scriptEngine = FluxScriptEngine()
        actionExecutor = ActionExecutor(this, scriptEngine)
        syncManager = SyncManager(this, repository)

        // Load bundled local dictionary asynchronously so startup is instant
        appScope.launch(Dispatchers.IO) {
            runCatching {
                resources.openRawResource(R.raw.english_dictionary).bufferedReader().useLines { lines ->
                    predictiveEngine.loadDictionaryLines(lines)
                }
            }
            predictiveEngine.syncPersonalDictionary(repository.personalDictionary.value)
        }

        // Keep predictive engine synced with personal dictionary changes
        appScope.launch {
            repository.personalDictionary.collectLatest { dict ->
                predictiveEngine.syncPersonalDictionary(dict)
            }
        }
    }
}
