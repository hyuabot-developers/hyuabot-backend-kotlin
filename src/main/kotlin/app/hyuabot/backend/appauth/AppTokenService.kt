package app.hyuabot.backend.appauth

import io.jsonwebtoken.JwtException
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.io.Decoders
import io.jsonwebtoken.security.Keys
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID
import javax.crypto.SecretKey

/** An app installation that presented a valid app token. */
data class AppPrincipal(
    val installationId: UUID,
    val platform: String,
)

data class IssuedAppToken(
    val token: String,
    val expiresAt: Instant,
)

/**
 * Issues and verifies app session tokens: HS256 JWTs with their own secret, issuer and audience,
 * so they can never be mistaken for admin tokens. Verification is local and needs no I/O.
 *
 * When `app-auth.token-secret` is blank the service is disabled: nothing is issued and every
 * token is rejected. There is deliberately no default secret, because the repository is public.
 */
class AppTokenService(
    secret: String,
    private val lifetime: Duration,
    private val clock: Clock,
) {
    private val key: SecretKey? =
        secret.takeIf { it.isNotBlank() }?.let { encoded ->
            val bytes = Decoders.BASE64.decode(encoded)
            require(bytes.size >= MIN_SECRET_BYTES) { "app-auth.token-secret must decode to at least $MIN_SECRET_BYTES bytes" }
            Keys.hmacShaKeyFor(bytes)
        }

    val enabled: Boolean get() = key != null

    fun issue(
        installationId: UUID,
        platform: String,
    ): IssuedAppToken {
        val signingKey = checkNotNull(key) { "App tokens are disabled" }
        val now = clock.instant()
        val expiresAt = now.plus(lifetime)
        val token =
            Jwts
                .builder()
                .header()
                .keyId(KEY_ID)
                .and()
                .issuer(ISSUER)
                .audience()
                .add(AUDIENCE)
                .and()
                .subject(installationId.toString())
                .claim(PLATFORM_CLAIM, platform)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact()
        return IssuedAppToken(token, expiresAt)
    }

    /** Returns the principal for a valid token, or null when the token is invalid or expired. */
    fun verify(token: String): AppPrincipal? {
        val verificationKey = key ?: return null
        return try {
            val claims =
                Jwts
                    .parser()
                    .verifyWith(verificationKey)
                    .requireIssuer(ISSUER)
                    .requireAudience(AUDIENCE)
                    .clock { Date.from(clock.instant()) }
                    .build()
                    .parseSignedClaims(token)
                    .payload
            AppPrincipal(UUID.fromString(claims.subject), claims.get(PLATFORM_CLAIM, String::class.java))
        } catch (_: JwtException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        const val ISSUER = "hyuabot-backend"
        const val AUDIENCE = "hyuabot-app"
        const val KEY_ID = "app-v1"
        private const val PLATFORM_CLAIM = "plat"
        private const val MIN_SECRET_BYTES = 32
    }
}
