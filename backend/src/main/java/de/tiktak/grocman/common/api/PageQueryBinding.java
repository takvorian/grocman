package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.core.ResolvableType;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.context.request.WebRequest;

/**
 * Rejects a repeated {@code page} or {@code size} parameter (API-C-4); data binding would silently take the first.
 */
@ControllerAdvice
public class PageQueryBinding {

    @InitBinder
    void rejectRepeatedParameters(WebDataBinder binder, WebRequest request) {
        ResolvableType target = binder.getTargetType();
        if (target == null || target.resolve() != PageQuery.class) {
            return;
        }
        List<FieldViolation> violations = Stream.of(Paging.PAGE, Paging.SIZE)
                .filter(name -> {
                    String[] values = request.getParameterValues(name);
                    return values != null && values.length > 1;
                })
                .map(name -> new FieldViolation(name, ErrorCodes.FIELD_INVALID))
                .toList();
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }
}
