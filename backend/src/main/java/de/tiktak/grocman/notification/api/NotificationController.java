package de.tiktak.grocman.notification.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.notification.domain.DailyMailPreviewService;
import de.tiktak.grocman.notification.domain.NotificationChannel;
import de.tiktak.grocman.notification.domain.NotificationRecipients;
import de.tiktak.grocman.notification.domain.NotificationService;
import de.tiktak.grocman.notification.domain.TestMailService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Notifications (FM-N, W00.5, API-SYS), and what the page of the mail settings needs beside them (W23.2). */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "notifications")
public class NotificationController {

    /** The request header with which the app names itself. */
    private static final String CLIENT_HEADER = "X-Grocman-Client";
    private static final String APP = "ANDROID";
    private static final String CREATED_AT = "createdAt";

    private final TestMailService testMails;
    private final NotificationService notifications;
    private final NotificationRecipients recipients;
    private final DailyMailPreviewService previews;
    private final NotificationMapper mapper;

    public NotificationController(TestMailService testMails, NotificationService notifications,
            NotificationRecipients recipients, DailyMailPreviewService previews, NotificationMapper mapper) {
        this.testMails = testMails;
        this.recipients = recipients;
        this.previews = previews;
        this.notifications = notifications;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.STOCK_READ)
    @Operation(operationId = "listNotifications", summary = "Notifications for the signed-in user",
            description = "Events that the settings switch off for this client, or that the user has unsubscribed "
                    + "from, are left out. Without sort parameter the newest first. With unread=true and without "
                    + "since, totalElements is the number of open notifications the user has not read. When the "
                    + "product or the stock entry of a notification has been deleted, an open one is neither shown nor "
                    + "counted; the next hourly run resolves it, and from then on since lists it without what is "
                    + "gone.")
    @SortableFields({CREATED_AT, "type"})
    public PageResponse<NotificationResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Absent: only open notifications. Else all that were created or resolved at this "
                    + "time or later, so that a client also learns what is no longer so (resolvedAt). For polling "
                    + "send the time of the previous request minus a few minutes, and expect some twice: a "
                    + "notification can become visible shortly after its createdAt. Resolved ones are kept for 30 "
                    + "days.") @RequestParam(required = false) @Nullable Instant since,
            @Parameter(description = "true: only those the user has not read.")
            @RequestParam(defaultValue = "false") boolean unread,
            @Parameter(description = "ANDROID: the events switched on for the channel APP; anything else or absent: "
                    + "those of the channel UI.")
            @RequestHeader(name = CLIENT_HEADER, required = false) @Nullable String client) {
        PageQuery sorted = query.sort() == null || query.sort().isEmpty()
                ? new PageQuery(query.page(), query.size(), List.of(CREATED_AT + ",desc")) : query;
        return PageResponse.of(notifications.list(APP.equals(client) ? NotificationChannel.APP
                : NotificationChannel.UI, TimePrecision.toStored("since", since), unread, Paging.toPageable(sorted)),
                mapper::toResponse);
    }

    @PostMapping("/{id}/read")
    @RequiresPermission(Permission.STOCK_READ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "markNotificationRead", summary = "Mark a notification as read",
            description = "For the signed-in user only. Marking it again changes nothing.")
    public void markRead(@PathVariable long id) {
        notifications.markRead(id);
    }

    @PostMapping("/read")
    @RequiresPermission(Permission.STOCK_READ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "markNotificationsRead", summary = "Mark several notifications as read, all or nothing",
            description = "For the signed-in user only. Exactly the ones named: what was reported after the client "
                    + "read its list stays unread. Marking one again changes nothing, and one that does not exist any more "
                    + "needs no mark. At most 500; for more unread ones read the next page and send again.")
    public void markAllRead(@Valid @RequestBody NotificationReadRequest request) {
        notifications.markRead(request.ids());
    }

    @GetMapping("/mail-recipients")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "listMailRecipientChoices",
            summary = "The users to choose from for the setting notifications.mailRecipients",
            description = "All users, by name, inactive ones and those without address too. An id of the setting that "
                    + "is not listed belongs to a user who has been deleted.")
    public List<MailRecipientResponse> listMailRecipients() {
        return recipients.candidates().stream().map(mapper::toResponse).toList();
    }

    @GetMapping("/daily-mail-preview")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "previewDailyMail", summary = "What the next daily mail to the signed-in user "
            + "would say, as far as it is known now",
            description = "With the saved settings and the stock as it is, in the language of the user; sends and "
                    + "changes nothing. It does not consider the time of day nor that there is at most one daily mail "
                    + "a day: when today's has been sent, it speaks of tomorrow's. It names what is so now and has not "
                    + "been in a mail to the user yet, nor is in one that is about to be sent or tried again. An "
                    + "obstacle that holds for some events only leaves these out; one that holds for all is named. As "
                    + "the mail itself does, it names products, amounts, locations and dates whether or not the "
                    + "caller holds STOCK_READ.")
    public DailyMailPreviewResponse previewDailyMail() {
        return mapper.toResponse(previews.forCurrentUser());
    }

    @PostMapping("/test-mail")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "sendTestMail", summary = "Send a test mail to the signed-in user",
            description = "With the saved settings, in the user's language; answers when the mail server has answered, "
                    + "after at most 25 seconds. 422 with the kind of the failure: MAIL_NOT_CONFIGURED, "
                    + "MAIL_ADDRESS_MISSING (the user has none), MAIL_SERVER_UNREACHABLE, MAIL_ENCRYPTION_FAILED, "
                    + "MAIL_AUTHENTICATION_FAILED, MAIL_SENDER_REFUSED, MAIL_RECIPIENT_REFUSED, "
                    + "MAIL_TEMPORARILY_REFUSED, MAIL_TIMEOUT or MAIL_NOT_SENT.")
    public TestMailResponse sendTestMail() {
        return new TestMailResponse(testMails.sendToCurrentUser());
    }
}
