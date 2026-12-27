package de.tiktak.grocman.notification.domain;

/** The ways a notification reaches users (FM-N-2); labels {@code common.enum.NotificationChannel.…}. */
public enum NotificationChannel {
    /** Bell and start page of the web UI. */
    UI,
    EMAIL,
    /** System notification of the Android app (FM-N-3). */
    APP
}
