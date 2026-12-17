package app.linkwash

import android.net.Uri
import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL

/** Toggle these (wire to SharedPreferences/a settings screen if you like). */
data class Options(
    val followShortLinks: Boolean = true,   // resolve bit.ly/amzn.to etc. (one cookie-less request each)
    val privacyFrontends: Boolean = false,  // x.com -> fxtwitter.com, reddit -> old.reddit.com ...
    val dropFragment: Boolean = true,       // remove #fragments (some carry tracking)
    val stripWww: Boolean = false,
    val sortParams: Boolean = true,
)
data class Cleaned(val text: String, val removed: Int)

object LinkCleaner {
    private val urlRe = Regex("""https?://[^\s<>"']+""")

    // 1) Globally known tracker params
    private val badExact = setOf(
        "fbclid","gclid","gclsrc","dclid","gbraid","wbraid","msclkid","twclid","ttclid","li_fat_id","yclid","igshid","igsh",
        "si","feature","pp","ref","ref_src","ref_url","referrer","source","_ga","_gl","mc_cid","mc_eid","_hsenc","_hsmi",
        "hsctatracking","vero_id","s_cid","cmpid","cid","spm","scm","share_id","share_source","sharer_id","trk","trkcampaign",
        "tag","ascsubtag","linkcode","linkid","creative","creativeasin","camp","smid","psc","pd_rd_i","pd_rd_r","pd_rd_w",
        "pd_rd_wg","pf_rd_i","pf_rd_m","pf_rd_p","pf_rd_r","pf_rd_s","pf_rd_t","qid","sr","keywords","crid","sprefix",
        "campaignid","adgroupid","aff","aff_id","affid","affiliate","aff_sub","clickid","click_id","subid","sub_id","irclickid",
        "ranmid","raneaid","ransiteid","epik","fb_action_ids","fb_source","mibextid","xmt","slof","context","nd","utm",
    )
    // 2) Prefix families
    private val badPrefix = listOf("utm_","mkt_","mtm_","pk_","hsa_","oly_","itm_","cm_","_bta","ga_","matomo_","stm_","wt_","at_","ns_","vero_")
    // 3) Heuristic names (catches unknown trackers)
    private val badName = Regex("""(?i)^(track(ing)?.*|.*_?click_?id|aff(iliate)?.*|partner.*|campaign.*|sub_?id\d*|ad_?(id|set|group).*|pk_.*|.*_source|.*_medium)$""")

    // Per-host: params to KEEP (everything else is dropped). Empty set = drop all.
    private val keepByHost: Map<String, Set<String>> = mapOf(
        "youtube.com" to setOf("v","t","list","index","start"), "youtu.be" to setOf("t","list"),
        "instagram.com" to emptySet<String>(), "tiktok.com" to emptySet<String>(), "twitter.com" to emptySet<String>(), "x.com" to emptySet<String>(),
        "reddit.com" to emptySet<String>(), "spotify.com" to emptySet<String>(), "linkedin.com" to emptySet<String>(), "pinterest.com" to emptySet<String>(),
        "facebook.com" to setOf("id","v","story_fbid","fbid","set","p","comment_id"), "twitch.tv" to setOf("t","video"),
        "google.com" to setOf("q","tbm","hl","id","cid","place_id"), "bing.com" to setOf("q"), "medium.com" to emptySet<String>(),
        "amazon.com" to emptySet<String>(), "flipkart.com" to setOf("pid","lid","marketplace"), "aliexpress.com" to emptySet<String>(),
        "ebay.com" to emptySet<String>(), "wikipedia.org" to setOf("title","oldid","diff","curid"),
    )
    // 4) Redirect wrappers: host/path substring -> param holding the real URL
    private val redirectRules: List<Pair<String, Pair<String, List<String>>>> = listOf(
        "google." to ("/url" to listOf("q","url")), "facebook.com" to ("/l.php" to listOf("u")),
        "l.instagram.com" to ("" to listOf("u")), "youtube.com" to ("/redirect" to listOf("q")),
        "reddit.com" to ("/out" to listOf("url")), "steamcommunity.com" to ("/linkfilter" to listOf("u","url")),
        "duckduckgo.com" to ("/l" to listOf("uddg")), "vk.com" to ("/away.php" to listOf("to")),
        "slack-redir.net" to ("" to listOf("url")), "t.umblr.com" to ("" to listOf("z")),
        "href.li" to ("" to emptyList<String>()), "disq.us" to ("/url" to listOf("url")),
    )
    private val shorteners = setOf("bit.ly","t.co","tinyurl.com","goo.gl","lnkd.in","fb.me","is.gd","ow.ly","buff.ly",
        "amzn.to","amzn.eu","a.co","youtu.be.short","rb.gy","cutt.ly","shorturl.at","t.ly","dlvr.it","trib.al","spoti.link")
    private val frontends = mapOf("x.com" to "fxtwitter.com", "twitter.com" to "fxtwitter.com", "reddit.com" to "old.reddit.com")

    fun cleanText(text: String, o: Options): Cleaned {
        var removed = 0
        val out = urlRe.replace(text) { m ->
            val tail = m.value.takeLastWhile { it in ".,);" }
            val (u, n) = cleanUrl(m.value.dropLast(tail.length), o)
            removed += n; u + tail
        }
        return Cleaned(out, removed)
    }

    fun cleanUrl(input: String, o: Options): Pair<String, Int> {
        var removed = 0
        var url = input
        repeat(6) { // peel wrappers / shorteners / AMP repeatedly
            val before = url
            url = unwrapRedirect(url) ?: url
            url = deAmp(url)
            if (o.followShortLinks) url = resolveShort(url)
            if (url == before) return@repeat
        }
        val u = Uri.parse(url)
        var host = (u.host ?: return input to 0).lowercase()
        if (host.startsWith("m.") || host.startsWith("mobile.")) host = host.substringAfter('.') // mobile sites
        if (o.stripWww) host = host.removePrefix("www.")
        var path = u.encodedPath ?: ""

        // Amazon: canonical /dp/ASIN, nothing else (kills ref=, tag=, slugs)
        if (host.contains("amazon.")) {
            Regex("""/(?:dp|gp/product|gp/aw/d|exec/obidos/asin)/([A-Z0-9]{10})""").find(path)?.let {
                path = "/dp/${it.groupValues[1]}"; removed += u.queryParameterNames.size
                return "https://$host$path" to removed
            }
            path = path.replace(Regex("""/ref=[^/]*"""), "")
        }
        // Path-embedded trackers like /ref=xyz or ;jsessionid=
        path = path.replace(Regex(""";jsessionid=[^/?]*""", RegexOption.IGNORE_CASE), "")

        val keep = keepByHost.entries.firstOrNull { host == it.key || host.endsWith("." + it.key) }?.value
        val kept = mutableListOf<Pair<String, String>>()
        for (name in u.queryParameterNames) for (v in u.getQueryParameters(name)) {
            val k = name.lowercase()
            val drop = if (keep != null) k !in keep else
                k in badExact || badPrefix.any { k.startsWith(it) } || badName.matches(k)
            if (drop) removed++ else kept += name to v
        }
        if (o.sortParams) kept.sortBy { it.first }
        if (o.privacyFrontends) frontends.entries.firstOrNull { host == it.key || host.endsWith("." + it.key) }?.let { host = it.value }

        val b = StringBuilder("https://").append(host)
        if (u.port != -1) b.append(':').append(u.port)
        b.append(path)
        if (kept.isNotEmpty()) b.append('?').append(kept.joinToString("&") { "${Uri.encode(it.first)}=${Uri.encode(it.second)}" })
        val frag = u.encodedFragment
        if (!o.dropFragment && frag != null && !frag.contains("=")) b.append('#').append(frag)
        else if (frag != null) removed++
        return b.toString() to removed
    }

    private fun unwrapRedirect(url: String): String? {
        val u = Uri.parse(url); val host = u.host?.lowercase() ?: return null; val path = u.path ?: ""
        // Bing ck/a: u=a1<base64url of real URL>
        if (host.endsWith("bing.com") && path.startsWith("/ck/a")) {
            u.getQueryParameter("u")?.removePrefix("a1")?.let {
                runCatching { String(Base64.decode(it, Base64.URL_SAFE or Base64.NO_PADDING)) }.getOrNull()?.takeIf { s -> s.startsWith("http") }?.let { s -> return s }
            }
        }
        for ((h, rule) in redirectRules) if (host.contains(h) && path.startsWith(rule.first))
            for (p in rule.second) u.getQueryParameter(p)?.takeIf { it.startsWith("http") }?.let { return it }
        return null
    }

    private fun deAmp(url: String): String {
        var s = url
        s = Regex("""^https?://(?:www\.)?google\.[a-z.]+/amp/s/""").replace(s, "https://")
        s = s.replace(Regex("""^(https?://)amp\."""), "$1").replace(Regex("""/amp/?(?=$|[?#])"""), "")
        return s.replace(Regex("""([?&])amp(=1|=true)?(&|$)""")) { if (it.groupValues[3] == "&") it.groupValues[1] else "" }
    }

    /** Follow redirects manually (no cookies, no referrer, generic UA, HEAD only) to expose the real target. */
    private fun resolveShort(start: String): String {
        var cur = start
        repeat(5) {
            val host = Uri.parse(cur).host?.lowercase() ?: return cur
            if (host !in shorteners) return cur
            val c = (URL(cur).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; requestMethod = "HEAD"; connectTimeout = 4000; readTimeout = 4000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            }
            val loc = try { c.getHeaderField("Location") } catch (e: Exception) { null } finally { c.disconnect() }
            if (loc == null) return cur
            cur = if (loc.startsWith("http")) loc else URL(URL(cur), loc).toString()
        }
        return cur
    }
}
