package jp.local.kakeibo

import jp.local.kakeibo.update.AppUpdateController

class KakeiboApplication : android.app.Application() {
    private val dataContainer by lazy { jp.local.kakeibo.data.KakeiboDataContainer(this) }

    val repository by lazy { dataContainer.repository }
    internal val fixedCosts by lazy { dataContainer.fixedCosts }
    internal val budgets by lazy { dataContainer.budgets }
    val gamblingRepository by lazy { dataContainer.gamblingRepository }
    internal val appUpdateController by lazy { AppUpdateController(this) }
}
