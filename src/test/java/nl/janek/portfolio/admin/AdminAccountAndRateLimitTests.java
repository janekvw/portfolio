package nl.janek.portfolio.admin;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import static org.assertj.core.api.Assertions.*;

class AdminAccountAndRateLimitTests {
    @Test
    void unconfiguredPasswordDoesNotCreateAnAccount() {
        var accounts = new AdminSecurity().adminAccount("owner", "");
        assertThatThrownBy(() -> accounts.loadUserByUsername("owner"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void rejectsShortPasswordsAndHashesConfiguredPassword() {
        assertThatThrownBy(() -> new AdminSecurity().adminAccount("owner", "1234567"))
                .isInstanceOf(IllegalArgumentException.class);
        var user = new AdminSecurity().adminAccount("owner", "12345678").loadUserByUsername("owner");
        assertThat(user.getPassword()).startsWith("{bcrypt}").doesNotContain("12345678");
    }

    @Test
    void limitsLoginAttemptsWithoutTrustingForwardedHeaders() throws Exception {
        var filter = new AdminLoginRateLimitFilter();
        for (int attempt = 0; attempt < 11; attempt++) {
            var request = new MockHttpServletRequest("POST", "/api/admin/login");
            request.setServletPath("/api/admin/login");
            request.setRemoteAddr("127.0.0.1");
            request.addHeader("X-Forwarded-For", "spoof-" + attempt);
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(attempt < 10 ? 200 : 429);
            if (attempt == 10) assertThat(Long.parseLong(response.getHeader("Retry-After"))).isBetween(1L, 900L);
        }
        var publicRequest = new MockHttpServletRequest("GET", "/api/projects");
        publicRequest.setServletPath("/api/projects");
        var publicResponse = new MockHttpServletResponse();
        filter.doFilter(publicRequest, publicResponse, new MockFilterChain());
        assertThat(publicResponse.getStatus()).isEqualTo(200);
    }
}
