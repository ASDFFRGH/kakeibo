package jp.local.kakeibo.gambling

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import jp.local.kakeibo.KakeiboApplication
import jp.local.kakeibo.data.GamblingRecordEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class GamblingUiState(
    val records: LedgerRecords = LedgerRecords(),
    val deletedRecords: LedgerRecords = LedgerRecords(),
)

class GamblingViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val repository = (app as KakeiboApplication).gamblingRepository

    val state =
        combine(
            repository.records.map(::LedgerRecords),
            repository.deletedRecords.map(::LedgerRecords),
        ) { records, deleted ->
            GamblingUiState(
                records = records,
                deletedRecords = deleted,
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
}
