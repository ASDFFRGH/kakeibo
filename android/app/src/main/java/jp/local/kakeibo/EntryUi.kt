package jp.local.kakeibo

import kotlinx.coroutines.CancellationException
import java.util.Locale

internal fun Number.yen() = "%,d円".format(Locale.JAPAN, this)

internal suspend fun saveError(
    failureMessage: String = "保存できませんでした。もう一度お試しください",
    write: suspend () -> Unit,
): String? = try {
    write()
    null
} catch (error: CancellationException) {
    throw error
} catch (error: IllegalArgumentException) {
    error.message ?: "入力内容を確認してください"
} catch (error: Exception) {
    failureMessage
}
