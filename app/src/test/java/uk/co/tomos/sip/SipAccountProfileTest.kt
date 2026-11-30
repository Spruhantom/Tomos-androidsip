package uk.co.tomos.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.Assert.assertTrue

class SipAccountProfileTest {
    private fun validProfile() = SipAccountProfile(
        label = "Office",
        username = "1001",
        authUsername = "1001",
        domain = "pbx.example.com"
    )

    @Test fun usesStandardPortForEachTransport() {
        assertEquals(5060, defaultSipPort(SipTransport.UDP))
        assertEquals(5060, defaultSipPort(SipTransport.TCP))
        assertEquals(5061, defaultSipPort(SipTransport.TLS))
    }

    @Test fun switchesDefaultPortWhenTransportChanges() {
        assertEquals(5061, sipPortForTransportChange(5060, SipTransport.UDP, SipTransport.TLS))
        assertEquals(5060, sipPortForTransportChange(5061, SipTransport.TLS, SipTransport.TCP))
        assertEquals(5060, sipPortForTransportChange(5060, SipTransport.TCP, SipTransport.UDP))
    }

    @Test fun preservesCustomPortWhenTransportChanges() {
        assertEquals(5081, sipPortForTransportChange(5081, SipTransport.UDP, SipTransport.TLS))
        assertEquals(5070, sipPortForTransportChange(5070, SipTransport.TLS, SipTransport.TCP))
    }

    @Test fun acceptsDnsNamesIpv4AndBracketedIpv6Servers() {
        assertNull(validateSipServerHost("pbx.example.com"))
        assertNull(validateSipServerHost("pbx.internal"))
        assertNull(validateSipServerHost("192.0.2.10"))
        assertNull(validateSipServerHost("[2001:db8::10]"))
    }

    @Test fun rejectsMalformedHostsAndEmbeddedPorts() {
        assertTrue(validateSipServerHost("pbx.example.com/path")!!.contains("only a server hostname"))
        assertTrue(validateSipServerHost("pbx.example.com:5060")!!.contains("Do not include a port"))
        assertTrue(validateSipServerHost("999.999.1.1")!!.contains("IPv4"))
        assertTrue(validateSipServerHost("[not-ipv6]")!!.contains("IPv6"))
        assertTrue(validateSipServerHost("bad host")!!.contains("only a server hostname"))
    }

    @Test fun registrationDiagnosticsExplainCommonFailures() {
        assertTrue(sipRegistrationDiagnostic("403 Forbidden", SipTransport.UDP).contains("rejected authentication"))
        assertTrue(sipRegistrationDiagnostic("TLS certificate verify failed", SipTransport.TLS).contains("certificate trusted"))
        assertTrue(sipRegistrationDiagnostic("DNS resolve failed", SipTransport.TCP).contains("could not be resolved"))
        assertTrue(sipRegistrationDiagnostic("Connection timeout", SipTransport.UDP).contains("did not respond"))
    }

    @Test fun acceptsValidUdpProfile() {
        assertNull(validateSipAccount(validProfile()))
    }

    @Test fun rejectsMissingLabel() {
        assertEquals("Enter an account label.", validateSipAccount(validProfile().copy(label = " ")))
    }

    @Test fun rejectsMissingIdentity() {
        assertEquals("Enter the SIP extension or identity.", validateSipAccount(validProfile().copy(username = "")))
    }

    @Test fun rejectsInvalidPort() {
        assertEquals("SIP port must be between 1 and 65535.", validateSipAccount(validProfile().copy(port = 70000)))
    }

    @Test fun rejectsExpiryOutsideSupportedRange() {
        assertEquals(
            "Registration expiry must be between 60 and 86400 seconds.",
            validateSipAccount(validProfile().copy(expirySeconds = 30))
        )
    }

    @Test fun rejectsMalformedDomain() {
        assertEquals(
            "Enter only a server hostname or IP address; do not include a SIP address, path or port.",
            validateSipAccount(validProfile().copy(domain = "pbx.example.com/path"))
        )
    }

    @Test fun profilesHaveIndependentStableIds() {
        val first = validProfile()
        val second = validProfile().copy(label = "Home")
        assertEquals(false, first.id == second.id)
    }
}
