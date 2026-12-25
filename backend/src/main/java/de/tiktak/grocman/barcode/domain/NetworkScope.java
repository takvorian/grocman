package de.tiktak.grocman.barcode.domain;

/** Which addresses an outbound request may reach ({@link AddressRules}). */
public enum NetworkScope {

    /** Only addresses of the public internet: for every address a third party chose. */
    PUBLIC,
    /**
     * The home network as well, for a service an administrator configured (FM-BC-6): it may run on the household's own
     * server. Never this machine itself, link-local addresses, or the known addresses where cloud hosts hand out
     * credentials.
     */
    HOME_NETWORK
}
