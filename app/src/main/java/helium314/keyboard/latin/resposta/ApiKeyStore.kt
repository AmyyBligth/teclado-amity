// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context

/** The user's API key. It has its own encrypted file so that it is not part of the settings backup. */
object ApiKeyStore {
    private val file = EncryptedFile("chave_ia", "resposta_api_key")

    fun hasKey(context: Context) = file.exists(context)

    /** @return whether the key was stored */
    fun save(context: Context, apiKey: String) = file.save(context, apiKey.trim())

    fun read(context: Context): String? = file.read(context)

    fun delete(context: Context) = file.delete(context)
}
