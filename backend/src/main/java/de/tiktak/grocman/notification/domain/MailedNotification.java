package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

/** A notification in the mail to a user (FM-N-2): once per user, so nobody reads the same in two mails. */
@Entity
public class MailedNotification extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mail_id", nullable = false)
    private NotificationMail mail;

    @Column(nullable = false, updatable = false)
    private long userId;

    @Column(nullable = false, updatable = false)
    private long notificationId;

    protected MailedNotification() {
    }

    MailedNotification(NotificationMail mail, long notificationId) {
        this.mail = mail;
        this.userId = mail.getUserId();
        this.notificationId = notificationId;
    }

    NotificationMail getMail() {
        return mail;
    }

    long getUserId() {
        return userId;
    }

    long getNotificationId() {
        return notificationId;
    }

    void moveTo(NotificationMail other) {
        mail = other;
    }
}
