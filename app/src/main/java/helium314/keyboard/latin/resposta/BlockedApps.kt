// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.edit
import helium314.keyboard.latin.utils.prefs

/** Apps whose screen is never read. Banks are found by name, the user can change every choice. */
object BlockedApps {
    private const val PREF_BLOCKED = "resposta_apps_blocked"
    private const val PREF_ALLOWED = "resposta_apps_allowed"

    class App(val packageName: String, val label: String)

    private val knownPackages = setOf(
        "com.nu.production", "com.itau", "com.itau.empresas", "com.itau.iti", "com.bradesco", "com.santander.app",
        "br.com.bb.android", "br.com.gabba.Caixa", "br.gov.caixa.tem", "br.gov.caixa.fgts.trabalhador", "br.com.intermedium",
        "com.c6bank.app", "com.picpay", "com.mercadopago.wallet", "br.com.uol.ps.myaccount", "br.com.neon",
        "com.paypal.android.p2pmobile", "com.binance.dev", "com.google.android.apps.walletnfcrel",
        "com.samsung.android.spay", "com.samsung.android.spaylite", "com.samsung.android.samsungpass",
        "com.serasa.experian", "br.gov.meugovbr",
        "com.x8bit.bitwarden", "com.lastpass.lpandroid", "com.onepassword.android", "com.dashlane",
        "com.google.android.apps.authenticator2", "com.azure.authenticator", "com.authy.authy",
    )
    private val bankWords = Regex(
        "banco|bank|bradesco|ita[uú]|santander|nubank|caixa (tem|econ)|sicredi|sicoob|banrisul|picpay|pagbank|pagseguro|mercado ?pago" +
            "|recargapay|will ?bank|digio|agibank|safra|btg|xp invest|nomad|wise|paypal|binance|coinbase|carteira|wallet|\\bpay\\b|invest|corretora" +
            "|authenticator|autenticador|senhas|password",
        RegexOption.IGNORE_CASE
    )

    fun looksLikeBank(packageName: String, label: String) =
        packageName in knownPackages || bankWords.containsMatchIn(packageName) || bankWords.containsMatchIn(label)

    fun isBlocked(context: Context, packageName: String): Boolean {
        val prefs = context.prefs()
        if (packageName in prefs.getStringSet(PREF_BLOCKED, emptySet())!!) return true
        if (packageName in prefs.getStringSet(PREF_ALLOWED, emptySet())!!) return false
        return looksLikeBank(packageName, label(context, packageName))
    }

    fun setBlocked(context: Context, packageName: String, blocked: Boolean) {
        val prefs = context.prefs()
        val (add, remove) = if (blocked) PREF_BLOCKED to PREF_ALLOWED else PREF_ALLOWED to PREF_BLOCKED
        prefs.edit {
            putStringSet(add, prefs.getStringSet(add, emptySet())!! + packageName)
            putStringSet(remove, prefs.getStringSet(remove, emptySet())!! - packageName)
        }
    }

    /** slow, not for the main thread */
    fun installed(context: Context): List<App> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }.distinct()
            .filter { it != context.packageName }
            .map { App(it, label(context, it)) }.sortedBy { it.label.lowercase() }
    }

    fun label(context: Context, packageName: String): String = try {
        val manager = context.packageManager
        manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }
}
