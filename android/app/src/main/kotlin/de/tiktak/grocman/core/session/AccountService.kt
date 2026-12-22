package de.tiktak.grocman.core.session

import de.tiktak.grocman.core.network.ApiCaller
import de.tiktak.grocman.core.network.ApiClients
import de.tiktak.grocman.core.network.ApiError
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.network.ErrorCodes
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.network.generated.models.PasswordChangeRequest
import de.tiktak.grocman.core.network.generated.models.ProfileUpdateRequest
import de.tiktak.grocman.core.network.map

/** The signed-in user's own account on the server: `/me`, `/me/password`, `/me/tokens/{id}`. */
class AccountService(private val apis: ApiClients, private val caller: ApiCaller) {

    suspend fun me(address: ServerAddress): ApiResult<UserProfile> =
        caller.call { apis.forServer(address).auth.me() }.map(UserProfile::of)

    /** `PUT /me/password`; also allowed with a token while the change is pending (W01.3). */
    suspend fun changePassword(address: ServerAddress, current: String, new: String): ApiResult<Unit> =
        caller.callWithoutContent {
            apis.forServer(address).auth.changePassword(PasswordChangeRequest(currentPassword = current, newPassword = new))
        }

    /**
     * Stores [language] at the user (`PATCH /me`, only the language). A concurrent change of the user (409) is
     * answered by reading the user again and repeating once, each only if [mayGoOn]: the session may have ended
     * meanwhile, and a request would carry the next user's token.
     */
    suspend fun updateLanguage(address: ServerAddress, user: UserProfile, language: String, mayGoOn: () -> Boolean): ApiResult<UserProfile> {
        val first = patchLanguage(address, user.version, language)
        val conflict = (first as? ApiResult.Failure)?.error as? ApiError.Problem
        if (conflict?.code != ErrorCodes.CONCURRENT_MODIFICATION || !mayGoOn()) {
            return first
        }
        return when (val reloaded = me(address)) {
            is ApiResult.Success -> if (mayGoOn()) patchLanguage(address, reloaded.value.version, language) else first
            is ApiResult.Failure -> reloaded
        }
    }

    /** Revokes a token of the user (`DELETE /me/tokens/{id}`), also the one of this device (sign-out). */
    suspend fun revokeToken(address: ServerAddress, tokenId: Long): ApiResult<Unit> =
        caller.callWithoutContent(authenticated = false) { apis.forServer(address).auth.revokeOwnToken(tokenId) }

    private suspend fun patchLanguage(address: ServerAddress, version: Long, language: String): ApiResult<UserProfile> =
        caller.call {
            apis.forServer(address).auth.updateProfile(ProfileUpdateRequest(language = language, version = version))
        }.map(UserProfile::of)
}
