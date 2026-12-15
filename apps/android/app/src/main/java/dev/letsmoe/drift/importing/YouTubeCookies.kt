package dev.letsmoe.drift.importing

// Either cookie is enough for the core to sign its requests.
private val SESSION_COOKIE_NAMES = setOf("SAPISID", "__Secure-3PAPISID")

/** True when a Cookie header holds a signed-in YouTube Music session. */
fun holdsYouTubeSession(cookieHeader: String): Boolean {
    for (pair in cookieHeader.split(';')) {
        val separator = pair.indexOf('=')
        if (separator < 0) {
            continue
        }
        val name = pair.substring(0, separator).trim()
        val value = pair.substring(separator + 1).trim()
        if (name in SESSION_COOKIE_NAMES && value.isNotEmpty()) {
            return true
        }
    }
    return false
}
