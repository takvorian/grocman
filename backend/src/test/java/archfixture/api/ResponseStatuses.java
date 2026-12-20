package archfixture.api;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Success statuses built against the declared one: four violations, three correct handlers. */
public class ResponseStatuses {

    private static final URI LOCATION = URI.create("/example");

    public ResponseEntity<String> createdWithoutAnnotation() {
        return ResponseEntity.created(LOCATION).body("fixture");
    }

    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Void> noContentUnderCreated() {
        return ResponseEntity.noContent().build();
    }

    @ResponseStatus(code = HttpStatus.CREATED)
    public ResponseEntity<String> okUnderCreated() {
        return ResponseEntity.ok("fixture");
    }

    public ResponseEntity<Void> acceptedThroughStatus() {
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    @ResponseStatus(code = HttpStatus.CREATED)
    public ResponseEntity<String> createdWithAnnotation() {
        return ResponseEntity.created(LOCATION).body("fixture");
    }

    public ResponseEntity<String> okOrNotModified(boolean unchanged) {
        return unchanged ? ResponseEntity.status(HttpStatus.NOT_MODIFIED).build() : ResponseEntity.ok("fixture");
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void noContent() {
        // fixture
    }
}
