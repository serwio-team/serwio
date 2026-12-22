package serwio.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import serwio.account.repository.UserAccountRepository;
import serwio.security.AccountStatusFilter;
import serwio.security.LoginHandlers;

@Configuration(proxyBeanMethods = false)
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, LoginHandlers loginHandlers,
                                            UserAccountRepository accounts) throws Exception {
        return http
                .addFilterBefore(new AccountStatusFilter(accounts), AuthorizationFilter.class)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.POST, "/api/auth/register/owner").permitAll()
                        .requestMatchers("/api/csrf").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/qr-codes/*")
                                .hasAnyRole("ASSET_OWNER", "SERVICE_COMPANY", "TECHNICIAN")
                        .requestMatchers(HttpMethod.POST, "/api/qr-codes/*/confirm", "/api/qr-codes/*/replace")
                                .hasRole("TECHNICIAN")
                        .requestMatchers(HttpMethod.POST, "/api/service-orders").hasRole("ASSET_OWNER")
                        .requestMatchers(HttpMethod.POST, "/api/service-orders/*/cancel", "/api/service-orders/*/close")
                                .hasRole("SERVICE_COMPANY")
                        .requestMatchers(HttpMethod.GET, "/api/service-orders/*/assignment")
                                .hasRole("SERVICE_COMPANY")
                        .requestMatchers(HttpMethod.PUT, "/api/service-orders/*/assignment")
                                .hasRole("SERVICE_COMPANY")
                        .requestMatchers(HttpMethod.GET, "/api/service-orders/*/visits/candidates")
                                .hasAnyRole("SERVICE_COMPANY", "TECHNICIAN")
                        .requestMatchers(HttpMethod.GET, "/api/service-orders/*/visits")
                                .hasAnyRole("ASSET_OWNER", "SERVICE_COMPANY", "TECHNICIAN")
                        .requestMatchers(HttpMethod.POST, "/api/service-orders/*/visits")
                                .hasRole("TECHNICIAN")
                        .requestMatchers(HttpMethod.POST, "/api/service-orders/*/visits/*/cancel")
                                .hasRole("SERVICE_COMPANY")
                        .requestMatchers(HttpMethod.PUT, "/api/service-orders/*/visits/*/staffing")
                                .hasRole("SERVICE_COMPANY")
                        .requestMatchers(HttpMethod.POST, "/api/service-orders/*/visits/*/proposals")
                                .hasRole("TECHNICIAN")
                        .requestMatchers(HttpMethod.POST, "/api/service-orders/*/visits/*/start",
                                "/api/service-orders/*/visits/*/complete").hasRole("TECHNICIAN")
                        .requestMatchers(HttpMethod.POST, "/api/service-orders/*/visits/*/proposals/*/counter",
                                "/api/service-orders/*/visits/*/proposals/*/reject",
                                "/api/service-orders/*/visits/*/proposals/*/accept")
                                .hasAnyRole("ASSET_OWNER", "TECHNICIAN")
                        .requestMatchers(HttpMethod.GET, "/api/service-orders/*/report")
                                .hasAnyRole("ASSET_OWNER", "SERVICE_COMPANY", "TECHNICIAN")
                        .requestMatchers(HttpMethod.PUT, "/api/service-orders/*/report").hasRole("TECHNICIAN")
                        .requestMatchers(HttpMethod.PUT, "/api/service-orders/*/report/author").hasRole("SERVICE_COMPANY")
                        .requestMatchers(HttpMethod.POST, "/api/service-orders/*/report/finalize")
                                .hasRole("TECHNICIAN")
                        .requestMatchers(HttpMethod.GET, "/api/service-orders", "/api/service-orders/*")
                                .hasAnyRole("ASSET_OWNER", "SERVICE_COMPANY", "TECHNICIAN")
                        .requestMatchers("/api/service-orders", "/api/service-orders/**").denyAll()
                        .requestMatchers("/api", "/api/users/me", "/api/users/me/password").authenticated()
                        .requestMatchers("/api/owners/me").hasRole("ASSET_OWNER")
                        .requestMatchers(HttpMethod.POST, "/api/service-objects/*/qr-replacement-requests").hasRole("ASSET_OWNER")
                        .requestMatchers(HttpMethod.GET, "/api/service-objects/*/qr-history")
                                .hasAnyRole("SERVICE_COMPANY", "TECHNICIAN")
                        .requestMatchers("/api/technicians/me").hasRole("TECHNICIAN")
                        .requestMatchers("/api/companies/me", "/api/companies/me/summary", "/api/branches",
                                "/api/branches/**", "/api/technicians", "/api/technicians/**")
                                .hasRole("SERVICE_COMPANY")
                        .requestMatchers(HttpMethod.GET, "/api/service-objects/*/panel")
                                .hasAnyRole("SERVICE_COMPANY", "TECHNICIAN")
                        .requestMatchers("/api/locations", "/api/locations/**",
                                "/api/service-objects", "/api/service-objects/**").hasRole("ASSET_OWNER")
                        .anyRequest().authenticated())
                .requestCache(cache -> cache.disable())
                .formLogin(form -> form
                        .defaultSuccessUrl("/api", true)
                        .successHandler(loginHandlers::onSuccess)
                        .failureHandler(loginHandlers::onFailure)
                        .permitAll())
                .logout(Customizer.withDefaults())
                .exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        PathPatternRequestMatcher.withDefaults().matcher("/api/**")))
                .build();
    }
}
