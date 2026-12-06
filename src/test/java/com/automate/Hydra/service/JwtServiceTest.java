package com.automate.Hydra.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static final String SECRETO = "0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    void emiteYValidaTokenDeAcceso() {
        JwtService service = new JwtService(SECRETO, 15);

        var emitido = service.emitir();
        var claims = service.validar(emitido.accessToken());

        assertTrue(service.disponible());
        assertEquals("Bearer", emitido.tokenType());
        assertEquals(900, emitido.expiresIn());
        assertEquals(JwtService.ROLE, emitido.role());
        assertEquals(JwtService.SUBJECT, claims.subject());
        assertEquals(JwtService.ROLE, claims.role());
        assertNotNull(claims.expiresAt());
    }

    @Test
    void rechazaTokenAlteradoYTokenConOtroSecreto() {
        JwtService service = new JwtService(SECRETO, 15);
        JwtService otro = new JwtService(
                "fedcba9876543210fedcba9876543210fedcba9876543210", 15);
        String token = service.emitir().accessToken();

        char[] alterado = token.toCharArray();
        int indice = alterado.length - 5;
        alterado[indice] = alterado[indice] == 'A' ? 'B' : 'A';
        assertThrows(RuntimeException.class,
                () -> service.validar(new String(alterado)));
        assertThrows(RuntimeException.class, () -> otro.validar(token));
        assertThrows(RuntimeException.class, () -> service.validar("no-es-un-jwt"));
    }

    @Test
    void sinSecretoQuedaDeshabilitado() {
        JwtService service = new JwtService("", 15);

        assertFalse(service.disponible());
        assertThrows(IllegalStateException.class, service::emitir);
    }
}
