package app.hyuabot.backend.appauth

import io.jsonwebtoken.Jwts
import io.jsonwebtoken.io.Decoders
import io.jsonwebtoken.security.Keys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Date
import java.util.UUID

class AppTokenServiceTest {
    private val secret = "dGVzdC1hcHAtdG9rZW4tc2VjcmV0LWZvci11bml0LXRlc3Rz"
    private val otherSecret = "b3RoZXItYXBwLXRva2VuLXNlY3JldC1mb3ItdW5pdC10ZXN0"
    private val now = Instant.parse("2026-12-19T09:00:00Z")
    private val installationId = UUID.fromString("11111111-1111-1111-1111-111111111111")

    private fun service(
        secret: String = this.secret,
        at: Instant = now,
    ) = AppTokenService(secret, Duration.ofHours(24), Clock.fixed(at, ZoneOffset.UTC))

    private fun signed(
        subject: String = installationId.toString(),
        audience: String = AppTokenService.AUDIENCE,
        issuer: String = AppTokenService.ISSUER,
    ) = Jwts
        .builder()
        .issuer(issuer)
        .audience()
        .add(audience)
        .and()
        .subject(subject)
        .claim("plat", "ios")
        .expiration(Date.from(now.plusSeconds(60)))
        .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)), Jwts.SIG.HS256)
        .compact()

    @Test
    @DisplayName("Issued tokens verify back to the installation and platform")
    fun issueAndVerify() {
        val issued = service().issue(installationId, "android")

        assertEquals(now.plus(Duration.ofHours(24)), issued.expiresAt)
        assertEquals(AppPrincipal(installationId, "android"), service().verify(issued.token))
        assertTrue(service().enabled)
    }

    @Test
    @DisplayName("Rejects expired, foreign, mis-addressed and malformed tokens")
    fun rejectsInvalidTokens() {
        val issued = service().issue(installationId, "android")

        assertNull(service(at = now.plus(Duration.ofHours(25))).verify(issued.token), "expired")
        assertNull(service(secret = otherSecret).verify(issued.token), "signed with another secret")
        assertNull(service().verify(signed(audience = "hyuabot-admin")), "wrong audience")
        assertNull(service().verify(signed(issuer = "someone-else")), "wrong issuer")
        assertNull(service().verify(signed(subject = "not-a-uuid")), "subject is not an installation ID")
        assertNull(service().verify("not.a.jwt"), "malformed")
    }

    @Test
    @DisplayName("A blank secret disables issuing and verification")
    fun disabledWithoutSecret() {
        val disabled = service(secret = "")

        assertFalse(disabled.enabled)
        assertNull(disabled.verify(service().issue(installationId, "ios").token))
        assertThrows<IllegalStateException> { disabled.issue(installationId, "ios") }
    }

    @Test
    @DisplayName("A secret shorter than 256 bits is rejected at startup")
    fun rejectsShortSecret() {
        assertThrows<IllegalArgumentException> { service(secret = "c2hvcnQ=") }
    }
}
