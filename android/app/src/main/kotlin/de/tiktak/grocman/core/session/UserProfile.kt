package de.tiktak.grocman.core.session

import de.tiktak.grocman.core.network.generated.models.MeResponse
import de.tiktak.grocman.core.security.Permission
import kotlinx.serialization.Serializable

/**
 * The signed-in user as the app needs it (`GET /me`): kept on the device so that the app can show name and
 * permitted functions while the server is unreachable.
 *
 * @param version version of the user, to send with `PATCH /me` (API-C-6)
 */
@Serializable
data class UserProfile(
    val id: Long,
    val username: String,
    val displayName: String,
    val language: String? = null,
    val version: Long,
    val permissions: Set<Permission>,
    val mustChangePassword: Boolean,
) {
    fun holds(permission: Permission): Boolean = permission in permissions

    companion object {
        fun of(me: MeResponse) = UserProfile(
            id = me.id,
            username = me.username,
            displayName = me.displayName,
            language = me.language,
            version = me.version,
            permissions = me.permissions.filterNot { it == Permission.unknown_default_open_api }.toSet(),
            mustChangePassword = me.mustChangePassword,
        )
    }
}
