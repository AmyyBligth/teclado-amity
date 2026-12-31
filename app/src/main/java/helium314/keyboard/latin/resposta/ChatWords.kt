// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import java.util.Locale

/** What people write on purpose in chats, though no dictionary has it. */
object ChatWords {
    private val PORTUGUESE = (
        "vc vcs vcê cê ce cês ces tb tbm tmb tbem blz pq pqp oq oqe oqq qq qm qdo qnd qndo qnt qto cmg ctg cntg msm msma mds mddc " +
        "sla slk slc sdd sdds tlgd tlgdo tmj vlw flw fds fdp pfv pfvr pf pls plmds bjo bjos bj bjs abs abç abçs add att aff affs afs " +
        "mt mto mta mts mtos mtas nd ngm ngn dps dpois hj amh amnh agr agora hrs hr min pc cel zap insta face dm pv gp grp " +
        "kd cadê cade eh neh né ta tá to tô tava tavam tao tamo tamos bora vamo vamos bó pra pro pras pros num numa nuns dum duma " +
        "obg obgd obgda dnd dnv dnovo tdo td tds tda tdas gnt gntt mlk mlks mano mn mna mina bb bbs nn ss sss sim s n nao ñ naum " +
        "crl krl cvs cv ft fts vdd vdds verdd seila rlx rolê role rolezin perai pera peraí xau tchau oii oiii oie eai eae iae opa ue ué uai hm hmm hmmm ata aham uhum " +
        "bot link login site app apps bug bugs post posts story stories reels live print prints feed ok okay lol wtf omg btw"
        ).split(" ").toSet()

    private val LAUGH = Regex("k{2,}|(rs){1,}r?|(ha|ah|he|eh|hue|hua|ua){2,}h?|a*(ha)+h?")
    private val STRETCHED = Regex("""(\p{L})\1\1""")

    /** Whether the word must stay as typed. Missing accents are still added, see Suggest. */
    fun keep(typed: String, suggestion: String, locale: Locale): Boolean {
        if (locale.language != "pt") return false
        val word = typed.lowercase(locale)
        if (word in PORTUGUESE || LAUGH.matches(word) || STRETCHED.containsMatchIn(word)) return true
        // "aff" to "AFF"
        return suggestion.length > 1 && typed.equals(suggestion, true) && suggestion == suggestion.uppercase(locale) && typed != suggestion
    }
}
