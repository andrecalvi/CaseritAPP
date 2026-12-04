// app/src/main/java/bo/caserit/nativeapp/CaseritApplication.kt
package bo.caserit.nativeapp

import android.app.Application
import java.util.concurrent.Executors

class CaseritApplication : Application() {
    val worker = Executors.newSingleThreadExecutor()
    val market by lazy { ConnectedMarket(this) }
    val photos by lazy { DishPhotos(this) }
}
