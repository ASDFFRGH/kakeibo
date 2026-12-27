package jp.local.kakeibo.navigation

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import jp.local.kakeibo.KakeiboApplication
import jp.local.kakeibo.data.syncFailureMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

// All three calendars use the same activity-scoped ViewModel, including during tab changes.
internal class LedgerSyncViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as KakeiboApplication
    private val running = MutableStateFlow(false)
    private val results = Channel<String>(Channel.CONFLATED)
    val syncing = running.asStateFlow()
    val messages = results.receiveAsFlow()

    fun syncAll() {
        if (!running.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val household = attempt { app.repository.sync() }
                val records = attempt { app.gamblingRepository.sync() }
                val message = when {
                    household != null && records != null -> "全データの${syncFailureMessage(household)}"
                    household != null -> "家計簿の${syncFailureMessage(household)}"
                    records != null -> "ギャンブル・FXの${syncFailureMessage(records)}"
                    else -> "家計簿・ギャンブル・FXを同期しました"
                }
                results.send(message)
            } finally {
                running.value = false
            }
        }
    }

    private suspend fun attempt(sync: suspend () -> Unit): Exception? =
        try {
            sync()
            null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            Log.e("KakeiboSync", "同期に失敗しました", error)
            error
        }
}
