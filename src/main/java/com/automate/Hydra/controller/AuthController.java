package com.automate.Hydra.controller;

import com.automate.Hydra.dto.AuthTokenResponse;
import com.automate.Hydra.service.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Intercambio de la API key existente por un JWT de corta duración.
 * El filtro exige la API key válida para llegar aquí; el cliente
 * (Electron) hace este intercambio una vez y luego usa Bearer.
 */
@RestController
@RequestMapping("/api/automation/auth")
public class AuthController {

    private final JwtService jwtService;

    public AuthController(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @PostMapping("/token")
    public ResponseEntity<?> token() {
        if (!jwtService.disponible()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "JWT no configurado en el servidor"));
        }
        return ResponseEntity.ok(jwtService.emitir());
    }
}
