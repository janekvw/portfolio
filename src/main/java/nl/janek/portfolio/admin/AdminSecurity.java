package nl.janek.portfolio.admin;

import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AdminSecurity {
  @Bean
  UserDetailsService adminAccount(
      @Value("${admin.username:janek}") String username,
      @Value("${admin.password:}") String password) {
    var accounts = new InMemoryUserDetailsManager();
    // An unconfigured CMS stays locked; never create a default password.
    if (!password.isBlank()) {
      if (password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
        throw new IllegalArgumentException(
            "Admin password must contain at least 8 characters and at most 72 UTF-8 bytes.");
      }
      accounts.createUser(
          User.withUsername(username)
              .password("{bcrypt}" + new BCryptPasswordEncoder().encode(password))
              .roles("ADMIN")
              .build());
    }
    return accounts;
  }

  @Bean
  SecurityFilterChain websiteSecurity(HttpSecurity http) throws Exception {
    return http.authorizeHttpRequests(
            auth ->
                auth.requestMatchers("/api/admin/csrf", "/api/admin/login")
                    .permitAll()
                    .requestMatchers("/api/admin/**")
                    .hasRole("ADMIN")
                    .anyRequest()
                    .permitAll())
        // Anonymous visitor endpoints; contact and guestbook have their own bot protection.
        .csrf(
            csrf ->
                csrf.ignoringRequestMatchers(
                    "/api/contact",
                    "/api/guestbook",
                    "/api/reads/**",
                    "/api/reactions/**",
                    "/api/howls",
                    "/api/canvas/pixels",
                    "/api/game/runs",
                    "/api/game/scores",
                    "/api/chat"))
        .requestCache(cache -> cache.disable())
        .addFilterBefore(
            new AdminLoginRateLimitFilter(), UsernamePasswordAuthenticationFilter.class)
        .formLogin(
            login ->
                login
                    .loginPage("/admin/login")
                    .loginProcessingUrl("/api/admin/login")
                    .successHandler((request, response, authentication) -> response.setStatus(204))
                    .failureHandler((request, response, exception) -> response.setStatus(401)))
        .logout(
            logout ->
                logout
                    .logoutUrl("/api/admin/logout")
                    .logoutSuccessHandler(
                        (request, response, authentication) -> response.setStatus(204)))
        .exceptionHandling(
            errors ->
                errors
                    .authenticationEntryPoint(
                        (request, response, exception) -> response.setStatus(401))
                    .accessDeniedHandler((request, response, exception) -> response.setStatus(403)))
        .build();
  }
}
