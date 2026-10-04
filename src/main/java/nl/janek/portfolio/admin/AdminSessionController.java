package nl.janek.portfolio.admin;

import java.security.Principal;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminSessionController {
    @GetMapping("/api/admin/csrf")
    public Map<String, String> csrf(CsrfToken token, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @GetMapping("/api/admin/session")
    public Map<String, String> session(Principal principal) {
        return Map.of("username", principal.getName());
    }
}
