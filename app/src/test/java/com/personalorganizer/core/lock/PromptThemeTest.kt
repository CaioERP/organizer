package com.personalorganizer.core.lock

import android.app.Dialog
import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.personalorganizer.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * Em API 26 e 27 o BiometricPrompt usa um diálogo do AppCompat (`FingerprintDialogFragment`),
 * criado com o contexto da Activity. O tema `Theme.Organizer` não herda do AppCompat, então ele
 * precisa declarar o tema de diálogo, ou o prompt quebra com "You need to use a Theme.AppCompat".
 */
@RunWith(RobolectricTestRunner::class)
class PromptThemeTest {
    private fun showAppCompatDialog() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).create().get()
        activity.setTheme(R.style.Theme_Organizer)
        val builderClass = Class.forName("androidx.appcompat.app.AlertDialog\$Builder")
        val builder = builderClass.getConstructor(Context::class.java).newInstance(activity)
        builderClass.getMethod("setTitle", CharSequence::class.java).invoke(builder, "Titulo")
        val dialog = builderClass.getMethod("create").invoke(builder) as Dialog
        dialog.show()
        assertTrue(dialog.isShowing)
    }

    @Test
    @Config(sdk = [26])
    fun appCompatDialogWorksWithOrganizerThemeOnApi26() = showAppCompatDialog()

    @Test
    @Config(sdk = [27])
    fun appCompatDialogWorksWithOrganizerThemeOnApi27() = showAppCompatDialog()
}
