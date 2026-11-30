package uk.co.tomos.sip

import java.util.UUID
import java.net.InetAddress
import java.net.IDN

/**
 * A locally configured SIP identity. Passwords are deliberately not part of this
 * metadata model; credentials must be held by the platform-backed credential
 * store before accounts are persisted across process restarts.
 */
data class SipAccountProfile(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val username: String,
    val authUsername: String,
    val domain: String,
    val transport: SipTransport = SipTransport.UDP,
    val port: Int = 5060,
    val displayName: String = username,
    val expirySeconds: Int = 3600,
    val enabled: Boolean = true
)

enum class SipTransport { UDP, TCP, TLS }

data class SipAccountRegistration(
    val accountId: String,
    val state: String,
    val message: String = ""
)

internal fun validateSipAccount(profile: SipAccountProfile): String? {
    if (profile.label.isBlank()) return "Enter an account label."
    if (profile.username.isBlank()) return "Enter the SIP extension or identity."
    if (profile.username.any { it.isWhitespace() || it == '@' || it == '/' }) return "The SIP identity cannot contain spaces, @ or /."
    if (profile.authUsername.isBlank()) return "Enter the authentication username."
    if (profile.authUsername.any(Char::isWhitespace)) return "The authentication username cannot contain spaces."
    if (profile.domain.isBlank()) return "Enter the SIP server."
    validateSipServerHost(profile.domain)?.let { return it }
    if (profile.port !in 1..65535) return "SIP port must be between 1 and 65535."
    if (profile.expirySeconds !in 60..86400) return "Registration expiry must be between 60 and 86400 seconds."
    return null
}

internal fun validateSipServerHost(input: String): String? {
    val host = input.trim()
    if (host.isEmpty()) return "Enter the SIP server hostname or IP address."
    if (host.any { it.isWhitespace() || it == '/' || it == '@' || it == '?' || it == '#' }) {
        return "Enter only a server hostname or IP address; do not include a SIP address, path or port."
    }
    if (host.startsWith("[") || host.endsWith("]")) {
        if (!(host.startsWith("[") && host.endsWith("]"))) return "Enter an IPv6 address in square brackets, for example [2001:db8::10]."
        val literal = host.substring(1, host.length - 1)
        val valid = literal.contains(':') && !literal.contains('%') &&
            runCatching { InetAddress.getByName(literal).address.size == 16 }.getOrDefault(false)
        return if (valid) null else "Enter a valid IPv6 address in square brackets."
    }
    if (host.contains(':')) return "Do not include a port in the server field. Enter IPv6 addresses in square brackets."
    if (host.matches(Regex("[0-9.]+"))) {
        val octets = host.split(".")
        return if (octets.size == 4 && octets.all { part -> part.isNotEmpty() && part.length <= 3 && (part.toIntOrNull() ?: 256) in 0..255 }) null
        else "Enter a valid IPv4 address, for example 192.0.2.10."
    }
    val ascii = runCatching { IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES) }.getOrNull()?.removeSuffix(".")
        ?: return "Enter a valid SIP server hostname."
    if (ascii.isBlank() || ascii.length > 253) return "Enter a valid SIP server hostname."
    val validLabels = ascii.split(".").all { label ->
        label.length in 1..63 && label.first().isLetterOrDigit() && label.last().isLetterOrDigit() &&
            label.all { it.isLetterOrDigit() || it == '-' }
    }
    return if (validLabels) null else "Enter a valid SIP server hostname (for example pbx.example.com)."
}

internal fun sipRegistrationDiagnostic(message: String, transport: SipTransport): String {
    val detail = message.trim()
    val normalized = detail.lowercase()
    val hint = when {
        normalized.contains("401") || normalized.contains("403") || normalized.contains("auth") || normalized.contains("credential") ->
            "The PBX rejected authentication. Check the SIP password, authentication username and realm."
        normalized.contains("certificate") || normalized.contains("tls") || normalized.contains("ssl") || normalized.contains("trust") ->
            "Secure connection failed. Check the device date and time, and use a TLS certificate trusted by Android that matches the server hostname."
        normalized.contains("resolve") || normalized.contains("dns") || normalized.contains("unknown host") ->
            "The server name could not be resolved. Check the hostname and the device's DNS/network connection."
        normalized.contains("timeout") || normalized.contains("timed out") || normalized.contains("408") ->
            "The PBX did not respond in time. Check the server address, port, firewall and network reachability."
        normalized.contains("refused") || normalized.contains("socket") || normalized.contains("transport") || normalized.contains("network") ->
            "The " + transport.name + " connection could not be established. Confirm the PBX supports this transport and that its port is reachable."
        else -> "Registration failed. Check the SIP identity, credentials, server, transport and port."
    }
    return if (detail.isBlank()) hint else hint + " PBX detail: " + detail
}
internal fun defaultSipPort(transport: SipTransport): Int = when (transport) {
    SipTransport.UDP, SipTransport.TCP -> 5060
    SipTransport.TLS -> 5061
}

internal fun sipPortForTransportChange(currentPort: Int, currentTransport: SipTransport, nextTransport: SipTransport): Int =
    if (currentPort == defaultSipPort(currentTransport)) defaultSipPort(nextTransport) else currentPort

internal fun sipTransferTarget(destination: String, serverDomain: String?): String {
    val clean = destination.trim()
    require(clean.isNotEmpty()) { "Enter an extension or SIP address to transfer to." }
    return when {
        clean.startsWith("sip:", ignoreCase = true) || clean.startsWith("sips:", ignoreCase = true) -> clean
        clean.contains("@") -> "sip:$clean"
        else -> {
            val domain = serverDomain?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalStateException("SIP server is not configured for this call.")
            "sip:$clean@$domain"
        }
    }
}