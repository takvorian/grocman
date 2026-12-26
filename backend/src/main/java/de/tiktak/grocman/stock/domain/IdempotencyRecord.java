package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.Length;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/** The answer to a booking request, found again by its {@code Idempotency-Key} (FM-BK-6). A technical record. */
@Entity
public class IdempotencyRecord extends BaseEntity {

    static final String UNIQUE_CONSTRAINT = "uk_idempotency_record_user_key";
    private static final int KEY_LENGTH = 36;
    private static final int FINGERPRINT_LENGTH = 64;

    @Column(nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, updatable = false, length = KEY_LENGTH)
    private String requestKey;

    @Column(nullable = false, updatable = false, length = FINGERPRINT_LENGTH)
    private String fingerprint;

    @JdbcTypeCode(SqlTypes.LONG32VARBINARY)
    @Column(length = Length.LONG32)
    private byte @Nullable [] answer;

    protected IdempotencyRecord() {
    }

    IdempotencyRecord(long userId, String requestKey, String fingerprint) {
        this.userId = userId;
        this.requestKey = requestKey;
        this.fingerprint = fingerprint;
    }

    String getFingerprint() {
        return fingerprint;
    }

    /** The JSON of the answer; set in the transaction that booked, so a stored key always has one. */
    byte[] getAnswer() {
        return answer.clone();
    }

    void setAnswer(byte[] answer) {
        this.answer = answer.clone();
    }
}
