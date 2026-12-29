package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageImpl;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Booking types with key type, "required" and active keys (FM-BK-4, API-BASE); readable by every signed-in user
 * (D3).
 */
@RestController
@RequestMapping("/api/v1/booking-types")
@Tag(name = "keys")
public class BookingTypeController {

    private final BookingTypeService bookingTypes;
    private final BookingTypeMapper mapper;

    public BookingTypeController(BookingTypeService bookingTypes, BookingTypeMapper mapper) {
        this.bookingTypes = bookingTypes;
        this.mapper = mapper;
    }

    @GetMapping
    @AuthenticatedEndpoint
    @Operation(operationId = "listBookingTypes", summary = "All booking types in one page",
            description = "Per booking type its key type (absent: free for a key type, W22.3), whether a key is "
                    + "required, and the active keys in order with the default marked: everything a booking dialog "
                    + "needs. shippedKey tells a key shipped with the application from one the user made, "
                    + "whatever it is called now; initialStockKey says which key createProduct takes for initial stock "
                    + "when the request names none, and whether it still can (FM-P-6). "
                    + "The list is fixed and short, so it is not paged.")
    public PageResponse<BookingTypeResponse> list() {
        return PageResponse.of(new PageImpl<>(bookingTypes.listed()), mapper::toResponse);
    }
}
