package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.UserAccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Optional;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.DeferredSecurityContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * Security context from the web session: the session holds only the user id; user and permissions are loaded from the
 * database on first use in every request, so deactivating a user or changing a role takes effect with the next
 * request. A session of a deleted or deactivated user is ended (401).
 *
 * <p>Saving does nothing: only {@link WebSessions#start} binds a session to a user, after a successful sign-in.
 */
@Component
public class SessionUserContextRepository implements SecurityContextRepository {

    private final UserAccountService accounts;

    public SessionUserContextRepository(UserAccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public DeferredSecurityContext loadDeferredContext(HttpServletRequest request) {
        return new LazyContext(() -> load(request));
    }

    /** Still called by Spring Security's test support; same result as {@link #loadDeferredContext}. */
    @Override
    @SuppressWarnings("deprecation")
    public SecurityContext loadContext(HttpRequestResponseHolder holder) {
        return loadDeferredContext(holder.getRequest()).get();
    }

    @Override
    public void saveContext(SecurityContext context, HttpServletRequest request, HttpServletResponse response) {
        // Sessions are bound to a user only by WebSessions.start (sign-in); nothing else is stored.
    }

    @Override
    public boolean containsContext(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && WebSessions.userId(session).isPresent();
    }

    private @Nullable SecurityContext load(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Optional<Long> userId = session == null ? Optional.empty() : WebSessions.userId(session);
        if (userId.isEmpty()) {
            return null;
        }
        Optional<AuthenticatedUser> user = accounts.findActiveUser(userId.get());
        if (user.isEmpty()) {
            session.invalidate();
            return null;
        }
        SecurityContext context = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user.get(), null,
                user.get().authorities()));
        return context;
    }

    /** Loads once, on first access; an empty context when there is no signed-in user. */
    private static final class LazyContext implements DeferredSecurityContext {

        private final Supplier<@Nullable SecurityContext> loader;
        private @Nullable SecurityContext context;
        private boolean generated;

        LazyContext(Supplier<@Nullable SecurityContext> loader) {
            this.loader = loader;
        }

        @Override
        public SecurityContext get() {
            if (context == null) {
                context = loader.get();
                if (context == null) {
                    generated = true;
                    context = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
                }
            }
            return context;
        }

        @Override
        public boolean isGenerated() {
            get();
            return generated;
        }
    }
}
