package com.automate.Hydra.security;

import com.automate.Hydra.service.JwtService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiKeyFilterTest {

    private static final String SECRETO = "0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String API_KEY = "clave-de-prueba";

    private final JwtService jwt = new JwtService(SECRETO, 15);

    @Test
    void sinCredencialesResponde401() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter(API_KEY, true, jwt);
        MockHttpServletRequest request = request("/api/automation/dashboard");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean continuo = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, cadena(continuo));

        assertFalse(continuo.get());
        assertEquals(401, response.getStatus());
    }

    @Test
    void aceptaApiKeyEnModoTransicion() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter(API_KEY, true, jwt);
        MockHttpServletRequest request = request("/api/automation/dashboard");
        request.addHeader("X-API-Key", API_KEY);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean continuo = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, cadena(continuo));

        assertTrue(continuo.get());
        assertEquals("API_KEY", request.getAttribute("authType"));
    }

    @Test
    void aceptaJwtValido() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter(API_KEY, true, jwt);
        MockHttpServletRequest request = request("/api/automation/dashboard");
        request.addHeader("Authorization", "Bearer " + jwt.emitir().accessToken());
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean continuo = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, cadena(continuo));

        assertTrue(continuo.get());
        assertEquals("JWT", request.getAttribute("authType"));
        assertEquals(JwtService.ROLE, request.getAttribute("authRole"));
    }

    @Test
    void jwtInvalidoNoSeSalvaConApiKey() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter(API_KEY, true, jwt);
        MockHttpServletRequest request = request("/api/automation/dashboard");
        request.addHeader("Authorization", "Bearer token-basura");
        request.addHeader("X-API-Key", API_KEY);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean continuo = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, cadena(continuo));

        assertFalse(continuo.get());
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("Token JWT invalido o expirado"));
    }

    @Test
    void sinModoTransicionLaApiKeyYaNoAlcanza() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter(API_KEY, false, jwt);
        MockHttpServletRequest request = request("/api/automation/dashboard");
        request.addHeader("X-API-Key", API_KEY);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean continuo = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, cadena(continuo));

        assertFalse(continuo.get());
        assertEquals(401, response.getStatus());
    }

    @Test
    void endpointTokenExigeApiKey() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter(API_KEY, true, jwt);

        MockHttpServletRequest sinClave = request("/api/automation/auth/token");
        MockHttpServletResponse respSin = new MockHttpServletResponse();
        AtomicBoolean continuoSin = new AtomicBoolean(false);
        filter.doFilterInternal(sinClave, respSin, cadena(continuoSin));
        assertFalse(continuoSin.get());
        assertEquals(401, respSin.getStatus());

        MockHttpServletRequest conClave = request("/api/automation/auth/token");
        conClave.addHeader("X-API-Key", API_KEY);
        MockHttpServletResponse respCon = new MockHttpServletResponse();
        AtomicBoolean continuoCon = new AtomicBoolean(false);
        filter.doFilterInternal(conClave, respCon, cadena(continuoCon));
        assertTrue(continuoCon.get());
    }

    private MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        return request;
    }

    private FilterChain cadena(AtomicBoolean continuo) {
        return (req, res) -> continuo.set(true);
    }
}
