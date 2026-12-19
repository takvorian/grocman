package archfixture.api;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Factor;
import de.tiktak.grocman.common.validation.Price;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Request records breaking the DTO conventions (eleven violations, see the comments); {@link ValidRequest} and
 * {@link TreeRequest} (a cycle) are fine.
 */
public final class InvalidRequests {

    private InvalidRequests() {
    }

    /** Two violations: both components primitive. */
    public record CountRequest(int count, boolean active) {
    }

    /** Two violations: no decimal constraint, two decimal constraints. */
    public record AmountRequest(BigDecimal unannotated, @Amount @Price BigDecimal twice) {
    }

    public record ValidRequest(Integer count, @Amount BigDecimal amount, List<@Amount BigDecimal> amounts,
            Map<String, @Price BigDecimal> prices, Optional<@Factor BigDecimal> factor, @Valid ValidLine line,
            Patch<@Price BigDecimal> price, Patch<@Valid ValidLine> patchedLine) {
    }

    /** One violation: the value type of a partial update is checked like a type argument (unconstrained decimal). */
    public record PatchRequest(Patch<BigDecimal> amount) {
    }

    /** Two violations, reached through {@link NestedRequest}: unconstrained decimal, primitive. */
    public record Line(BigDecimal amount, int count) {
    }

    public record ValidLine(@Amount BigDecimal amount) {
    }

    /** Three violations of its own: unconstrained element, map value and array component (plus two in Line). */
    public record NestedRequest(List<@Valid Line> lines, List<BigDecimal> amounts, Map<String, BigDecimal> prices,
            BigDecimal[] raw) {
    }

    /** One violation: the nested value type is not validated without {@code @Valid}. */
    public record UncascadedRequest(ValidLine line) {
    }

    public record Node(@Amount BigDecimal value, List<@Valid Node> children) {
    }

    public record TreeRequest(@Valid Node root) {
    }
}
