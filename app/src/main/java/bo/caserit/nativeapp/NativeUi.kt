// app/src/main/java/bo/caserit/nativeapp/NativeUi.kt
package bo.caserit.nativeapp

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

open class NativeUi : Activity() {
    fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    open fun canInteract() = true

    fun root(): LinearLayout = column().apply {
        setBackgroundColor(Palette.canvas)
        setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
    }

    fun scroll(parent: LinearLayout): LinearLayout {
        val content = column().apply { setPadding(dp(18), dp(10), dp(18), dp(24)) }
        parent.addView(ScrollView(this).apply {
            isFillViewport = true; isVerticalScrollBarEnabled = false; clipToPadding = false
            addView(content)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        return content
    }

    fun dialogForm(): LinearLayout = column().apply { setPadding(dp(22), dp(6), dp(22), dp(6)) }

    fun dialog(title: String, content: LinearLayout, confirm: String, negative: String = "Cancelar",
               neutral: String = "", onConfirm: (AlertDialog) -> Unit, onNeutral: (AlertDialog) -> Unit = {}): AlertDialog {
        val builder = AlertDialog.Builder(this).setTitle(title)
            .setView(ScrollView(this).apply { addView(content) })
            .setNegativeButton(negative, null).setPositiveButton(confirm, null)
        if (neutral.isNotEmpty()) builder.setNeutralButton(neutral, null)
        val created = builder.create()
        created.setOnShowListener {
            created.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { onConfirm(created) }
            if (neutral.isNotEmpty()) created.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { onNeutral(created) }
        }
        created.show()
        return created
    }

    fun options(title: String, values: Array<String>, onPick: (String) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(values) { _, index -> onPick(values[index]) }.show()
    }

    fun confirm(message: String, confirm: String, action: () -> Unit) {
        AlertDialog.Builder(this).setMessage(message).setNegativeButton("Volver", null)
            .setPositiveButton(confirm) { _, _ -> action() }.show()
    }

    fun openLink(uri: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
        catch (_: ActivityNotFoundException) { toast("No hay una aplicación disponible para abrir este enlace.") }
    }

    fun toast(message: String) { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }

    fun showError(message: String) {
        AlertDialog.Builder(this).setTitle("Revisa estos datos").setMessage(message)
            .setPositiveButton("Entendido", null).show()
    }
}
