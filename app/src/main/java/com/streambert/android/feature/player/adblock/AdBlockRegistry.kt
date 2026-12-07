package com.streambert.android.feature.player.adblock

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.URI

data class BlockStatsSnapshot(
    val sessionTotal: Int = 0,
    val sessionDomains: Map<String, Int> = emptyMap(),
    val allTimeTotal: Int = 0,
    val allTimeDomains: Map<String, Int> = emptyMap(),
)

class BlockStatsTracker {
    private val _stats = MutableStateFlow(BlockStatsSnapshot())
    val stats: StateFlow<BlockStatsSnapshot> = _stats.asStateFlow()

    fun recordBlocked(url: String) {
        val domain = extractNormalizedDomain(url) ?: return
        _stats.update { cur ->
            cur.copy(
                sessionTotal = cur.sessionTotal + 1,
                sessionDomains = cur.sessionDomains + (domain to (cur.sessionDomains[domain] ?: 0) + 1),
                allTimeTotal = cur.allTimeTotal + 1,
                allTimeDomains = cur.allTimeDomains + (domain to (cur.allTimeDomains[domain] ?: 0) + 1),
            )
        }
    }

    fun resetSession() {
        _stats.update { cur ->
            cur.copy(sessionTotal = 0, sessionDomains = emptyMap())
        }
    }

    private fun extractNormalizedDomain(url: String): String? {
        return runCatching {
            URI(url).host?.lowercase()?.removePrefix("www.")?.takeIf(String::isNotBlank)
        }.getOrNull()
    }
}

class AdBlockRegistry(
    rawPatterns: List<String> = DEFAULT_BLOCKED_PATTERNS,
) {
    private val exactHosts: Set<String>
    private val suffixHosts: Set<String>
    private val pathPrefixRules: List<Pair<String, String>>

    init {
        val exact = HashSet<String>(rawPatterns.size)
        val suffix = HashSet<String>(rawPatterns.size)
        val pathRules = ArrayList<Pair<String, String>>()

        for (raw in rawPatterns) {
            val withoutScheme = raw.removePrefix("*://")
                .removePrefix("https://")
                .removePrefix("http://")
            val slashIdx = withoutScheme.indexOf('/')
            val hostPattern = (if (slashIdx >= 0) withoutScheme.substring(0, slashIdx) else withoutScheme).lowercase()
            val pathPattern = if (slashIdx >= 0) withoutScheme.substring(slashIdx) else "/*"

            if (hostPattern.startsWith("*.")) {
                suffix.add(hostPattern.removePrefix("*."))
            } else if (pathPattern != "/*" && pathPattern != "/") {
                pathRules.add(hostPattern to pathPattern.removeSuffix("*"))
            } else {
                exact.add(hostPattern)
            }
        }

        exactHosts = exact
        suffixHosts = suffix
        pathPrefixRules = pathRules
    }

    fun isBlocked(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (exactHosts.contains(host)) return true

        var remaining = host
        while (true) {
            if (suffixHosts.contains(remaining)) return true
            val dotIdx = remaining.indexOf('.')
            if (dotIdx < 0) break
            remaining = remaining.substring(dotIdx + 1)
        }

        val path = uri.rawPath.orEmpty()
        for ((ruleHost, prefix) in pathPrefixRules) {
            if (host == ruleHost && path.startsWith(prefix)) {
                return true
            }
        }
        return false
    }

    companion object {
        // Daftar lengkap BLOCKED_HOSTS dari Streambert desktop (index.js baris 51-279)
        val DEFAULT_BLOCKED_PATTERNS: List<String> = listOf(
            "*://www.google-analytics.com/*",
            "*://analytics.google.com/*",
            "*://googletagmanager.com/*",
            "*://www.googletagmanager.com/*",
            "*://googletagservices.com/*",
            "*://doubleclick.net/*",
            "*://*.doubleclick.net/*",
            "*://adservice.google.com/*",
            "*://adservice.google.de/*",
            "*://pagead2.googlesyndication.com/*",
            "*://stats.g.doubleclick.net/*",
            "*://yt3.ggpht.com/ytc/*",
            "*://fonts.googleapis.com/*",
            "*://fonts.gstatic.com/*",
            "*://googleapis.com/*",
            "*://gstatic.com/*",
            "*://cdn.adx1.com/*",
            "*://intelligenceadx.com/*",
            "*://adsco.re/*",
            "*://mc.yandex.com/*",
            "*://mc.yandex.ru/*",
            "*://bvtpk.com/*",
            "*://my.rtmark.net/*",
            "*://b7510.com/*",
            "*://gt.unbrownunflat.com/*",
            "*://im.malocacomals.com/*",
            "*://users.videasy.net/*",
            "*://nf.sixmossin.com/*",
            "*://realizationnewestfangs.com/*",
            "*://acscdn.com/*",
            "*://lt.taloseempest.com/*",
            "*://pl26708123.profitableratecpm.com/*",
            "*://preferencenail.com/*",
            "*://protrafficinspector.com/*",
            "*://s10.histats.com/*",
            "*://weirdopt.com/*",
            "*://cloudflareinsights.com/*",
            "*://*.cloudflareinsights.com/*",
            "*://kettledroopingcontinuation.com/*",
            "*://wayfarerorthodox.com/*",
            "*://woxaglasuy.net/*",
            "*://adeptspiritual.com/*",
            "*://www.calculating-laugh.com/*",
            "*://amavhxdlofklxjg.xyz/*",
            "*://7jtjubf8p5kq7x3z2.u3qleufcm6vure326ktfpbj.cfd/*",
            "*://5mq.get64t9vqg8pnbex1y463o.rest/*",
            "*://usrpubtrk.com/*",
            "*://adexchangeclear.com/*",
            "*://rzjzjnavztycv.online/*",
            "*://tmstr4.cloudnestra.com/*",
            "*://tmstr4.neonhorizonworkshops.com/*",
            "*://hameltnoummos.com/*",
            "*://ancillammmm.com/*",
            "*://*.ancillammmm.com/*",
            "*://hubeamily.com/*",
            "*://*.hubeamily.com/*",
            "*://llvpn.com/*",
            "*://americanacademyofthermology.org/*",
            "*://d2pf0ys5xus6n.cloudfront.net/*",
            "*://gillyspencie.com/*",
            "*://soakysecrets.com/*",
            "*://*.soakysecrets.com/*",
            "*://mdstats.info/*",
            "*://ads-twitter.com/*",
            "*://*.ads-twitter.com/*",
            "*://connatix.com/*",
            "*://*.connatix.com/*",
            "*://imasdk.googleapis.com/*",
            "*://jwpltx.com/*",
            "*://*.jwpltx.com/*",
            "*://improving.duckduckgo.com/*",
            "*://openfpcdn.io/*",
            "*://phruk.org/*",
            "*://welcomingexpulsion.com/*",
            "*://pgo99.com/*",
            "*://todditehexarch.com/*",
            "*://*.todditehexarch.com/*",
            "*://uniolaicecaps.com/*",
            "*://*.uniolaicecaps.com/*",
            "*://alloha.tv/*",
            "*://*.alloha.tv/*",
            "*://pc.alloviewroll.com/*",
            "*://yadro.ru/*",
            "*://*.yadro.ru/*",
            "*://getaim.org/*",
            "*://*.getaim.org/*",
            "*://myangular.life/*",
            "*://*.myangular.life/*",
            "*://rstprgapipt.com/*",
            "*://*.rstprgapipt.com/*",
            "*://veselchaga.link/*",
            "*://webvisor.org/*",
            "*://*.webvisor.org/*",
            "*://datariaarpent.com/*",
            "*://*.datariaarpent.com/*",
            "*://gamesrevenue.com/*",
            "*://*.gamesrevenue.com/*",
            "*://73ed366d3137ec936bd60b1184467776.com/*",
            "*://shankedunwindy.cyou/*",
            "*://*.shankedunwindy.cyou/*",
            "*://908df012d9bb72e6d26b41054588d758.com/*",
            "*://asemquips.cfd/*",
            "*://*.asemquips.cfd/*",
            "*://epicgameshubham.com/*",
            "*://tantrajoni.cfd/*",
            "*://thatdisform.cyou/*",
            "*://vdrk.site/*",
            "*://*.vdrk.site/*",
            "*://*.adsco.re/*",
            "*://aarems.org/*",
            "*://*.aarems.org/*",
            "*://aerionvel.com/*",
            "*://*.aerionvel.com/*",
            "*://cdn4ads.com/*",
            "*://*.cdn4ads.com/*",
            "*://directyp.org/*",
            "*://*.directyp.org/*",
            "*://fakerstoterframing.qpon/*",
            "*://*.fakerstoterframing.qpon/*",
            "*://karthliunstagy.com/*",
            "*://*.karthliunstagy.com/*",
            "*://nresystems.com/*",
            "*://*.nresystems.com/*",
            "*://sainwertapr.com/*",
            "*://*.sainwertapr.com/*",
            "*://*.tantrajoni.cfd/*",
            "*://*.thatdisform.cyou/*",
            "*://pxltag.com/*",
            "*://*.pxltag.com/*",
            "*://runative-syndicate.com/*",
            "*://*.runative-syndicate.com/*",
            "*://saidairakas.com/*",
            "*://*.saidairakas.com/*",
            "*://coiffesreal.qpon/*",
            "*://*.coiffesreal.qpon/*".removeSuffix(" "),
            "*://solarcyclonesky.com/*",
            "*://*.solarcyclonesky.com/*",
            "*://bawrelcuttail.com/*",
            "*://*.bawrelcuttail.com/*",
            "*://tabaxirethnize.cyou/*",
            "*://*.tabaxirethnize.cyou/*",
            "*://thyriswh.cyou/*",
            "*://*.thyriswh.cyou/*",
            "*://ukankingwithea.com/*",
            "*://*.ukankingwithea.com/*",
            "*://uuidksinc.net/*",
            "*://*.uuidksinc.net/*",
            "*://blockadsnot.com/*",
            "*://*.blockadsnot.com/*",
            "*://canseealltheugline.org/*",
            "*://*.canseealltheugline.org/*",
            "*://eifitcannotke.org/*",
            "*://*.eifitcannotke.org/*",
            "*://embercascademaple.com/*",
            "*://*.embercascademaple.com/*",
            "*://bancadeltempoidea.org/*",
            "*://*.bancadeltempoidea.org/*",
            "*://1158060716.rsc.cdn77.org/*",
            "*://facebook.com/*",
            "*://tryedesign.com/*",
            "*://*.tryedesign.com/*",
            "*://ahacdn.me/*",
            "*://*.ahacdn.me/*",
            "*://autorepairworcester.com/*",
            "*://aelwynvel.com/*",
            "*://*.aelwynvel.com/*",
            "*://cometslourdy.cfd/*",
            "*://*.cometslourdy.cfd/*",
            "*://pusleybrand.cyou/*",
            "*://*.pusleybrand.cyou/*",
            "*://luugy.com/*",
            "*://*.luugy.com/*",
            "*://nimbusgrovelodge.com/*",
            "*://*.nimbusgrovelodge.com/*",
            "*://brushetenglandagacant.qpon/*",
            "*://*.brushetenglandagacant.qpon/*",
            "*://hyaloidsatury.com/*",
            "*://*.hyaloidsatury.com/*",
            "*://*.google-analytics.com/*",
            "*://stummelbeelbow.com/*",
            "*://*.stummelbeelbow.com/*",
            "*://mgid.com/*",
            "*://*.mgid.com/*",
            "*://deedwaifpleas.org/*",
            "*://*.deedwaifpleas.org/*",
            "*://pushaffiliate.net/*",
            "*://*.pushaffiliate.net/*",
            "*://imp-mintads.site/*",
            "*://*.imp-mintads.site/*",
            "*://oceanicdreamcove.com/*",
            "*://*.oceanicdreamcove.com/*",
            "*://xadsmart.com/*",
            "*://*.xadsmart.com/*",
            "*://srvqk3.com/*",
            "*://*.srvqk3.com/*",
            "*://1376341044.rsc.cdn77.org/*",
            "*://adright.xml-v4.ak-is2.net/*",
            "*://csp-reporting.cloudflare.com/*",
            "*://*.facebook.com/*",
            "*://cysyjucymudity.com/*",
            "*://*.cysyjucymudity.com/*",
            "*://pncloudfl.com/*",
            "*://*.pncloudfl.com/*",
            "*://cruzswim.org/*",
            "*://*.cruzswim.org/*",
            "*://darnobedienceupscale.com/*",
            "*://*.darnobedienceupscale.com/*",
            "*://derricknationtop.com/*",
            "*://*.derricknationtop.com/*",
            "*://e89d45b16370ee7e43daeaf6ce8d9547.com/*",
            "*://*.e89d45b16370ee7e43daeaf6ce8d9547.com/*",
            "*://tsyndicate.com/*",
            "*://*.tsyndicate.com/*",
            "*://rapidadexchange.com/*",
            "*://*.rapidadexchange.com/*",
            "*://cepesbritons.qpon/*",
            "*://*.cepesbritons.qpon/*",
            "*://sarplerlacunes.qpon/*",
            "*://*.sarplerlacunes.qpon/*",
            "*://usrpubtrck.com/*",
            "*://*.usrpubtrck.com/*",
            "*://ixiondartman.com/*",
            "*://*.ixiondartman.com/*",
            "*://varnishtala.cyou/*",
            "*://*.varnishtala.cyou/*",
            "*://1037973644.rsc.cdn77.org/*",
            "*://cdn.pncloudfl.com.cdn.cloudflare.net/*",
        )
    }
}
