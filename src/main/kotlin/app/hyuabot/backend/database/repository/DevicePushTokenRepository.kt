package app.hyuabot.backend.database.repository

import app.hyuabot.backend.database.entity.DevicePushToken
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.ZonedDateTime
import java.util.UUID

interface DevicePushTokenRepository : JpaRepository<DevicePushToken, Long> {
    fun findByInstallationId(installationId: UUID): List<DevicePushToken>

    fun findByProviderAndToken(
        provider: String,
        token: String,
    ): DevicePushToken?

    fun deleteByProviderAndToken(
        provider: String,
        token: String,
    )

    @Modifying
    @Query(
        value =
            """
            INSERT INTO device_push_token (installation_id, platform, provider, token, created_at, updated_at)
            VALUES (:installationId, :platform, :provider, :token, :now, :now)
            ON CONFLICT ON CONSTRAINT uq_device_push_token_provider_token
            DO UPDATE SET installation_id = EXCLUDED.installation_id,
                          platform = EXCLUDED.platform,
                          updated_at = EXCLUDED.updated_at
            """,
        nativeQuery = true,
    )
    fun upsert(
        @Param("installationId") installationId: UUID,
        @Param("platform") platform: String,
        @Param("provider") provider: String,
        @Param("token") token: String,
        @Param("now") now: ZonedDateTime,
    )
}
