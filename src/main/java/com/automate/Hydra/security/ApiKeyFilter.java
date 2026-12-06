package com.automate.Hydra.security;

import com.automate.Hydra.service.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Autenticación de la API de automatización.
 *
 * Orden de aceptación:
 * 1. `Authorization: Bearer <JWT>` válido, emitido por esta misma API.
 * 2. `X-API-Key` válida, solo si `hydra.automation.allow-api-key=true`
 *    (modo transición; el cliente Electron ya intercambia la API key
 *    por un JWT en `/api/automation/auth/token`).
 *
 * Si viene un Bearer, manda ese: un JWT inválido no se salva con la API key.
 * En desarrollo local, con la API key vacía y sin Bearer, se permite el paso
 * como antes; para emitir JWT sí se requiere JWT_SECRET.
 */
@Component
public class ApiKeyFilter extends OncePerRequestFilter {

    private static final String RUTA_TOKEN = "/api/automation/auth/token";

    private final String apiKey;
    private final boolean allowApiKey;
    private final JwtService jwtService;

    public ApiKeyFilter(
            @Value("${hydra.automation.api-key:}") String apiKey,
            @Value("${hydra.automation.allow-api-key:true}") boolean allowApiKey,
            JwtService jwtService) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.allowApiKey = allowApiKey;
        this.jwtService = jwtService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "OPTIONS".equalsIgnoreCase(request.getMethod())
                // Solo el health liviano es público; /health/deep exige autenticación.
                || "/api/automation/health".equals(request.getRequestURI())
                || request.getRequestURI().startsWith("/error");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        if (RUTA_TOKEN.equals(request.getRequestURI())) {
            if (apiKey.isBlank() || apiKey.equals(request.getHeader("X-API-Key"))) {
                marcar(request, "API_KEY", JwtService.ROLE);
                filterChain.doFilter(request, response);
            } else {
                responder(response, HttpServletResponse.SC_UNAUTHORIZED,
                        "API Key invalida o ausente");
            }
            return;
        }

        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            try {
                JwtService.JwtClaims claims = jwtService.validar(
                        authorization.substring("Bearer ".length()).trim());
                marcar(request, "JWT", claims.role());
                filterChain.doFilter(request, response);
            } catch (IllegalStateException ex) {
                responder(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        "JWT no configurado en el servidor");
            } catch (RuntimeException ex) {
                responder(response, HttpServletResponse.SC_UNAUTHORIZED,
                        "Token JWT invalido o expirado");
            }
            return;
        }

        if (allowApiKey && (apiKey.isBlank() || apiKey.equals(request.getHeader("X-API-Key")))) {
            marcar(request, "API_KEY", JwtService.ROLE);
            filterChain.doFilter(request, response);
            return;
        }

        responder(response, HttpServletResponse.SC_UNAUTHORIZED,
                "API Key invalida o ausente");
    }

    private void marcar(HttpServletRequest request, String tipo, String rol) {
        request.setAttribute("authType", tipo);
        request.setAttribute("authRole", rol);
    }

    private void responder(HttpServletResponse response, int status, String mensaje)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"error\":\"" + mensaje + "\"}");
    }
}
