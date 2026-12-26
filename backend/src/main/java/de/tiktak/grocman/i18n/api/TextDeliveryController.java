package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.i18n.domain.TextDelivery;
import de.tiktak.grocman.i18n.domain.TextDeliveryService;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Texts for web and app (Q-I18N-3, API-BASE): public, but anonymous callers get only the sign-in page (Q-SEC-1). */
@RestController
@RequestMapping("/api/v1/i18n")
@Tag(name = "i18n")
public class TextDeliveryController {

    /**
     * Every response must be revalidated (W25.5: an edited text is visible on the next load), and only the client's own
     * cache may keep it: the same URL answers anonymous and signed-in callers differently.
     */
    private static final CacheControl REVALIDATE_PRIVATELY = CacheControl.noCache().cachePrivate();
    /** The content depends on the session cookie or the bearer token. */
    private static final String[] VARY = {HttpHeaders.COOKIE, HttpHeaders.AUTHORIZATION};
    /** M1-B0 (16): the response headers of a conditional request, in the contract. */
    private static final String ENTITY_TAG = "Strong entity tag of the delivered texts (it differs with and without "
            + "sign-in); send it as If-None-Match.";
    private static final String SERVED_LANGUAGE = "The language served, e.g. de for a request for de-AT.";

    private final TextDeliveryService delivery;
    private final CurrentUser currentUser;

    public TextDeliveryController(TextDeliveryService delivery, CurrentUser currentUser) {
        this.delivery = delivery;
        this.currentUser = currentUser;
    }

    @GetMapping("/{locale}")
    @PublicEndpoint
    @Operation(summary = "All texts of a client scope in one language",
            description = "A flat object key → text with the keys of the scope and of common., each missing text "
                    + "filled with the English one. Without sign-in only <scope>.login.* and common.app.*. A regional "
                    + "code is served by its base language if the region is not active (de-AT → de, see "
                    + "Content-Language). Strong ETag; If-None-Match answers 304. Unknown or inactive language: 404 "
                    + "LANGUAGE_NOT_FOUND. Texts are plain text: the only syntax is the placeholder {n}, to be "
                    + "replaced literally. Clients must render every text literally: no HTML interpretation, no "
                    + "vue-i18n linked messages (@), plurals (|) or other message syntax, no Android resource escapes; "
                    + "characters such as @ | $ < ' are ordinary characters.",
            responses = {
                @ApiResponse(responseCode = "200", description = "The texts, key → text", headers = {
                    @Header(name = HttpHeaders.ETAG, description = ENTITY_TAG, schema = @Schema(type = "string")),
                    @Header(name = HttpHeaders.CONTENT_LANGUAGE, description = SERVED_LANGUAGE,
                            schema = @Schema(type = "string"))}),
                @ApiResponse(responseCode = "304", description = "Not modified: If-None-Match matches the ETag; "
                        + "no body", content = @Content, headers = {
                    @Header(name = HttpHeaders.ETAG, description = ENTITY_TAG, schema = @Schema(type = "string")),
                    @Header(name = HttpHeaders.CONTENT_LANGUAGE, description = SERVED_LANGUAGE,
                            schema = @Schema(type = "string"))})})
    public ResponseEntity<Map<String, String>> texts(
            @Parameter(description = "Language code such as de or pt-BR.") @PathVariable String locale,
            @Parameter(description = "Client scope.", schema = @Schema(allowableValues = {"web", "android"}))
            @RequestParam String scope,
            @Parameter(description = "The ETag of the texts the client holds: 304 when they are still current.")
            @RequestHeader(name = HttpHeaders.IF_NONE_MATCH, required = false) @Nullable String ifNoneMatch) {
        TextDelivery texts = delivery.deliver(locale, scope, currentUser.get().isPresent());
        HttpHeaders headers = new HttpHeaders();
        headers.setETag(texts.entityTag());
        headers.setCacheControl(REVALIDATE_PRIVATELY);
        headers.setVary(List.of(VARY));
        headers.setContentLanguage(Locale.forLanguageTag(texts.language()));
        if (EntityTags.matches(ifNoneMatch, texts.entityTag())) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).headers(headers).build();
        }
        return ResponseEntity.ok().headers(headers).body(texts.texts());
    }
}
