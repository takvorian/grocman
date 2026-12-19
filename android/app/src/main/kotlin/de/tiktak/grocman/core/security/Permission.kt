package de.tiktak.grocman.core.security

import de.tiktak.grocman.core.network.generated.models.MeResponse

/** The fixed permissions of the server (Q-SEC-5), as the contract defines them. */
typealias Permission = MeResponse.Permissions
