package nl.janek.portfolio.contact;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class ContactProtectionTests {
    @Test
    void limitsAttemptsIndependentlyAndAllowsAgainAfterExpiry() {
        Clock clock = mock(Clock.class);
        when(clock.millis()).thenReturn(0L);
        var filter = new ContactRateLimitFilter(clock);
        for (int i = 0; i < 5; i++) assertThat(filter.retryAfter("a")).isZero();
        assertThat(filter.retryAfter("a")).isEqualTo(900);
        assertThat(filter.retryAfter("b")).isZero();
        when(clock.millis()).thenReturn(900000L);
        assertThat(filter.retryAfter("a")).isZero();
    }

    @Test
    void returns429AndIgnoresSpoofedForwardedHeaders() throws Exception {
        var filter = new ContactRateLimitFilter(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        for (int i = 0; i < 6; i++) {
            var request = new MockHttpServletRequest("POST", "/api/contact");
            request.setServletPath("/api/contact");
            request.setRemoteAddr("127.0.0.1");
            request.addHeader("X-Forwarded-For", "spoof-" + i);
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(i < 5 ? 200 : 429);
            if (i == 5) assertThat(response.getHeader("Retry-After")).isEqualTo("900");
        }
    }

    @Test
    void verifiesWithProviderAndRejectsInvalidTokenAndWrongHostname() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var captcha = new ContactCaptcha("secret", "example.com", builder);
        server.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
                .andExpect(content().string("secret=secret&response=token"))
                .andRespond(withSuccess("{\"success\":true,\"hostname\":\"example.com\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
                .andRespond(withSuccess("{\"success\":false}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
                .andRespond(withSuccess("{\"success\":true,\"hostname\":\"evil.example\"}", MediaType.APPLICATION_JSON));
        assertThat(captcha.verify("token")).isTrue();
        assertThat(captcha.verify("expired-or-reused")).isFalse();
        assertThat(captcha.verify("wrong-host")).isFalse();
        server.verify();
    }

    @Test
    void failsClosedOnProviderErrorAndMissingConfiguration() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var captcha = new ContactCaptcha("secret", "", builder);
        server.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
                .andRespond(withServerError());
        assertThatThrownBy(() -> captcha.verify("token")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> new ContactCaptcha("", "").verify("token"))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(captcha.verify("")).isFalse();
        server.verify();
    }
}
