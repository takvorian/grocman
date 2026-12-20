package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoint showing how {@link Patch} appears in the OpenAPI description (API-C-3, API-C-12).
 * {@code @TestComponent}: add it with {@code @Import(PatchProbeController.class)}.
 */
@TestComponent
@RestController
@RequestMapping("/api/v1/test-patch")
public class PatchProbeController {

    public record ProbeLine(String text) {
    }

    public record PatchProbeRequest(Patch<@NotNull @Size(max = 10) String> required, Patch<String> optional,
            @NotNull Patch<Integer> requiredOnComponent, Patch<@Valid ProbeLine> line, Long plain,
            Patch<@Email @Pattern(regexp = "[a-z@.]+") @Size(min = 3, max = 254) String> constrainedText,
            @Email @Pattern(regexp = "[a-z@.]+") @Size(min = 3, max = 254) String plainText,
            Patch<@Min(1) @Max(9) Integer> constrainedNumber, @Min(1) @Max(9) Integer plainNumber) {
    }

    /** A response property that an annotation declares nullable: the contract must still not admit null (API-C). */
    public record PatchProbeResponse(@Schema(types = {"string", "null"}) @Nullable String note) {
    }

    @GetMapping
    @AuthenticatedEndpoint
    public PatchProbeResponse read() {
        return new PatchProbeResponse(null);
    }

    @PatchMapping
    @AuthenticatedEndpoint
    public String change(@Valid @RequestBody PatchProbeRequest request) {
        return request.optional().orElse("absent");
    }
}
