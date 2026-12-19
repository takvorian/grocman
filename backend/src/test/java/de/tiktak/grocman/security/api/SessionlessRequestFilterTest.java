package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/** Q-SEC-2, Q-SEC-3: requests of the stateless chain never see, create or change a web session. */
class SessionlessRequestFilterTest {

    @Test
    void sessionOfTheCookie_isHidden() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(new MockHttpSession());
        request.setRequestedSessionId("from-cookie");
        request.setRequestedSessionIdValid(true);
        request.setRequestedSessionIdFromCookie(true);
        MockFilterChain chain = new MockFilterChain();

        new SessionlessRequestFilter().doFilter(request, new MockHttpServletResponse(), chain);

        HttpServletRequest seen = (HttpServletRequest) chain.getRequest();
        assertThat(seen.getSession(false)).isNull();
        assertThat(seen.getRequestedSessionId()).isNull();
        assertThat(seen.isRequestedSessionIdValid()).isFalse();
        assertThat(seen.isRequestedSessionIdFromCookie()).isFalse();
        assertThat(seen.isRequestedSessionIdFromURL()).isFalse();
        assertThatThrownBy(seen::getSession).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> seen.getSession(true)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(seen::changeSessionId).isInstanceOf(IllegalStateException.class);
    }
}
