package com.callagent.gateway.sip

import java.security.MessageDigest

/**
 * SIP Digest Authentication (RFC 2617).
 * Ported from the Python SIP implementation.
 */
object SipAuth {

    /** Parse WWW-Authenticate header parameters */
    fun parseChallenge(msg: SipMessage): AuthParams? {
        val authHeader = msg.header("www-authenticate") ?: msg.header("proxy-authenticate")
            ?: return null

        if (!authHeader.trimStart().lowercase().startsWith("digest")) return null

        val digestIdx = authHeader.lowercase().indexOf("digest")
        if (digestIdx < 0) return null
        val params = parseParams(authHeader.substring(digestIdx + 6))

        val realm = params["realm"] ?: return null
        val nonce = params["nonce"] ?: return null
        return AuthParams(realm, nonce, params["opaque"], params["qop"], params["algorithm"])
    }

    /** Split `key=value, key="quoted, value"` into a map.  A comma inside a
     *  quoted string (a nonce, a qop list) belongs to the value, so this walks
     *  the text instead of splitting on commas.  Keys are lower-cased. */
    internal fun parseParams(text: String): Map<String, String> {
        val out = mutableMapOf<String, String>()
        var i = 0
        val n = text.length
        while (i < n) {
            while (i < n && (text[i] == ',' || text[i].isWhitespace())) i++
            val keyStart = i
            while (i < n && text[i] != '=' && text[i] != ',') i++
            if (i >= n || text[i] != '=') continue
            val key = text.substring(keyStart, i).trim().lowercase()
            i++ // '='
            while (i < n && text[i].isWhitespace()) i++
            val value = StringBuilder()
            if (i < n && text[i] == '"') {
                i++
                while (i < n && text[i] != '"') {
                    if (text[i] == '\\' && i + 1 < n) i++
                    value.append(text[i]); i++
                }
                i++ // closing quote
            } else {
                while (i < n && text[i] != ',') { value.append(text[i]); i++ }
            }
            if (key.isNotEmpty()) out[key] = value.toString().trim()
        }
        return out
    }

    /**
     * The qop directive to answer with, or null for the RFC 2069 formula.
     *
     * Servers advertise a comma-separated list ("auth,auth-int").  Only
     * `auth` is implemented: `auth-int` hashes the entity body, which this
     * caller never passes in, so claiming it would produce a digest that is
     * wrong in a harder-to-diagnose way than not claiming it at all.  A
     * server that offers *only* auth-int gets the qop-less formula and
     * rejects the request.  A server that mandates `qop="auth"` (Kamailio,
     * FreeSWITCH, most hosted trunks) gets a qop response.
     */
    private fun pickQop(qop: String?): String? =
        qop?.split(",")?.map { it.trim().trim('"') }?.firstOrNull { it.equals("auth", true) }

    /**
     * Answer a digest challenge, with or without qop.
     *
     * Two different formulas, and getting them mixed up is an instant
     * permanent 401/407 loop with nothing in the log saying why:
     *
     *   RFC 2069 (no qop):  MD5(HA1:nonce:HA2)
     *   RFC 2617 (qop=auth): MD5(HA1:nonce:nc:cnonce:qop:HA2)
     *
     * A registrar that offers qop is answered with the qop formula; one that
     * advertises none gets the RFC 2069 one.
     */
    fun buildAuthHeader(
        method: String,
        uri: String,
        username: String,
        password: String,
        params: AuthParams,
        cnonce: String = newCnonce()
    ): String {
        // Which hash the formula uses, and the `-sess` twist that folds the
        // client nonce into HA1 (RFC 2617 §3.2.2.2).  A server that says
        // nothing gets MD5; `SHA-256` / `SHA-256-sess` (RFC 7616) is answered
        // with SHA-256 so the echoed algorithm is never a lie.
        val algorithm = params.algorithm?.trim()?.takeIf { it.isNotEmpty() } ?: "MD5"
        val sess = algorithm.endsWith("-sess", true)
        val hash = hashName(algorithm)
        val ha1 = if (sess) {
            hexDigest(hash, "${hexDigest(hash, "$username:${params.realm}:$password")}:${params.nonce}:$cnonce")
        } else {
            hexDigest(hash, "$username:${params.realm}:$password")
        }
        val ha2 = hexDigest(hash, "$method:$uri")
        val qop = pickQop(params.qop)

        val response: String
        var qopFields = ""
        if (qop == null) {
            response = hexDigest(hash, "$ha1:${params.nonce}:$ha2")
            // A `-sess` algorithm needs a cnonce even with no qop offered.
            if (sess) qopFields = "cnonce=\"$cnonce\", "
        } else {
            // Nonce count, 8 hex digits, strictly increasing for the life of
            // the process.  RFC 2617 scopes it per-nonce; a global counter
            // never goes backwards, which is the property servers actually
            // check, and it needs no state that expires.  A server that
            // challenges the same nonce twice (retransmitted REGISTER, a
            // stale=true retry) therefore never sees nc=00000001 repeat.
            val nc = "%08x".format(nonceCount.getAndIncrement())
            response = hexDigest(hash, "$ha1:${params.nonce}:$nc:$cnonce:$qop:$ha2")
            // RFC 2617 §3.2.1: the response grammar takes qop as an unquoted
            // token ("qop=auth"); only the challenge's qop-options is quoted.
            // Servers tolerate both, a strict parser does not.
            qopFields = "qop=$qop, nc=$nc, cnonce=\"$cnonce\", "
        }

        return buildString {
            append("Authorization: Digest username=\"$username\", ")
            append("realm=\"${params.realm}\", ")
            append("nonce=\"${params.nonce}\", ")
            append("uri=\"$uri\", ")
            append(qopFields)
            append("response=\"$response\", ")
            append("algorithm=$algorithm")
            if (params.opaque != null) append(", opaque=\"${params.opaque}\"")
            append("\r\n")
        }
    }

    /** Monotonic nc source; see buildAuthHeader. */
    private val nonceCount = java.util.concurrent.atomic.AtomicInteger(1)

    private val random = java.security.SecureRandom()

    private fun newCnonce(): String {
        val b = ByteArray(8)
        random.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    /** Build Authorization header for INVITE */
    fun buildInviteAuthHeader(
        uri: String,
        username: String,
        password: String,
        params: AuthParams
    ): String = buildAuthHeader("INVITE", uri, username, password, params)

    /** The JCA name of the hash an `algorithm` value implies. */
    private fun hashName(algorithm: String): String = when {
        algorithm.startsWith("SHA-512-256", true) -> "SHA-512/256"
        algorithm.startsWith("SHA-256", true) -> "SHA-256"
        // MD5, MD5-sess, and any algorithm nobody here has heard of.
        else -> "MD5"
    }

    /** Hex digest of [input]; the caller picks the hash once per challenge. */
    private fun hexDigest(algorithm: String, input: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    data class AuthParams(
        val realm: String,
        val nonce: String,
        val opaque: String?,
        val qop: String?,
        val algorithm: String? = null
    )
}
