package com.automate.Hydra.service;

import com.automate.Hydra.dto.AuthTokenResponse;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * Emisor y validador JWT propio de la API de automatización.
 *
 * Alcance deliberadamente acotado a este servicio: los tokens representan
 * al cliente de automatización (Electron) después de intercambiar la
 * API key existente. No son tokens de usuario (paciente/empleado); para
 * eso se necesita el emisor central en hydra-arm-security.
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    public static final String ISSUER = "hydra-automatizacion";
    public static final String SUBJECT = "hydra-automation-client";
    public static final String ROLE = "AUTOMATION_CLIENT";
    public static final String TIPO_ACCESS = "access";

    private final SecretKey key;
    private final long accessMinutes;

    public JwtService(
            @Value("${hydra.jwt.secret:}") String secret,
            @Value("${hydra.jwt.access-minutes:15}") long accessMinutes) {
        this.key = crearClave(secret);
        this.accessMinutes = Math.max(1, accessMinutes);
    }

    public boolean disponible() {
        return key != null;
    }

    public AuthTokenResponse emitir() {
        if (key == null) {
            throw new IllegalStateException("JWT no configurado en el servidor");
        }

        Instant ahora = Instant.now();
        Instant expira = ahora.plusSeconds(accessMinutes * 60);

        String token = Jwts.builder()
                .issuer(ISSUER)
                .subject(SUBJECT)
                .claim("role", ROLE)
                .claim("typ", TIPO_ACCESS)
                .issuedAt(Date.from(ahora))
                .expiration(Date.from(expira))
                .id(UUID.randomUUID().toString())
                .signWith(key)
                .compact();

        return new AuthTokenResponse(token, "Bearer", accessMinutes * 60, ROLE);
    }

    public JwtClaims validar(String token) {
        if (key == null) {
            throw new IllegalStateException("JWT no configurado en el servidor");
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Token JWT ausente");
        }

        Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(ISSUER)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        if (!TIPO_ACCESS.equals(claims.get("typ", String.class))) {
            throw new IllegalArgumentException("Tipo de token inválido");
        }

        return new JwtClaims(
                claims.getSubject(),
                claims.get("role", String.class),
                claims.getExpiration() == null ? null : claims.getExpiration().toInstant());
    }

    private SecretKey crearClave(String secret) {
        if (secret == null || secret.isBlank()) {
            log.warn("JWT_SECRET no está configurado; el intercambio por JWT responderá 503");
            return null;
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            log.error("JWT_SECRET es demasiado corto (mínimo 32 caracteres); JWT deshabilitado");
            return null;
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    public record JwtClaims(String subject, String role, Instant expiresAt) {
    }
}
