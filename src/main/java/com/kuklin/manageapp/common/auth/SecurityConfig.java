package com.kuklin.manageapp.common.auth;

import com.kuklin.manageapp.common.web.security.DomainUrlFilter;
import com.kuklin.manageapp.common.web.security.RequestSizeLimitFilter;
import com.kuklin.manageapp.common.auth.security.TelegramAuthFilter;
import com.kuklin.manageapp.common.auth.security.CustomUserDetailsService;
import com.kuklin.manageapp.common.auth.security.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
@Slf4j
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;
    private final DomainUrlFilter domainUrlFilter;
    private final TelegramAuthFilter telegramAuthFilter;
    private final RequestSizeLimitFilter requestSizeLimitFilter;
    private final CustomUserDetailsService userDetailsService;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))

                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                .authorizeHttpRequests(auth -> auth
                        // Публичные пути
                        // Реальные публичные страницы сайта (kuklin.dev) и калорийного бота (zefir.fit) —
                        .requestMatchers(
                                "/auth/register", "/auth/login", "/auth/telegram",
                                "/error", "/favicon.ico",
                                "/swagger-ui/**", "/v3/api-docs/**",
                                "/", "/resume", "/freelance", "/pomidorotimer", "/hhbot/skills",
                                "/calorie", "/calorie/landing/**", "/calorie/instruction", "/calorie/privacy", "/calorie/terms",
                                "/calorie/utm-form", "/calorie/utm/ownertypes",
                                "/assets/**", "/images/**").permitAll()
                        // API бота курения — личный инструмент без логинов, авторизации нет намеренно
                        .requestMatchers("/nicotine/**").permitAll()
                        // API авиабота для виджета: авторизация личным токеном X-Avia-Token в самом контроллере
                        .requestMatchers("/avia/**").permitAll()
                        // Конвейер роликов для Пульта и Claude: ключ X-Video-Token проверяет сам контроллер
                        .requestMatchers("/video/**").permitAll()
                        // Healthcheck Railway и внешнего мониторинга — только UP/DOWN, без деталей.
                        // Остальной Actuator (метрики пула БД, потоков) — карта внутренностей, только ADMIN
                        .requestMatchers(DomainUrlFilter.HEALTH_PATH).permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        // Тестовые html-страницы (static/auth/* и Thymeleaf-шаблоны из WebController) —
                        // временно оставлены в коде, но доступны только ROLE_ADMIN.
                        .requestMatchers(
                                "/auth", "/login", "/register", "/dashboard",
                                "/auth/*.html", "/auth/*.css").hasRole("ADMIN")
                        .requestMatchers("/auth/dev/whoami").authenticated()
                        .requestMatchers("/auth/dev/roles/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            log.warn("[AUTH_ENTRY_POINT] {} {} -> {}", request.getMethod(), request.getRequestURI(), authException.toString());
                            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, authException.getMessage());
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            log.warn("[ACCESS_DENIED] {} {} -> {}", request.getMethod(), request.getRequestURI(), accessDeniedException.toString());
                            response.sendError(HttpServletResponse.SC_FORBIDDEN, accessDeniedException.getMessage());
                        })
                )

                // Порядок фильтров очень важен!
                .addFilterBefore(domainUrlFilter, UsernamePasswordAuthenticationFilter.class)
                // После CorsFilter: ответ 413 должен уйти с CORS-заголовками, иначе фронт увидит «сетевую ошибку»
                .addFilterBefore(requestSizeLimitFilter, DomainUrlFilter.class)
                .addFilterAfter(telegramAuthFilter, DomainUrlFilter.class)
                .addFilterAfter(jwtFilter, TelegramAuthFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        // Любой origin, но без credentials: вход только заголовками (x-tg-init-data, Authorization),
        // браузер сам их не подставляет — чужой сайт не сможет вызвать API от имени пользователя.
        // С allowCredentials(true) и "*" браузер слал бы куки на любой origin.
        configuration.setAllowedOriginPatterns(List.of("*"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("x-tg-init-data", "X-TG-INIT-DATA", "Content-Type", "Authorization"));
        configuration.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public FilterRegistrationBean<DomainUrlFilter> domainUrlFilterRegistration(DomainUrlFilter filter) {
        FilterRegistrationBean<DomainUrlFilter> reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }

    @Bean
    public FilterRegistrationBean<TelegramAuthFilter> telegramAuthFilterRegistration(TelegramAuthFilter filter) {
        FilterRegistrationBean<TelegramAuthFilter> reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }

    @Bean
    public FilterRegistrationBean<RequestSizeLimitFilter> requestSizeLimitFilterRegistration(RequestSizeLimitFilter filter) {
        FilterRegistrationBean<RequestSizeLimitFilter> reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }

    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtAuthenticationFilterRegistration(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }
}
