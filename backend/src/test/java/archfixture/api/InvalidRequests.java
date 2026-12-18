package archfixture.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Price;
import java.math.BigDecimal;

/** Request records breaking the DTO conventions (four violations); the valid one is fine. */
public final class InvalidRequests {

    private InvalidRequests() {
    }

    public record CountRequest(int count, boolean active) {
    }

    public record AmountRequest(BigDecimal unannotated, @Amount @Price BigDecimal twice) {
    }

    public record ValidRequest(Integer count, @Amount BigDecimal amount) {
    }
}
