# Hydra Automatización

API Spring Boot de solo lectura que entrega datos de BPM, SpO₂ y geolocalización al dashboard de Electron, genera reportes Excel/PDF separados y publica reportes PDF automáticos diarios en Supabase Storage.

## Variables de entorno

| Variable | Uso | Ejemplo |
|---|---|---|
| `AUTOMATION_API_KEY` | Clave compartida del cliente de automatización. Se usa solo para intercambiarla por un JWT en `POST /api/automation/auth/token`, y como respaldo en modo transición. Si queda vacía, la API no exige clave (solo desarrollo). | `una-clave-larga` |
| `JWT_SECRET` | Secreto HS256 para emitir y validar los JWT de esta API. Debe tener al menos 32 caracteres; sin él, el intercambio por JWT responde `503` y el cliente sigue usando la API key en transición. | `64-caracteres-aleatorios` |
| `AUTOMATION_JWT_MINUTES` | Duración del JWT de acceso, en minutos. | `15` |
| `AUTOMATION_ALLOW_API_KEY` | Si es `false`, los endpoints ya no aceptan `X-API-Key` directo y exigen Bearer JWT. | `true` |
| `HYDRA_CRUD_URL` | URL base de hydra-crud. | `https://hydra-crud.onrender.com` |
| `HYDRA_GEO_URL` | URL base de geolocalización. | `https://geolocalizaci-n-1.onrender.com` |
| `HYDRA_SECURITY_URL` | URL base del servicio de seguridad, usada para mostrar el RUN en los PDFs automáticos. Si falla, el reporte se genera con `RUN: No informado`. | `https://hydra-arm-security.onrender.com` |
| `AUTOMATION_REPORTS_ENABLED` | Activa el scheduler y la recuperación al iniciar. | `true` |
| `AUTOMATION_CATCHUP_DAYS` | Días recientes que la recuperación automática revisa al iniciar y en los jobs de las 02:00/04:00. Máximo según `max-days` (90). | `14` |
| `SUPABASE_S3_ENDPOINT` | Endpoint S3 de Supabase Storage. | `https://<proyecto>.supabase.co/storage/v1/s3` |
| `SUPABASE_S3_REGION` | Región del proyecto Supabase. | `us-west-2` |
| `SUPABASE_S3_ACCESS_KEY` | Access key de Storage. | `...` |
| `SUPABASE_S3_SECRET_KEY` | Secret key de Storage. | `...` |
| `SUPABASE_BUCKET` | Bucket donde se guardan los reportes. | `Pacientes` |
| `SUPABASE_REPORT_PREFIX` | Prefijo interno de los reportes. | `reportes` |
| `PORT` | Puerto HTTP. | `8080` |

Los reportes automáticos no usan JDBC ni escriben en PostgreSQL: solo usan el bucket de Supabase Storage.

## Ejecutar localmente

Requiere JDK 17 o superior.

```powershell
$env:AUTOMATION_API_KEY = "una-clave-larga"
$env:JWT_SECRET = "una-clave-larga-de-al-menos-32-caracteres"
.\mvnw.cmd spring-boot:run
```

También se puede ejecutar el JAR:

```powershell
.\mvnw.cmd -DskipTests package
java -jar target/Hydra-0.0.1-SNAPSHOT.jar
```

Si no se van a probar los reportes automáticos localmente, usar
`AUTOMATION_REPORTS_ENABLED=false`.

## Docker y Render

El repositorio incluye un `Dockerfile` multi-stage. En Render crear un
**Web Service** de tipo Docker:

- Health check path: `/api/automation/health`
- Instancia always-on: el scheduler no funciona si Render duerme el servicio.
- Una sola instancia: varias instancias ejecutarían el mismo job diario.
- Variables: las de la tabla anterior, especialmente `AUTOMATION_API_KEY`,
  `HYDRA_CRUD_URL`, `HYDRA_GEO_URL`, `HYDRA_SECURITY_URL` y las
  `SUPABASE_S3_*`.
- Puerto: Render inyecta `PORT`; la aplicación ya lo respeta.

Para construir y probar la imagen localmente:

```powershell
docker build -t hydra-automatizacion .
docker run --rm -p 8080:8080 `
  -e AUTOMATION_API_KEY="una-clave-larga" `
  -e AUTOMATION_REPORTS_ENABLED="false" `
  hydra-automatizacion
```

## Endpoints

Todos los endpoints, excepto `GET /api/automation/health`, requieren autenticación cuando `AUTOMATION_API_KEY` está configurada: un JWT Bearer válido emitido por esta misma API, o —solo en modo transición (`AUTOMATION_ALLOW_API_KEY=true`, valor por defecto)— la `X-API-Key` directa.

- `POST /api/automation/auth/token` — intercambia la `X-API-Key` configurada por un JWT Bearer de corta duración (15 minutos por defecto). Requiere el header `X-API-Key` y `JWT_SECRET` configurado en el servidor.
- `GET /api/automation/health` — chequeo liviano del proceso, usado por Render.
- `GET /api/automation/health/deep` — chequeo profundo y protegido de CRUD, BPM, geolocalización, seguridad y Supabase Storage. Responde `503` si cae una dependencia crítica y `200` con estado `DEGRADED` si solo cae seguridad.
- `GET /api/automation/dashboard?runP=...&desde=YYYY-MM-DD&hasta=YYYY-MM-DD`
- `GET /api/automation/reportes/preview?runP=...&desde=YYYY-MM-DD&hasta=YYYY-MM-DD`
- `GET /api/automation/reportes/bpm/excel?runP=...&desde=...&hasta=...`
- `GET /api/automation/reportes/bpm/pdf?runP=...&desde=...&hasta=...`
- `GET /api/automation/reportes/geolocalizacion/excel?runP=...&desde=...&hasta=...`
- `GET /api/automation/reportes/geolocalizacion/pdf?runP=...&desde=...&hasta=...`
- `GET /api/automation/reportes/automaticos?runP=...&desde=...&hasta=...`
- `GET /api/automation/reportes/automaticos/{fecha}/{tipo}/pdf?runP=...`
- `POST /api/automation/reportes/automaticos/generar?fecha=YYYY-MM-DD&forzar=true&permitirSobrescritura=true`
- `POST /api/automation/reportes/automaticos/backfill?desde=YYYY-MM-DD&hasta=YYYY-MM-DD&forzar=false`

Parámetros opcionales: `nombrePaciente` y `runVisible` (solo se usan para mostrar en el reporte; el filtro real es `runP`).

Sin fechas, el rango por defecto es de los últimos 14 días. El rango máximo es de 90 días. La excepción es el backfill, cuyo `hasta` por defecto es el día anterior, porque el día en curso todavía está incompleto.

El dashboard, la vista previa y las descargas Excel/PDF por rango leen primero los snapshots `datos.json` guardados en Supabase Storage por día y paciente. Solo para los días sin snapshot consultan las APIs de origen, de modo que los períodos históricos siguen disponibles aunque las tablas de origen se hayan purgado. La respuesta de `preview` incluye además `fuenteDatos`, `diasDesdeStorage`, `diasDesdeApi` y `diasSinRespaldo`.

`tipo` en la descarga automática acepta `bpm` o `geolocalizacion`. La regeneración manual usa por defecto el día anterior y, para reemplazar un reporte ya publicado, requiere `forzar=true` y `permitirSobrescritura=true`.

## Reportes automáticos

Todos los días a las **02:00 de America/Santiago** se genera el reporte del día anterior completo (`00:00–23:59`) para todos los pacientes:

- Un PDF de BPM por paciente.
- Un PDF de geolocalización por paciente.
- Un `datos.json` por paciente con las lecturas del día, usado por el dashboard histórico, la vista previa y las descargas por rango.
- Un `manifest.json` del día con el estado de cada paciente.

Si un paciente no tiene registros, se publica igual un PDF con el texto “Sin registros en el período seleccionado”. Si una API de origen falla, el PDF se genera con el estado de error registrado en el manifest.

Además hay un reintento a las 04:00 y una recuperación automática al iniciar el servicio. Ambas revisan los últimos `AUTOMATION_CATCHUP_DAYS` días (14 por defecto): omiten los días completos y regeneran los que falten o tengan errores, continuando con los demás días si uno falla.

Las APIs de origen deben estar disponibles. Si alguna está dormida o falla, el error queda en el manifest y el reintento puede recuperarlo.

### Rutas en Storage

```text
Pacientes/reportes/diarios/YYYY-MM-DD/manifest.json
Pacientes/reportes/diarios/YYYY-MM-DD/{sha256(runP)}/datos.json
Pacientes/reportes/diarios/YYYY-MM-DD/{sha256(runP)}/bpm.pdf
Pacientes/reportes/diarios/YYYY-MM-DD/{sha256(runP)}/geolocalizacion.pdf
```

El bucket `Pacientes` debe existir y las credenciales S3 deben tener permisos de lectura y escritura. No se guarda el RUN limpio en las rutas ni en el manifest.

## Escritorio

El proceso principal de Electron lee la configuración en este orden:

1. `HYDRA_AUTOMATION_URL` y `HYDRA_AUTOMATION_API_KEY`.
2. Archivo local fuera del repositorio:
   `%APPDATA%\prototipo-medico\hydra-automation.json`

```json
{
  "url": "http://localhost:8080",
  "apiKey": "una-clave-larga"
}
```

No guardar claves reales en el repositorio.

## APIs de origen

La API de automatización pagina y filtra las APIs de origen con:

- `limite`: tamaño de página (máximo 1000).
- `pagina`: página base 0.
- `desde`, `hasta`: fechas ISO `YYYY-MM-DD`.

Los cambios de filtros/paginación deben desplegarse en `hydra_crud` y `geolocalizacion` para aprovechar todo el historial.
