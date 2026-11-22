package com.rishadblack.plugins.sylloo_app_native

import java.net.URI

/**
 * What the cloud window does with an address it is asked to open.
 *
 * - SHOW: the window shows it (one of the business's hosts, under an allowed path).
 * - LEAVE: it opens in the normal browser (another site, or a page of the business the window may not show; a
 *   `mailto:` / `tel:` link opens its app).
 * - ENDED: the business's sign-in page (`/member/login`, `/login`), or a redirect to a page of the business the window
 *   may not show: its session ended; the app asks for a new one-use ticket (quietly, within the base's limit) instead
 *   of showing that page or opening the browser.
 * - SIGN_OUT: the page's own Sign out (`/member/theme/logout`, `/member/logout`, `/logout`): the app signs this member
 *   out of the app too, so the sign-in page that follows never signs them in again quietly (desktop: `signOut`).
 * - BLOCK: nothing happens (`javascript:`, `file:`, `content:`, `intent:`, a page-made `data:` or `blob:` page).
 */
enum class WindowDecision { SHOW, LEAVE, ENDED, SIGN_OUT, BLOCK }

/**
 * The cloud window's filter (pure, JVM-tested). It is the Kotlin twin of the shared base's
 * `Rishadblack\SyllooAppBase\Window\WindowRules::mayShow()`: the same rule, checked on the phone before every
 * top-frame navigation; both are tested against the same cases (`tests/Fixtures/window-cases.json`).
 */
object WindowFilter {
    private val OUTSIDE_SCHEMES = setOf("mailto", "tel", "sms", "geo")

    /** The business's sign-in pages (the same list as the desktop app's `SIGN_IN_PATHS`). */
    val SIGN_IN_PATHS = listOf("/member/login", "/login")

    /** The business's sign-out addresses (the same list as the desktop app's `SIGN_OUT_PATHS`). */
    val SIGN_OUT_PATHS = listOf("/member/theme/logout", "/member/logout", "/logout")

    fun decide(url: String?, hosts: List<String>, paths: List<String>, allowHttp: Boolean, isRedirect: Boolean, officePort: Int = 0): WindowDecision {
        val uri = parse(url) ?: return WindowDecision.BLOCK
        val scheme = uri.scheme?.lowercase() ?: return WindowDecision.BLOCK

        if (scheme in OUTSIDE_SCHEMES) return WindowDecision.LEAVE
        if (scheme != "https" && scheme != "http") return WindowDecision.BLOCK

        val host = uri.host?.lowercase()
        val businessHost = host != null && host in hosts.filter { it.isNotEmpty() }.map { it.lowercase() }

        if (businessHost && uri.rawUserInfo == null) {
            val path = "/" + (uri.rawPath ?: "/").trimStart('/')
            if (SIGN_OUT_PATHS.any { under(path, it) }) return WindowDecision.SIGN_OUT
            if (SIGN_IN_PATHS.any { under(path, it) }) return WindowDecision.ENDED
        }

        if (mayShow(url, hosts, paths, allowHttp, officePort)) return WindowDecision.SHOW

        return if (businessHost && isRedirect) WindowDecision.ENDED else WindowDecision.LEAVE
    }

    /** How long after the page's own Sign out was sent its answer still counts as that sign-out. */
    const val SIGN_OUT_ANSWER_MS = 15_000L

    /**
     * What a navigation means right after the page's own Sign out was sent (`msSinceSignOut`, null when none was).
     * Android shows the window the Sign out POST only once the business answered it (a redirect to its sign-in page; on
     * Practice the Live sign-in address), so that answer is the sign-out: SIGN_OUT, never ENDED (a quiet new ticket
     * would sign the member in again) or LEAVE (the browser). A page the window shows stays SHOW.
     */
    fun afterSignOut(decision: WindowDecision, msSinceSignOut: Long?): WindowDecision {
        if (msSinceSignOut == null || msSinceSignOut < 0 || msSinceSignOut > SIGN_OUT_ANSWER_MS) return decision

        return if (decision == WindowDecision.ENDED || decision == WindowDecision.LEAVE) WindowDecision.SIGN_OUT else decision
    }

    /**
     * WindowRules::mayShow(): https (http only outside production), no user in the address, one of the hosts, no port
     * but the office's own (`officePort`, 0 for none; the scheme's own port counts as none, audit S1), a path under one
     * of the allowed paths, no `..` step.
     */
    fun mayShow(url: String?, hosts: List<String>, paths: List<String>, allowHttp: Boolean, officePort: Int = 0): Boolean {
        val uri = parse(url) ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false

        if (!(scheme == "https" || (scheme == "http" && allowHttp))) return false
        if (uri.rawUserInfo != null) return false

        val host = uri.host?.lowercase() ?: return false
        if (host !in hosts.filter { it.isNotEmpty() }.map { it.lowercase() }) return false
        if (!portAllowed(uri, officePort)) return false

        val path = "/" + (uri.rawPath ?: "/").trimStart('/')
        if (path.contains("/../") || path.endsWith("/..")) return false

        for (allowed in paths) {
            val normal = "/" + allowed.trim('/')
            if (path == normal || path.startsWith(normal.trimEnd('/') + "/")) return true
        }

        return false
    }

    /** WindowRules::isAllowedPort(): no port, the scheme's own port, or the office's own port. */
    fun portAllowed(uri: URI, officePort: Int): Boolean {
        val port = explicitPort(uri.scheme, uri.port) ?: return true
        return officePort > 0 && port == officePort
    }

    private fun explicitPort(scheme: String?, port: Int): Int? {
        if (port < 0) return null
        val default = when (scheme?.lowercase()) {
            "https" -> 443
            "http" -> 80
            else -> null
        }
        return if (port == default) null else port
    }

    /**
     * Whether a download's request to [hop] may carry the window's cookies, which belong to [page]: only the same scheme,
     * host and port (audit S5: a redirect to file storage on another host must not get the session).
     */
    fun cookieFor(page: String, hop: String): Boolean {
        val from = parse(page) ?: return false
        val to = parse(hop) ?: return false
        val host = from.host ?: return false
        return from.scheme.equals(to.scheme, ignoreCase = true) && host.equals(to.host, ignoreCase = true) && portOf(from) == portOf(to)
    }

    /** Where a redirect leads (a relative `Location` against [from]); null unless https, or http after http. */
    fun redirectTarget(from: String, location: String): String? {
        val base = parse(from) ?: return null
        val next = try {
            base.resolve(location.trim())
        } catch (e: Exception) {
            return null
        }
        val scheme = next.scheme?.lowercase() ?: return null
        if (scheme != "https" && !(scheme == "http" && base.scheme.equals("http", ignoreCase = true))) return null
        if (next.host == null || next.rawUserInfo != null) return null
        return next.toString()
    }

    /** Renderers lost at [lostAt] (elapsed ms): a new web view only while fewer than 3 were lost in the last minute. */
    fun mayRecover(lostAt: List<Long>, now: Long): Boolean = lostAt.count { now - it < 60_000L } < 3

    private fun portOf(uri: URI): Int = if (uri.port >= 0) uri.port else if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80

    /** `/member/login` matches `/member/login` and `/member/login/…`, never `/member/loginx`. */
    private fun under(path: String, prefix: String): Boolean {
        val normal = "/" + prefix.trim('/')
        return path.trimEnd('/') == normal || path.startsWith("$normal/")
    }

    /**
     * A left address that the phone's own app handles (app-plan §8.1): `tel:`, `mailto:`, `sms:`, `geo:` and WhatsApp's
     * `https://wa.me/…` / `https://api.whatsapp.com/send…` open with Android's own chooser (the dialler, mail, messages,
     * maps, WhatsApp) instead of a browser tab. Everything else that leaves goes to the normal browser.
     */
    fun opensPhoneApp(url: String?): Boolean {
        val uri = parse(url) ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false

        if (scheme in OUTSIDE_SCHEMES) return true
        if (scheme != "https") return false

        val host = uri.host?.lowercase() ?: return false

        return host == "wa.me" || host == "api.whatsapp.com"
    }

    /** The origins (`https://host`) the window's page scripts and messages are limited to. */
    fun origins(hosts: List<String>, allowHttp: Boolean, officePort: Int = 0): Set<String> =
        hosts.filter { it.isNotEmpty() }.flatMap { host ->
            val name = host.lowercase() + if (officePort > 0) ":$officePort" else ""
            if (allowHttp) listOf("https://$name", "http://$name") else listOf("https://$name")
        }.toSet()

    /**
     * Characters browsers and PHP's parse_url() take in a path, query or fragment but java.net.URI refuses (audit B6:
     * such links did nothing). They are escaped there only; never in the host part, and never `\`, which a browser
     * reads as `/` (it would move the host).
     */
    private const val LOOSE = "|{}^`"

    private fun parse(url: String?): URI? {
        if (url.isNullOrBlank() || url.any { it.isWhitespace() }) return null
        return try {
            URI(escapeLoose(url)).takeIf { it.scheme != null }
        } catch (e: Exception) {
            null
        }
    }

    fun escapeLoose(url: String): String {
        val start = url.indexOf("://").let { if (it < 0) 0 else it + 3 }
        val rest = url.indexOfAny(charArrayOf('/', '?', '#'), start).let { if (it < 0) url.length else it }
        if (url.substring(rest).none { it in LOOSE }) return url
        val tail = StringBuilder()
        for (c in url.substring(rest)) {
            if (c in LOOSE) tail.append('%').append("%02X".format(c.code)) else tail.append(c)
        }
        return url.substring(0, rest) + tail
    }
}
