package de.tiktak.grocman.barcode.domain;

import java.net.URI;
import java.util.Optional;
import java.util.Set;

/**
 * From where the picture of a suggestion is loaded (FM-P-9, D34 (g)). Its address comes from a third party, so it is
 * treated with suspicion:
 * <ul>
 *   <li>a shipped service names its picture servers: only these, only over https;</li>
 *   <li>for a configured service any address of the public internet, and in the home network only the server the
 *       administrator configured (same scheme, host and port).</li>
 * </ul>
 */
final class PictureSource {

    private static final String HTTPS = "https";

    private PictureSource() {
    }

    /** What the request may reach; empty: do not load it. */
    static Optional<NetworkScope> scope(URI picture, ReadyProvider provider) {
        Set<String> hosts = provider.provider().pictureHosts();
        if (!hosts.isEmpty()) {
            return HTTPS.equals(picture.getScheme()) && hosts.contains(picture.getHost()) && picture.getPort() < 0
                    ? Optional.of(NetworkScope.PUBLIC) : Optional.empty();
        }
        boolean ownServer = !provider.address().isEmpty()
                && ServiceAddress.origin(provider.address()).equals(ServiceAddress.origin(picture));
        return Optional.of(ownServer ? NetworkScope.HOME_NETWORK : NetworkScope.PUBLIC);
    }
}
