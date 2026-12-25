package app.expenses

import android.app.Activity
import android.os.Bundle

/** A stand-in UPI app for UiS185UpiPayTest (test APK only): records how it was opened and closes, as if the person paid and came back. */
class StubUpiActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lastIntent = intent
        opened++
        finish()
    }

    companion object {
        @Volatile var lastIntent: android.content.Intent? = null
        @Volatile var opened = 0
    }
}
