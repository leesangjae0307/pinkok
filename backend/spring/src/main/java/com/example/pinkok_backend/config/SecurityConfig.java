package com.example.pinkok_backend.config;

import com.example.pinkok_backend.jwt.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/auth/signup", "/auth/login", "/auth/refresh", "/auth/logout", "/auth/social/**", "/auth/password-reset/**", "/auth/email/**").permitAll()
                        // 가입 화면의 이메일·아이디 중복 확인 (가입 전이라 토큰이 없다)
                        .requestMatchers(HttpMethod.GET, "/auth/check-email", "/auth/check-username").permitAll()
                        .requestMatchers(HttpMethod.GET, "/avatars", "/avatars/**").permitAll()
                        // 업로드된 파일은 파일명이 랜덤이라 URL 자체가 사실상 비공개 키 역할을 한다.
                        // 앱에서 이미지 띄울 때마다 토큰을 붙이지 않아도 되도록 조회(GET)만 공개한다.
                        // 업로드(POST)는 여전히 인증 필요 (anyRequest().authenticated() 에 걸림).
                        .requestMatchers(HttpMethod.GET, "/files/**").permitAll()
                        // 앱 기본 이미지(아바타 6종 등). 회원가입 화면에서도 보여야 해서 로그인 없이 연다.
                        .requestMatchers(HttpMethod.GET, "/images/**").permitAll()
                        // PinLog 배경음악 미리듣기 파일 (static/bgm)
                        .requestMatchers(HttpMethod.GET, "/bgm/**").permitAll()
                        // Spring Boot가 에러를 /error 로 forward 할 때도 시큐리티 필터를 다시 타는데,
                        // 이 줄이 없으면 실제 에러(404, 400 등)가 전부 401로 둔갑해서 원인을 알 수 없다.
                        .requestMatchers("/error").permitAll()
                        // Swagger - 프론트에 API 명세를 공유하는 용도라 인증 없이 열어둔다.
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex.authenticationEntryPoint(unauthorizedEntryPoint()))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private AuthenticationEntryPoint unauthorizedEntryPoint() {
        return new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of("*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("Authorization"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
