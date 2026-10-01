package nl.janek.portfolio.contact;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

@Service
public class ContactCaptcha {
    private final RestClient client;
    private final String secret;
    private final String hostname;

    @org.springframework.beans.factory.annotation.Autowired
    public ContactCaptcha(@Value("${contact.captcha.secret}") String secret,
            @Value("${contact.captcha.hostname}") String hostname) {
        this(secret, hostname, clientBuilder());
    }

    ContactCaptcha(String secret, String hostname, RestClient.Builder builder) {
        this.secret = secret;
        this.hostname = hostname;
        this.client = builder.baseUrl("https://challenges.cloudflare.com").build();
    }

    private static RestClient.Builder clientBuilder() {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory);
    }

    public boolean verify(String token) {
        if (secret.isBlank()) throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Verification unavailable");
        if (token == null || token.isBlank() || token.length() > 2048) return false;
        var form = new LinkedMultiValueMap<String, String>();
        form.add("secret", secret);
        form.add("response", token);
        try {
            Verification result = client.post().uri("/turnstile/v0/siteverify")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                    .retrieve().body(Verification.class);
            return result != null && result.success()
                    && (hostname.isBlank() || hostname.equals(result.hostname()));
        } catch (RestClientException exception) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Verification unavailable");
        }
    }

    record Verification(boolean success, String hostname) { }
}
