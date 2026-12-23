package archfixture.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Hibernate cannot build a proxy for it (one violation). */
@Entity
public final class FinalEntity {

    @Id
    private Long id;

    public Long getId() {
        return id;
    }
}
