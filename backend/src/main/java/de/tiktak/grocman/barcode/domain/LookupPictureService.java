package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.SearchResult.Hit;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.file.domain.FileTooLargeException;
import de.tiktak.grocman.masterdata.domain.PreparedPicture;
import de.tiktak.grocman.masterdata.domain.ProductPictureService;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Loads the picture of a suggestion (FM-P-9): from the address the service itself gave, never one a client sent, and
 * without the key and headers of the service. The result is checked and written anew like an uploaded picture.
 */
@Component
public class LookupPictureService {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final int OK = 200;

    private final WebRequests web;
    private final ProductPictureService pictures;

    LookupPictureService(WebRequests web, ProductPictureService pictures) {
        this.web = web;
        this.pictures = pictures;
    }

    /**
     * Call it outside any transaction.
     *
     * @throws BusinessRuleException 422 {@code LOOKUP_WITHOUT_PICTURE}, {@code LOOKUP_PICTURE_NOT_LOADED} or
     *     {@code LOOKUP_PICTURE_UNUSABLE}
     */
    PreparedPicture load(Hit hit) {
        String address = hit.product().pictureAddress();
        if (address == null) {
            throw new BusinessRuleException(ErrorCodes.LOOKUP_WITHOUT_PICTURE);
        }
        try {
            return pictures.prepare(bytes(URI.create(address), hit.source()));
        } catch (ValidationException | FileTooLargeException notUsable) {
            throw new BusinessRuleException(ErrorCodes.LOOKUP_PICTURE_UNUSABLE);
        }
    }

    private byte[] bytes(URI address, ReadyProvider source) {
        NetworkScope scope = PictureSource.scope(address, source).orElseThrow(LookupPictureService::notLoaded);
        try {
            WebAnswer answer = web.get(new WebCall(address, Map.of("User-Agent", source.access().userAgent()),
                    scope, TIMEOUT, FileService.MAX_SIZE_BYTES));
            if (answer.status() != OK) {
                throw notLoaded();
            }
            return answer.body();
        } catch (WebFailure failure) {
            throw notLoaded();
        }
    }

    private static BusinessRuleException notLoaded() {
        return new BusinessRuleException(ErrorCodes.LOOKUP_PICTURE_NOT_LOADED);
    }
}
