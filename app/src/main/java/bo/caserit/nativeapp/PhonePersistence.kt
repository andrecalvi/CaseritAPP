// app/src/main/java/bo/caserit/nativeapp/PhonePersistence.kt
package bo.caserit.nativeapp

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException

class PhonePersistence(context: Context) : MarketPersistence {
    private val file = AtomicFile(File(context.filesDir, "caserit_native_v1.json"))
    override fun read(): String? = try {
        file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (e: FileNotFoundException) {
        if (file.baseFile.exists()) throw e
        null
    }
    override fun write(value: String) {
        val stream = file.startWrite()
        try {
            stream.write(value.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }
}
