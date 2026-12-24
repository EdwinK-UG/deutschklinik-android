package com.deutschklinik.core.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthLinkTest {
    @Test fun challengeMatchesTheStandard() {
        // RFC 7636, appendix B
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        val v = Pkce.verifier(); assertTrue(Regex("[A-Za-z0-9_-]{64}").matches(v)); assertNotEquals(v, Pkce.verifier())
    }

    @Test fun onlyACleanCodeIsAccepted() {
        assertEquals(AuthLink.Code("abcd1234-ef"), AuthLink.parse("deutschklinik://auth-callback?code=abcd1234-ef"))
        assertEquals(AuthLink.Failed(true), AuthLink.parse("deutschklinik://auth-callback?error=access_denied&error_code=otp_expired&error_description=Email+link+is+invalid"))
        assertEquals(AuthLink.Failed(false), AuthLink.parse("deutschklinik://auth-callback/?error=server_error"))
        for (bad in listOf(
            "deutschklinik://auth-callback#access_token=x&refresh_token=y", "deutschklinik://auth-callback?access_token=x", "deutschklinik://auth-callback?code=abcd1234&access_token=x",
            "deutschklinik://auth-callback?code=abcd1234&code=other1234", "deutschklinik://auth-callback?code=abcd1234#x", "deutschklinik://auth-callback?code=ab%20cd%2F1234", "deutschklinik://auth-callback?code=short",
            "deutschklinik://auth-callback/other?code=abcd1234", "https://auth-callback?code=abcd1234", "deutschklinik://user@auth-callback?code=abcd1234", "deutschklinik://auth-callback?code=abcd1234&error=x", "deutschklinik://auth-callback",
        )) assertNull(bad, AuthLink.parse(bad))
    }

    @Test fun codes() {
        assertEquals("ab12cd", JoinCode.clean(" AB-12 Cd "))
        assertTrue(JoinCode.isSpeaking("LIV-AB12-CD34")); assertTrue(!JoinCode.isSpeaking("ab12"))
    }
}
