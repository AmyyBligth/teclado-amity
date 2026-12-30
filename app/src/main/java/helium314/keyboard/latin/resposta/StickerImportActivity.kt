// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import helium314.keyboard.latin.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Picks images from the phone, or receives them through the share menu. */
@SuppressLint("InvalidFragmentVersionForActivityResult") // no fragments are used here
class StickerImportActivity : ComponentActivity() {
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { import(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // the picker result still arrives
        when (intent.action) {
            Intent.ACTION_SEND -> import(listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)))
            Intent.ACTION_SEND_MULTIPLE ->
                import(IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty())
            else -> picker.launch(arrayOf("image/*"))
        }
    }

    private fun import(uris: List<Uri>) {
        // only content from other apps: a file:// uri could point into this app's own storage
        val safe = uris.filter { it.scheme == "content" && it.authority?.startsWith(packageName) != true }
        if (safe.isEmpty()) return finish()
        lifecycleScope.launch {
            val added = withContext(Dispatchers.IO) { safe.count { StickerStore.add(applicationContext, it) } }
            val message = if (added == safe.size) resources.getQuantityString(R.plurals.stickers_added, added, added)
                else getString(R.string.stickers_partly_added, added, safe.size)
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            finish()
        }
    }
}
