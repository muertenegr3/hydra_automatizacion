package com.automate.Hydra.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/**
 * Acceso a Supabase Storage mediante su API S3 compatible.
 *
 * Esta clase no se conecta a PostgreSQL: solo sube, verifica y descarga
 * objetos del bucket configurado.
 */
@Service
public class ReportStorageService {

    private static final Logger log = LoggerFactory.getLogger(ReportStorageService.class);

    private final S3Client s3Client;
    private final String bucket;
    private final boolean configurado;

    public ReportStorageService(
            @Value("${supabase.s3.endpoint:}") String endpoint,
            @Value("${supabase.s3.region:us-west-2}") String region,
            @Value("${supabase.s3.access-key:}") String accessKey,
            @Value("${supabase.s3.secret-key:}") String secretKey,
            @Value("${supabase.bucket:Pacientes}") String bucket) {

        this.bucket = bucket == null || bucket.isBlank() ? "Pacientes" : bucket.trim();
        this.configurado = tieneTexto(endpoint)
                && tieneTexto(accessKey)
                && tieneTexto(secretKey);

        if (!configurado) {
            this.s3Client = null;
            log.warn("Supabase Storage no está configurado. "
                    + "Los reportes automáticos no podrán subirse ni descargarse.");
            return;
        }

        String regionSegura = tieneTexto(region) ? region.trim() : "us-west-2";

        this.s3Client = S3Client.builder()
                .endpointOverride(URI.create(endpoint.trim()))
                .region(Region.of(regionSegura))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey.trim(), secretKey.trim())))
                .forcePathStyle(true)
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallTimeout(Duration.ofSeconds(30))
                        .apiCallAttemptTimeout(Duration.ofSeconds(30))
                        .build())
                .build();
    }

    public boolean configurado() {
        return configurado;
    }

    public void subir(String key, byte[] contenido, String contentType) {
        validarConfiguracion();
        if (contenido == null) {
            throw new IllegalArgumentException("El contenido del reporte no puede ser nulo");
        }

        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(contentType)
                        .build(),
                RequestBody.fromBytes(contenido));
    }

    public byte[] descargar(String key) {
        validarConfiguracion();
        return s3Client.getObjectAsBytes(
                GetObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .build())
                .asByteArray();
    }

    public Optional<byte[]> descargarOpcional(String key) {
        if (!configurado()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(descargar(key));
        } catch (NoSuchKeyException ex) {
            return Optional.empty();
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return Optional.empty();
            }
            throw ex;
        } catch (IllegalStateException ex) {
            return Optional.empty();
        }
    }

    public boolean existe(String key) {
        if (!configurado) {
            return false;
        }

        try {
            s3Client.headObject(
                    HeadObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .build());
            return true;
        } catch (NoSuchKeyException ex) {
            return false;
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return false;
            }
            throw ex;
        }
    }

    /** Verifica que el bucket sea accesible; usado por el health profundo. */
    public void ping() {
        validarConfiguracion();
        s3Client.headBucket(
                HeadBucketRequest.builder()
                        .bucket(bucket)
                        .build());
    }

    @PreDestroy
    public void cerrar() {
        if (s3Client != null) {
            s3Client.close();
        }
    }

    private void validarConfiguracion() {
        if (!configurado) {
            throw new IllegalStateException(
                    "Supabase Storage no está configurado. Revise SUPABASE_S3_*");
        }
    }

    private boolean tieneTexto(String valor) {
        return valor != null && !valor.isBlank();
    }
}
