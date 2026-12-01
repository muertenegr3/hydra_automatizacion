package com.automate.Hydra.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class ReporteHash {

    private ReporteHash() {
    }

    public static String sha256(String valor) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("El valor a hashear es obligatorio");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(valor.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("No se pudo calcular el hash SHA-256", ex);
        }
    }
}
