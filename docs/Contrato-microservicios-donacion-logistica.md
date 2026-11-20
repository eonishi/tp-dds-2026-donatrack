# Diseño de Contratos REST e Integración - DonaTrack

Este documento define los contratos de integración y estrategias de comunicación entre los microservicios **Donaciones** y **Logística**, y el contrato de Logística con el **planificador externo** de rutas.

### 1. Estrategia de Consistencia
Se adopta un enfoque **sincrónico** mediante HTTP/REST. Las actualizaciones de estado en el módulo de Donaciones se confirman en tiempo real tras las acciones físicas de Logística, evitando la complejidad transaccional inicial de un bus de eventos.

### 2. Identificadores que Cruzan la Frontera (Cross-Boundary IDs)
Para mantener el bajo acoplamiento, no se comparten entidades de base de datos. Solo viajan los IDs, con los nombres que usa cada endpoint:
*   **Donación (UUID):** De Donaciones a Logística como `id` en el listado (`DonacionResponse`); de Logística a Donaciones como `idDonacion` en el cambio de estado masivo.
*   **Entidad beneficiaria (Long):** De Donaciones a Logística como `entidadBeneficiariaId` en el listado y como `id` en la vista de ubicación (para conocer el destino).
*   **`idCamion` (String/Patente):** De Logística a Donaciones (para auditoría, historial y seguimiento del camión).

### 3. Autenticación y Manejo de Errores
*   **Autenticación (S2S):** La comunicación interna entre servicios usa una API Key en el header `Authorization` (ver la [nota sobre la clave interna](#nota-sobre-la-clave-interna)).
*   **Errores:** Donaciones responde los errores de `/api/v1` con un JSON `{timestamp, status, error, code, message, path, details}` (`ApiError`):
    *   `400 Bad Request`: cuerpo mal formado o con campos desconocidos (`MALFORMED_REQUEST`), datos inválidos (`VALIDATION_ERROR`) o un destino que no se alcanza por cambio de estado (`BAD_REQUEST`).
    *   `401 Unauthorized`: sin clave interna válida ni sesión.
    *   `403 Forbidden`: con sesión, pero sin permiso para la operación.
    *   `404 Not Found`: Cuando un servicio envía un ID inexistente (`NOT_FOUND`).
    *   `409 Conflict`: el estado actual de la donación no admite la transición (`INVALID_STATE`).
    *   `500 Internal Server Error`: Fallos de conexión o base de datos (`INTERNAL_ERROR`).

---

### 4. Contrato de Logística (GraphQL, entrega 4)
Desde la entrega 4, las operaciones **sobre logística** van por GraphQL en `POST /logistica/graphql`. La fuente de verdad del contrato es el esquema `logistica/src/main/resources/graphql/logistica.graphqls`; esta sección solo lo resume (ver la justificación en `docs/Justificaciones.md`, sección 1.3).

*   **Consultas:** `camiones`, `camion(patente)`, `rutas`, `ruta(id)`, `posicion(patente)`, `repartidores`.
*   **Mutaciones:** `crearCamion`, `actualizarCamion`, `eliminarCamion`, `crearRuta`, `eliminarRuta`, `asignarRepartidor`, `iniciarRuta`, `finalizarRuta`, `reportarPosicion`.
*   **Pedido:** `{"query": "...", "variables": {...}}`. **Respuesta:** `{"data": ..., "errors": [...]}`.
*   **Autenticación:** la administración con la cookie `access_token` (emitida por Donaciones); el repartidor con `Authorization: Bearer <token>` (emitido por `POST /logistica/login`); Donaciones con la API Key en `Authorization`, que solo habilita la consulta `posicion`.
*   **Errores:** sin credenciales o con credenciales inválidas, `401`/`403`. Los errores de negocio vuelven con `200` dentro de `errors`, con `extensions.codigo`: `NO_ENCONTRADO`, `DATOS_INVALIDOS` o `PROHIBIDO`.
*   **Siguen por HTTP:** `POST /logistica/login`, `POST /logistica/logout` y el callback del planificador (punto 2 de la sección siguiente).

**Ejemplo (Donaciones consulta dónde está un camión):**
```json
{
  "query": "query($patente: String!) { posicion(patente: $patente) { latitud longitud actualizadaEn } }",
  "variables": { "patente": "AF123ZZ" }
}
```

Las llamadas de Logística **hacia** Donaciones (puntos de la sección siguiente) siguen en REST.

---

### Fronteras de Integración y Endpoints

Todos los endpoints de Donaciones de esta sección van bajo el prefijo **`/api/v1`**. Los ejemplos JSON versionados de las respuestas que consume Logística están en [`docs/contratos/`](contratos/), y los tests de los dos servicios los leen.

**Cómo cambia Logística el estado de las donaciones:** Logística usa **solo el endpoint masivo** `PATCH /api/v1/donaciones/estado` (punto 7), también cuando el cambio es de una sola donación. El endpoint por id `PATCH /api/v1/donaciones/{idDonacion}/estado` lo usan la entidad beneficiaria y la administración. En los dos, el campo del estado se llama **`estado`**: un cuerpo con `nuevoEstado` (o cualquier campo desconocido) o mal formado responde `400 MALFORMED_REQUEST` y el estado no cambia.

**1. Consulta de donaciones para armar rutas**
* **Situación:** Para generar las rutas del día siguiente, el sistema debe enviar al planificador externo las donaciones listas junto con los camiones disponibles.
* **Cruce:** El módulo de Logística le pide a Donaciones el listado de todas las donaciones que estén en estado "Asignación Realizada" y, después, la ubicación de la entidad beneficiaria de cada una. Son dos llamadas:

* **1.a Listado de donaciones**
  * **Endpoint:** `GET /api/v1/donaciones?estado=ASIGNACION_REALIZADA`
  * **Payload Request:** N/A
  * **Payload Response (200 OK):** la lista de `DonacionResponse` tal como la devuelve Donaciones al resto de sus clientes. Logística lee **solo `id` y `entidadBeneficiariaId`** e ignora el resto de los campos (y cualquier campo que se agregue). Ejemplo completo en [`docs/contratos/donaciones-asignadas.json`](contratos/donaciones-asignadas.json).
    ```json
    [
      {
        "id": "d3b07384-d9a7-47b7-8025-a1c1d9b35b01",
        "donanteId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
        "entidadBeneficiariaId": 45,
        "estado": "ASIGNACION_REALIZADA",
        "bienes": [ { "descripcion": "Arroz largo fino", "cantidad": 10.0, "unidad": "KILOGRAMOS", "...": "..." } ],
        "fotos": []
      }
    ]
    ```
  * Las donaciones no traen peso ni volumen: el planificador no los recibe (ver la sección del planificador).

* **1.b Ubicación de la entidad beneficiaria**
  * **Endpoint:** `GET /api/v1/beneficiarias/{id}/ubicacion`
  * **Permisos:** solo la clave interna de Logística o la administración (`ADMIN`). Con la clave interna, el resto de `/api/v1/beneficiarias` sigue cerrado (401).
  * **Payload Request:** N/A
  * **Payload Response (200 OK):** una vista reducida de la entidad, con `id`, `direccion` y `coordenadas`. `coordenadas` es `null` mientras la entidad no está ubicada. Ejemplos en [`docs/contratos/beneficiaria-ubicacion.json`](contratos/beneficiaria-ubicacion.json) y [`docs/contratos/beneficiaria-sin-ubicar.json`](contratos/beneficiaria-sin-ubicar.json).
    ```json
    {
      "id": 45,
      "direccion": "Av. Mitre 750, Avellaneda",
      "coordenadas": {
        "latitud": -34.662,
        "longitud": -58.365
      }
    }
    ```
  * **Errores:** `404 Not Found` si la entidad no existe.

* **Reglas de Logística al armar el lote:**
  * Toma todas las donaciones del listado, con un **máximo de 100 por corrida** (`LoteDonaciones.MAXIMO_DONACIONES`). El tope se aplica antes de consultar las entidades, y las que exceden quedan para la próxima corrida.
  * Consulta la ubicación **una sola vez por entidad distinta**, aunque tenga varias donaciones.
  * **Entidad sin coordenadas o sin dirección:** sus donaciones quedan fuera del lote, Logística registra en el log la donación y la entidad, y sigue con las demás. Esas donaciones quedan en `ASIGNACION_REALIZADA` y se vuelven a considerar en la próxima planificación.
  * Una donación del listado sin `entidadBeneficiariaId` también se saltea y se registra en el log.
  * Si ninguna donación queda ubicada, o no hay camiones, no se envía ningún lote.

**2. Recepción del resultado de planificación (Callback)**
* **Situación:** El componente externo devuelve las rutas armadas a la URL de *callback* (ver la sección del planificador).
* **Cruce:** Logística debe notificar a Donaciones para que actualice el estado de las entregas efectivamente asignadas (pasando a "Lista para entregar"). Lo hace con **un único pedido masivo** con todas las donaciones del resultado; si ese pedido falla, no se guarda ninguna ruta.
* **Contrato API:**
  * **Endpoint:** `PATCH /api/v1/donaciones/estado` (masivo, punto 7)
  * **Payload Request:**
    ```json
    [
      {
        "idDonacion": "d3b07384-d9a7-47b7-8025-a1c1d9b35b01",
        "estado": "LISTA_PARA_ENTREGAR"
      }
    ]
    ```
  * **Payload Response:** `200 OK` | `400 Bad Request` | `404 Not Found` | `409 Conflict`

**3. Inicio de la ruta por parte del chofer**
* **Situación:** El chofer indica en el sistema el inicio de su recorrido (mutación GraphQL `iniciarRuta`).
* **Cruce:** Logística avisa a Donaciones que la ruta comenzó, enviando la patente del camión (`idCamion`) para todas las donaciones de la ruta.
* **Cruce derivado:** Donaciones registra la patente en cada donación. Con ella, la donante y la entidad siguen al camión (`GET /api/v1/donaciones/{idDonacion}/seguimiento` y la vista web de seguimiento), y Donaciones consulta la posición a Logística por GraphQL (`posicion`).
* **Contrato API:**
  * **Endpoint:** `PATCH /api/v1/donaciones/estado` (masivo, punto 7)
  * **Payload Request:**
    ```json
    [
      {
        "idDonacion": "d3b07384-d9a7-47b7-8025-a1c1d9b35b01",
        "estado": "EN_TRASLADO",
        "idCamion": "AF123ZZ"
      }
    ]
    ```
  * **Payload Response:** `200 OK` | `400 Bad Request` | `404 Not Found` | `409 Conflict`

**4. Confirmación de entrega exitosa**
* **Situación:** La entidad beneficiaria confirma la recepción de la donación.
* **Cruce:** Donaciones pasa el estado a "Entregada". El camión que realizó la entrega ya quedó registrado al iniciar la ruta (endpoint 3), por lo que esta confirmación no lo reenvía. Esta llamada no la hace Logística: la hace la entidad (o la administración) con el endpoint por id. La entidad solo puede pasar sus donaciones a `ENTREGADA` o `ENTREGA_FALLIDA`.
* **Contrato API:**
  * **Endpoint:** `PATCH /api/v1/donaciones/{idDonacion}/estado`
  * **Payload Request:**
    ```json
    {
      "estado": "ENTREGADA"
    }
    ```
  * **Payload Response:** `200 OK` (con la `DonacionResponse` actualizada) | `400 Bad Request` | `403 Forbidden` | `404 Not Found` | `409 Conflict`

**5. Notificación de entrega no satisfactoria (en campo)**
* **Situación:** La entrega no puede concretarse por un incidente logístico o problemas en el domicilio.
* **Cruce:** Se informa el problema a Donaciones para que este cambie el estado a "Entrega fallida", registre la justificación y envíe las notificaciones correspondientes. Hoy el puerto de Logística (`DonacionesRemotas`) no tiene esta operación: el cambio lo hacen la entidad o la administración con el endpoint por id. Si Logística lo enviara, iría por el masivo (punto 7) con los mismos campos.
* **Contrato API:**
  * **Endpoint:** `PATCH /api/v1/donaciones/{idDonacion}/estado`
  * **Payload Request:**
    ```json
    {
      "estado": "ENTREGA_FALLIDA",
      "justificacion": "Tocamos timbre pero nadie respondió"
    }
    ```
  * **Payload Response:** `200 OK` | `400 Bad Request` | `403 Forbidden` | `404 Not Found` | `409 Conflict`

**6. Reclamo por entrega no recibida**
* **Situación:** La entidad informa en la plataforma que no recibió la entrega en el día estipulado.
* **Cruce:** El sistema marca la entrega como "No recibida", lo que corresponde al estado `ENTREGA_FALLIDA`; si se determina que vuelve al depósito, la donación pasa al estado `EN_DEPOSITO`. Esto requiere coordinar el cambio de estado entre la ruta de Logística y la donación en Donaciones. El reclamo lo hace la entidad (o la administración) con el endpoint por id.
* **Contrato API:**
  * **Endpoint:** `PATCH /api/v1/donaciones/{idDonacion}/estado`
  * **Payload Request:**
    ```json
    {
      "estado": "ENTREGA_FALLIDA",
      "justificacion": "Reclamo administrativo: no se recibió en la fecha estipulada"
    }
    ```
  * **Payload Response:** `200 OK` | `400 Bad Request` | `403 Forbidden` | `404 Not Found` | `409 Conflict`

**7. Actualización masiva de estados (Múltiples donaciones)**
* **Situación:** Para modificar el estado de múltiples donaciones en una única petición (por ejemplo, al recibir lotes de asignación de rutas del planificador) previniendo múltiples llamadas HTTP.
* **Cruce:** Logística envía un listado de actualizaciones de estado hacia Donaciones. Es el único endpoint de cambio de estado que usa Logística (puntos 2 y 3). Solo lo pueden usar la clave interna y la administración; una entidad beneficiaria recibe `403`.
* **Contrato API:**
  * **Endpoint:** `PATCH /api/v1/donaciones/estado`
  * **Payload Request:** un arreglo de `{idDonacion, estado, justificacion?, idCamion?}`. `idDonacion` y `estado` son obligatorios.
    ```json
    [
      {
        "idDonacion": "aaaaaaaa-0000-0000-0000-000000000123",
        "estado": "LISTA_PARA_ENTREGAR"
      },
      {
        "idDonacion": "cccccccc-0000-0000-0000-000000000567",
        "estado": "LISTA_PARA_ENTREGAR"
      },
      {
        "idDonacion": "dddddddd-0000-0000-0000-000000000890",
        "estado": "LISTA_PARA_ENTREGAR"
      }
    ]
    ```
  * **Payload Response:** `200 OK` (sin cuerpo) | `400 Bad Request` | `401 Unauthorized` | `403 Forbidden` | `404 Not Found` | `409 Conflict`
  * Los cambios se aplican en una sola transacción: o quedan todos o ninguno.

---

### Contrato con el planificador externo

El planificador es un componente hipotético, sin contrato propio: **el formato lo definimos nosotros** (`PlanificadorRutasHttp`). Logística lo invoca una vez por corrida de `PlanificacionRutasRunner`, con un único lote.

**Envío del lote (Logística → planificador)**
* **Endpoint:** `POST {PLANIFICADOR_RUTAS_URL}/lotes`
* **Autenticación:** `Authorization` con `PLANIFICADOR_RUTAS_API_KEY` (la clave del proveedor, distinta de la clave interna).
* **Payload Request:**
  * `donaciones`: hasta 100, cada una con `idDonacion`, `idEntidadBeneficiaria`, `direccionDestino` y `coordenadas{latitud,longitud}`. **Sin medidas por donación** (ni peso ni volumen).
  * `camiones`: todos los camiones, cada uno con `patente` y sus medidas `volumenM3`, `alturaM` y `capacidadCargaKg`.
  * `urlCallback`: la URL donde el planificador avisa el resultado (`PLANIFICADOR_CALLBACK_URL`, por defecto `http://localhost:9001/logistica/planificacion/callback`).
  ```json
  {
    "donaciones": [
      {
        "idDonacion": "d3b07384-d9a7-47b7-8025-a1c1d9b35b01",
        "idEntidadBeneficiaria": 45,
        "direccionDestino": "Av. Mitre 750, Avellaneda",
        "coordenadas": { "latitud": -34.662, "longitud": -58.365 }
      }
    ],
    "camiones": [
      { "patente": "AF123ZZ", "volumenM3": 30.0, "alturaM": 2.5, "capacidadCargaKg": 3500.0 }
    ],
    "urlCallback": "http://localhost:9001/logistica/planificacion/callback"
  }
  ```
* **Payload Response (suposición de diseño):** el planificador responde `{"loteId": "<uuid>"}` con el identificador del lote, para correlacionarlo con el callback. Una respuesta sin `loteId` o un status `>= 400` hacen fallar el envío.

**Resultado (planificador → Logística, callback)**
* **Endpoint:** `POST /logistica/planificacion/callback`
* **Autenticación:** `Authorization` con la clave interna (`DONATRACK_API_KEY`); también lo acepta una sesión de administración.
* **Payload Request:** `loteId`, `rutas` (un mapa de patente a la lista ordenada de destinos, cada uno con `entidadBeneficiariaId`, `direccion` y `donaciones`) y `donacionesNoAsignadas`.
  ```json
  {
    "loteId": "5f0c6a1e-2b1d-4c3e-9a7f-0e1d2c3b4a59",
    "rutas": {
      "AF123ZZ": [
        {
          "entidadBeneficiariaId": 45,
          "direccion": "Av. Mitre 750, Avellaneda",
          "donaciones": ["d3b07384-d9a7-47b7-8025-a1c1d9b35b01"]
        }
      ]
    },
    "donacionesNoAsignadas": []
  }
  ```
* **Payload Response:** `200 OK` | `400 Bad Request` (cuerpo inválido, camión inexistente, o una donación que no está en `ASIGNACION_REALIZADA`, aparece dos veces o no corresponde a la entidad de su destino). Una donación salteada por no estar ubicada no se envió, así que no puede volver en el resultado.
* Las donaciones no asignadas quedan en `ASIGNACION_REALIZADA` y entran en la próxima corrida.

---

### Nota sobre la clave interna

* Los dos servicios leen la clave interna **solo de `DONATRACK_API_KEY`**, y se envía tal cual (sin prefijo) en el header `Authorization`. Donaciones la valida en `ControlDeAcceso` y Logística en `LogisticaSecurity`; Logística la usa además para llamar a Donaciones.
* Si la variable falta (o está vacía), la clave queda desactivada: **toda llamada interna se rechaza con `401`, en las dos direcciones**. Los servicios igual arrancan.
* No hay nombres alternativos ni valores por defecto: Donaciones no acepta `DONACIONES_API_KEY` y Logística no envía `S2S_SECRET_KEY`.

> **Nota de despliegue:** el renombre de `nuevoEstado` a `estado` en el cambio de estado masivo obliga a desplegar **los dos servicios juntos**. Si se actualiza uno solo, la transición masiva responde `400` y las donaciones no cambian de estado.

---

> **Nota de Diseño: Cancelación manual a estado "Vencida"**
> No se contempló como frontera de integración el caso borde en el que una persona administradora marca una donación como "Vencida" luego de haber sido planificada en una ruta. Se asume por regla de negocio el *camino simple*: la transición a estado "Vencida" solo puede realizarse mientras la donación se encuentra físicamente "En depósito". Al ocurrir estrictamente antes de la planificación, este cambio de estado se resuelve de manera interna en el módulo de Donaciones y no requiere notificar ni coordinar acciones con el microservicio de Logística.
