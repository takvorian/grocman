package archfixture.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;

/** Final methods that a proxy cannot override (two violations), beside allowed ones. */
public final class FinalMethodEntities {

    private FinalMethodEntities() {
    }

    /** One violation: the setter. */
    @MappedSuperclass
    public abstract static class Base {

        private String name;

        public final void setName(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }

    /** One violation: the package-private method. */
    @Entity
    public static class Concrete extends Base {

        @Id
        private Long id;

        final void change(Long newId) {
            id = newId;
        }

        private Long id() {
            return id;
        }

        public Long getId() {
            return id();
        }

        static final Concrete create() {
            return new Concrete();
        }
    }
}
