package de.tiktak.grocman.label.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.label.domain.ProductQrCodeService;
import de.tiktak.grocman.label.domain.QrImageFormat;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The QR code of a product as picture (FM-QR-1, W04.8). */
@RestController
@Tag(name = "labels")
public class ProductQrCodeController {

    private static final String FORMAT = "format";
    private static final String SVG = "image/svg+xml";

    private final ProductQrCodeService codes;

    public ProductQrCodeController(ProductQrCodeService codes) {
        this.codes = codes;
    }

    @GetMapping("/api/v1/products/{id}/qr-code")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getProductQrCode", summary = "The QR code of a product as picture (FM-QR-1)",
            description = "Content grocman:p:<id>, error correction M, black on white with the quiet zone of 4 "
                    + "modules on every side. svg: one unit of the view box per module, scales to any size; png: 10 "
                    + "pixels per module.")
    @ApiResponse(responseCode = "200", content = {
            @Content(mediaType = SVG, schema = @Schema(type = "string", format = "binary")),
            @Content(mediaType = MediaType.IMAGE_PNG_VALUE, schema = @Schema(type = "string", format = "binary"))})
    public ResponseEntity<byte[]> get(@PathVariable long id,
            @Parameter(schema = @Schema(allowableValues = {"svg", "png"}, defaultValue = "svg"))
            @RequestParam(defaultValue = "svg") String format) {
        QrImageFormat imageFormat = QrImageFormat.fromParameter(format).orElseThrow(() -> new ValidationException(
                new FieldViolation(FORMAT, ErrorCodes.FIELD_VALUE_NOT_ALLOWED)));
        return ResponseEntity.ok()
                .contentType(imageFormat == QrImageFormat.SVG ? MediaType.valueOf(SVG) : MediaType.IMAGE_PNG)
                .body(codes.image(id, imageFormat));
    }
}
