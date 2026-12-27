package jp.local.kakeibo.gambling

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import jp.local.kakeibo.BuildConfig
import jp.local.kakeibo.KakeiboApplication
import jp.local.kakeibo.data.GamblingRecordEntity
import jp.local.kakeibo.data.syncFailureMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class GamblingUiState(
    val records: LedgerRecords = LedgerRecords(),
    val deletedRecords: LedgerRecords = LedgerRecords(),
    val syncing: Boolean = false,
)

class GamblingViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val repository = (app as KakeiboApplication).gamblingRepository
    private val syncing = MutableStateFlow(false)
    private val syncResults = Channel<String>(Channel.CONFLATED)
    val syncMessages = syncResults.receiveAsFlow()

    val state =
        combine(
            repository.records.map(::LedgerRecords),
            repository.deletedRecords.map(::LedgerRecords),
            syncing,
        ) { records, deleted, status ->
            GamblingUiState(
                records = records,
                deletedRecords = deleted,
                syncing = status,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GamblingUiState())

    fun save(
        current: GamblingRecordEntity?,
        date: LocalDate,
        stakeAmount: Long,
        payoutAmount: Long,
        gameType: String,
        memo: String,
    ) = viewModelScope.launch {
        repository.save(current, date, stakeAmount, payoutAmount, gameType, memo)
    }

    fun delete(record: GamblingRecordEntity) = viewModelScope.launch { repository.delete(record) }

    fun restore(record: GamblingRecordEntity) = viewModelScope.launch { repository.restore(record) }

    fun sync() =
        viewModelScope.launch {
            if (!syncing.compareAndSet(false, true)) return@launch
            val message =
                try {
                    repository.sync()
                    "ギャンブルとFXの収支を同期しました"
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    Log.e("GamblingSync", "同期に失敗しました: ${BuildConfig.API_BASE_URL}", error)
                    syncFailureMessage(error)
                } finally {
                    syncing.value = false
                }
            syncResults.send(message)
        }
}
