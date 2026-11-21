# TP DISEÑO - DONATRACK - GRUPO 7

Trabajo práctico anual de la materia Diseño de Sistemas de Información.

- Eduardo Onishi
- Juan Ignacio Cervini
- Marcos Ifran
- Benjamin Salvatierra
- Santiago Gorbea

## Documentación

- [Modelo del dominio por requerimiento](./docs/README.md) — diagramas de clases por requerimiento de los enunciados.

## Microservicios

El sistema se divide en dos microservicios (ver [enunciado 2](./docs/enunciado/enunciado-2.md)):

| Módulo | Responsabilidad | Paquetes de dominio |
| --- | --- | --- |
| [`donaciones`](./donaciones) | Donaciones, donantes, entidades beneficiarias, necesidades, matchmaking y notificaciones | Bajo `domain/`: `donaciones`, `donantes`, `beneficiarios`, `bienes`, `propuestas` (incluye `matchmaking`), `notificaciones` (incluye `infraestructura`), `importacion`, `ubicacion`, `seguimiento`, `flota`, `fotos` |
| [`logistica`](./logistica) | Flota de camiones, rutas, destinos, monitoreo en tiempo real y planificación | `logistica` (incluye `monitoreo` y `planificacion`) |

En `donaciones`, además de los paquetes de dominio (`ar.edu.utn.donatrack.domain.*`, cada uno con sus entidades, sus repositorios y sus adaptadores externos):

| Paquete | Qué contiene |
| --- | --- |
| `app` | Arranque del servidor: `DonaTrackApplication` (`main`), la configuración de la base, los servicios externos y `DonaTrackServidor`, que arma Javalin y registra la API y la web |
| `api` | API REST JSON (`/api/v1`): controllers, DTOs, errores, mappers y validación |
| `web` | Interfaz web MVC (ver abajo) |
| `security` | Login, sesiones, roles y reglas de acceso |
| `schedules` | Programas autónomos para un planificador externo (ver abajo) |
| `demo` | Datos de prueba opcionales |
| `persistencia` | Soporte compartido de los repositorios (`Busqueda`) |

Los tests de cada clase viven en el mismo paquete que la clase que prueban.

Cada módulo es un proyecto Maven independiente; el `pom.xml` raíz solo los agrega (`mvn verify` en la raíz compila y testea ambos).

### Integración entre servicios

La integración REST entre los dos microservicios ya está implementada y funcional. Cuando `donaciones` necesita iniciar un traslado, se comunica con `logistica`, y viceversa, permitiendo una planificación distribuida.

## Interfaz web (MVC)

La interfaz es un cliente liviano renderizado del lado del servidor dentro de
`donaciones`, que es el servidor principal.

| Capa | Dónde |
| --- | --- |
| Model | El dominio y los repositorios de `donaciones` |
| View | Plantillas Handlebars en `donaciones/src/main/resources/templates/` (`layout.hbs` + una por página) |
| Controller | `donaciones/src/main/java/ar/edu/utn/donatrack/web/` (un subpaquete por funcionalidad) |
| Estáticos | `donaciones/src/main/resources/public/` (CSS, imágenes) |

La API JSON sigue en `/api/v1` para la integración con logística.

## Cómo levantar el proyecto

### Requisitos

- [Docker](https://docs.docker.com/get-docker/) con Docker Compose v2 (`docker compose`, sin guion).
- Una base Postgres: el proyecto de Supabase del grupo, o la local que trae el compose.

No hace falta tener Java ni Maven instalados: la imagen compila todo adentro.

### 1. Crear el `.env`

```bash
cp .env.example .env
```

El `.env` está en el `.gitignore`: cada uno tiene el suyo y **nunca se commitea**. Lo leen los dos
servicios.

#### Opción A: Supabase (por defecto)

En Supabase: **Project Settings → Database → Connection string → Session pooler**. De
*Connection parameters* se arma así:

```dotenv
DB_URL=jdbc:postgresql://aws-0-us-east-1.pooler.supabase.com:5432/postgres?sslmode=require
DB_USER=postgres.<referencia-del-proyecto>
DB_PASSWORD=<contraseña de la base>
```

#### Opción B: Postgres local

Sin Supabase (o sin internet), descomentar en el `.env` el bloque local:

```dotenv
DB_URL=jdbc:postgresql://postgres:5432/postgres
DB_USER=postgres
DB_PASSWORD=postgres
```

### 2. Levantar

```bash
docker compose up --build                   # contra Supabase
docker compose --profile local up --build   # con el Postgres local (opción B)
```

Agregando `-d` queda corriendo en segundo plano.

| Servicio | URL |
| --- | --- |
| Landing (donaciones) | http://localhost:7070 |
| API de donaciones | http://localhost:7070/api/v1 |
| Logística | http://localhost:9001/logistica |
| Postgres local (solo perfil `local`) | `localhost:5432`, usuario y contraseña `postgres` |


### Comandos útiles

```bash
docker compose ps                               # estado de los servicios
docker compose logs -f donaciones               # logs en vivo (o logistica)
docker compose up -d --build donaciones         # aplicar cambios de código o de la landing
docker compose restart donaciones               # reiniciar sin recompilar
docker compose down                             # bajar todo
docker compose --profile local down -v          # bajar y BORRAR los datos del Postgres local
```

Las plantillas y el CSS van adentro de la imagen: **después de tocar la landing hay que reconstruir**
con `docker compose up -d --build donaciones`. Si el navegador muestra el CSS viejo, recargar con
Ctrl+Shift+R.
### Programas de planificación externa (`schedules`)

Los programas que viven en el paquete `schedules` de un microservicio son puntos de entrada
autónomos: tienen su propio `main`, arman las dependencias que necesitan y terminan al finalizar. No
los ejecuta el proceso HTTP: los invoca un planificador externo (por ejemplo, un cronjob) con la
frecuencia que se configure fuera del código.

| Microservicio | Programa | Qué hace |
| --- | --- | --- |
| `donaciones` | `ar.edu.utn.donatrack.schedules.MatchmakingRunner` | Genera las propuestas de asignación del matchmaking para la fecha actual. |
| `donaciones` | `ar.edu.utn.donatrack.schedules.AusenciaDonantesRunner` | Notifica a las personas donantes sin interacción en los últimos 20 días. |
| `donaciones` | `ar.edu.utn.donatrack.schedules.UbicacionEntidadesRunner` | Ubica en el mapa todas las entidades nuevas o con dirección cambiada (geocodificación con Nominatim, un pedido cada 2 segundos). |
| `logistica` | `ar.edu.utn.donatrack.logistica.schedules.PlanificacionRutasRunner` | Envía al planificador de rutas las donaciones con asignación realizada (rutas del día siguiente). |

Ejecución manual (arma el classpath del módulo):

```bash
mvn -q -pl donaciones dependency:build-classpath -Dmdep.outputFile=target/cp.txt
java -cp "donaciones/target/classes:$(cat donaciones/target/cp.txt)" \
  ar.edu.utn.donatrack.schedules.MatchmakingRunner
```

Para `logistica` es igual, cambiando `-pl donaciones` por `-pl logistica` y el classpath por
`logistica/target/classes:$(cat logistica/target/cp.txt)`.

Ejemplo de cronjobs, hora local (los diarios, en horario de baja carga; la ubicación de entidades,
cada minuto):

```cron
0 3 * * * cd /ruta/a/tp-dds-2026-donatrack && java -cp "donaciones/target/classes:$(cat donaciones/target/cp.txt)" ar.edu.utn.donatrack.schedules.MatchmakingRunner
0 4 * * * cd /ruta/a/tp-dds-2026-donatrack && java -cp "logistica/target/classes:$(cat logistica/target/cp.txt)" ar.edu.utn.donatrack.logistica.schedules.PlanificacionRutasRunner
0 9 * * * cd /ruta/a/tp-dds-2026-donatrack && java -cp "donaciones/target/classes:$(cat donaciones/target/cp.txt)" ar.edu.utn.donatrack.schedules.AusenciaDonantesRunner
* * * * * cd /ruta/a/tp-dds-2026-donatrack && flock -n /tmp/ubicacion-entidades.lock java -cp "donaciones/target/classes:$(cat donaciones/target/cp.txt)" ar.edu.utn.donatrack.schedules.UbicacionEntidadesRunner
```

El horario, la frecuencia y los reintentos pertenecen al planificador externo. Ningún proceso HTTP
corre tareas periódicas: la ubicación de entidades en el mapa también es un programa de
`schedules`, que conviene invocar seguido (por ejemplo, cada minuto) para que una entidad nueva
aparezca pronto en los mapas. Como una pasada ubica todas las pendientes con un pedido cada 2
segundos, puede durar más que el intervalo: `flock -n` evita que dos corridas se superpongan y
consulten a Nominatim por las mismas entidades (si hay una en curso, la nueva termina sin hacer
nada).

## Fotos de recepción (Supabase Storage)

Cuando una entidad beneficiaria confirma una recepción, sube fotos que se publican en
`/entregas`. En el despliegue se guardan en un bucket **público** de Supabase Storage y se sirven
desde su CDN; la clave de servicio solo la usa el servidor para subirlas.

1. En Supabase: *Storage → New bucket*, nombre `recepciones`, marcado como público.
2. En *Project Settings → API* copiar la URL del proyecto y la `service_role` key.
3. Ponerlas en el `.env` (están comentadas en `.env.example`):

```bash
SUPABASE_URL=https://<proyecto>.supabase.co
SUPABASE_SERVICE_KEY=...
SUPABASE_BUCKET=recepciones   # opcional
```

Sin esas variables las fotos se guardan en `FOTOS_DIR` (o en un directorio temporal) y las sirve
la propia aplicación en `/fotos/...`. Sirve para desarrollo, pero en un contenedor se pierden al
recrearlo. Se aceptan hasta 5 fotos JPG, PNG o WebP de 5 MB; el tipo se verifica por el contenido
del archivo, no por su nombre.

## Notificaciones reales para la demo

El microservicio `donaciones` usa Resend para correo y Twilio Trial para SMS y WhatsApp. Las
credenciales se leen exclusivamente desde variables de entorno. Con Docker van en el `.env` (están
comentadas en `.env.example`); sin Docker:

```bash
export RESEND_API_KEY="re_..."
export RESEND_FROM="DonaTrack <onboarding@resend.dev>"
export TWILIO_ACCOUNT_SID="AC..."
export TWILIO_AUTH_TOKEN="..."
export TWILIO_SMS_FROM="+1..."
export TWILIO_WHATSAPP_FROM="whatsapp:+14155238886"
```

Las variables son opcionales y cada canal se configura por separado: correo necesita `RESEND_*`,
SMS necesita `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN` y `TWILIO_SMS_FROM`, y WhatsApp necesita
`TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN` y `TWILIO_WHATSAPP_FROM`. Si a un canal le falta alguna,
la aplicación igual arranca, ese canal queda deshabilitado y cada envío por él se registra en el
log como fallido indicando qué variables faltan (nunca sus valores).

En Twilio Trial, cada destinatario telefónico debe estar verificado y el trial dura 30 días. Para
WhatsApp, las personas destinatarias primero deben unirse al sandbox de Twilio. Los números se
guardan en formato E.164, por ejemplo `+541112345678`.

Las notificaciones se envían de forma inmediata al ocurrir el evento del dominio, sin encolarlas
en memoria ni conservar un atributo `estado` (`PENDIENTE`/`ENVIADA`/`FALLIDA`) o contador de
reintentos en `Notificacion`. Si un proveedor rechaza el envío, el fallo se registra en el log sin
interrumpir el caso de uso principal. Las pruebas usan dobles de gateway en `src/test`, por lo que
no invocan proveedores externos ni requieren dobles en `src/main`.

## Datos de prueba

El conjunto opcional de usuarios vinculados, donaciones en los siete estados y necesidades se activa con `DONATRACK_DEMO_DATA=true`. Consultar [las credenciales e instrucciones](docs/DemoData.md). Utilizar únicamente en una base de desarrollo descartable.
