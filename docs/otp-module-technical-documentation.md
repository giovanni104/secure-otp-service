# Documentacion tecnica del modulo OTP

## 1. Proposito

Este documento describe el modulo de generacion y validacion de OTP numerico desarrollado con Java 25, Spring Boot 4.x y Redis. Su objetivo es permitir que equipos de desarrollo, soporte, QA, DevOps, arquitectura y seguridad puedan operar, mantener, auditar y extender el sistema sin depender de conocimiento previo.

El modulo expone una API REST para generar y validar codigos OTP de un solo uso. Cada codigo tiene una validez por defecto de 30 segundos y se almacena en Redis con TTL. Despues de una validacion exitosa el OTP se elimina y se registra temporalmente un marcador de uso para distinguir un codigo usado de uno inexistente.

## 2. Alcance funcional

El modulo implementa:

- Generacion de OTP numerico.
- Validacion de OTP por identificador.
- Almacenamiento temporal en Redis.
- Expiracion automatica mediante TTL.
- Eliminacion del OTP despues de uso correcto.
- Deteccion de OTP inexistente.
- Deteccion de OTP expirado.
- Deteccion de OTP incorrecto.
- Deteccion de OTP ya usado.
- Normalizacion basica del identificador.
- Hash HMAC-SHA256 antes de almacenar el OTP.

El modulo no implementa actualmente:

- Autenticacion de clientes consumidores.
- Rate limiting.
- Envio del OTP por email, SMS, WhatsApp o push.
- Auditoria persistente.
- Bloqueo por intentos fallidos.
- Rotacion automatica de secretos.

Estos puntos deben considerarse obligatorios antes de exponer el servicio en un entorno productivo real.

## 3. Stack tecnologico

| Componente | Version / tecnologia |
| --- | --- |
| Lenguaje | Java 25 |
| Framework | Spring Boot 4.0.0 |
| Web | Spring Web MVC |
| Validacion | Jakarta Validation |
| Cache / almacenamiento temporal | Redis |
| Cliente Redis | Spring Data Redis con Lettuce |
| Observabilidad basica | Spring Boot Actuator |
| Build | Maven |
| Contenedores | Docker y Docker Compose |
| Imagen Redis | `redis:7.4-alpine` |
| Imagen build Java | `maven:3.9.11-eclipse-temurin-25` |
| Imagen runtime Java | `eclipse-temurin:25-jre` |

## 4. Estructura del proyecto

```text
secure-otp-service/
  pom.xml
  Dockerfile
  docker-compose.yml
  README.md
  docs/
    otp-module-technical-documentation.md
  src/
    main/
      java/com/example/otp/
        OtpApplication.java
        config/
          ApplicationConfig.java
          OtpProperties.java
          RedisConfig.java
        controller/
          OtpController.java
        dto/
          GenerateOtpRequest.java
          GenerateOtpResponse.java
          ValidateOtpRequest.java
          ValidateOtpResponse.java
        exception/
          ApiErrorResponse.java
          GlobalExceptionHandler.java
          InvalidOtpException.java
          OtpAlreadyUsedException.java
          OtpExpiredException.java
          OtpNotFoundException.java
        service/
          MessageDigestSupport.java
          OtpService.java
      resources/
        application.yml
    test/
      java/com/example/otp/
        OtpApplicationTests.java
```

## 5. Arquitectura general

El modulo sigue una arquitectura simple por capas:

```mermaid
flowchart LR
    Client["Cliente REST"] --> Controller["OtpController"]
    Controller --> Validation["Jakarta Validation"]
    Controller --> Service["OtpService"]
    Service --> RedisTemplate["StringRedisTemplate"]
    RedisTemplate --> Redis["Redis"]
    Service --> Crypto["SecureRandom + HMAC-SHA256"]
    Controller --> ErrorHandler["GlobalExceptionHandler"]
```

### Responsabilidades por capa

| Capa | Responsabilidad |
| --- | --- |
| Controller | Expone endpoints REST, recibe DTOs, dispara validacion de entrada y delega al servicio. |
| DTO | Define contratos de entrada y salida. |
| Service | Contiene reglas de negocio del OTP, genera codigos, calcula HMAC, valida estado y administra claves Redis. |
| Redis | Almacena temporalmente claves con TTL para expiracion automatica. |
| Exception handler | Convierte excepciones de dominio en respuestas HTTP consistentes. |
| Config | Centraliza propiedades y beans de infraestructura. |

## 6. Flujo de generacion de OTP

Endpoint:

```http
POST /api/otp/generate
```

Flujo:

```mermaid
sequenceDiagram
    participant C as Cliente
    participant API as OtpController
    participant S as OtpService
    participant R as Redis

    C->>API: POST /api/otp/generate
    API->>API: Validar GenerateOtpRequest
    API->>S: generateOtp(identifier)
    S->>S: Normalizar identifier
    S->>S: Generar OTP numerico con SecureRandom
    S->>S: Calcular HMAC-SHA256 del OTP
    S->>R: DELETE otp:used:{identifier}
    S->>R: SET otp:code:{identifier} hash TTL=30s
    S->>R: SET otp:request:{identifier} true TTL=ttl+usedMarkerTtl
    S-->>API: GenerateOtpResponse
    API-->>C: 201 Created
```

Reglas:

- El identificador se normaliza con `trim()` y `toLowerCase()`.
- Si existia un marcador `otp:used:{identifier}`, se elimina para permitir generar un nuevo OTP.
- El OTP no se almacena en texto plano; se almacena su HMAC.
- La clave principal expira automaticamente segun `otp.ttl`.
- La clave `otp:request:{identifier}` permite distinguir un OTP expirado de uno nunca generado.

## 7. Flujo de validacion de OTP

Endpoint:

```http
POST /api/otp/validate
```

Flujo:

```mermaid
sequenceDiagram
    participant C as Cliente
    participant API as OtpController
    participant S as OtpService
    participant R as Redis

    C->>API: POST /api/otp/validate
    API->>API: Validar ValidateOtpRequest
    API->>S: validateOtp(identifier, otp)
    S->>S: Normalizar identifier
    S->>R: EXISTS otp:used:{identifier}
    alt Existe marcador de usado
        S-->>API: OtpAlreadyUsedException
        API-->>C: 409 OTP_ALREADY_USED
    else No usado
        S->>R: GET otp:code:{identifier}
        alt No existe otp:code
            S->>R: EXISTS otp:request:{identifier}
            alt Existe request marker
                S-->>API: OtpExpiredException
                API-->>C: 410 OTP_EXPIRED
            else No existe request marker
                S-->>API: OtpNotFoundException
                API-->>C: 404 OTP_NOT_FOUND
            end
        else Existe otp:code
            S->>S: HMAC del OTP recibido
            S->>S: Comparacion constante
            alt HMAC no coincide
                S-->>API: InvalidOtpException
                API-->>C: 401 OTP_INVALID
            else HMAC coincide
                S->>R: DELETE otp:code:{identifier}
                S->>R: DELETE otp:request:{identifier}
                S->>R: SET otp:used:{identifier} true TTL=5m
                S-->>API: OK
                API-->>C: 200 OK
            end
        end
    end
```

## 8. Modelo de claves Redis

| Clave | Valor | TTL | Proposito |
| --- | --- | --- | --- |
| `otp:code:{identifier}` | HMAC-SHA256 del OTP | `otp.ttl`, por defecto `30s` | Codigo activo pendiente de validacion. |
| `otp:request:{identifier}` | `true` | `otp.ttl + otp.used-marker-ttl` | Permite identificar que existio una solicitud y que el OTP expiro. |
| `otp:used:{identifier}` | `true` | `otp.used-marker-ttl`, por defecto `5m` | Permite responder que un OTP ya fue usado. |

### Ejemplo

Para `identifier = usuario@test.com`:

```text
otp:code:usuario@test.com
otp:request:usuario@test.com
otp:used:usuario@test.com
```

### Consideraciones

- Redis elimina `otp:code:{identifier}` automaticamente al cumplirse el TTL.
- El modulo elimina `otp:code:{identifier}` inmediatamente despues de una validacion exitosa.
- El marcador `otp:request:{identifier}` se conserva luego del vencimiento del OTP para poder responder `OTP_EXPIRED`.
- El marcador `otp:used:{identifier}` se conserva por una ventana limitada; despues de esa ventana, una nueva validacion para ese OTP respondera `OTP_NOT_FOUND`.

## 9. Contrato REST

### 9.1 Generar OTP

```http
POST /api/otp/generate
Content-Type: application/json
```

Request:

```json
{
  "identifier": "usuario@test.com"
}
```

Validaciones:

| Campo | Regla |
| --- | --- |
| `identifier` | Obligatorio. |
| `identifier` | Maximo 180 caracteres. |

Respuesta exitosa:

```http
201 Created
```

```json
{
  "identifier": "usuario@test.com",
  "otp": "123456",
  "expiresAt": "2026-06-17T03:05:00Z",
  "expiresInSeconds": 30
}
```

Nota de seguridad: en produccion `otp.expose-code-in-response` debe ser `false`. En ese modo el campo `otp` no se serializa por estar anotado con `@JsonInclude(JsonInclude.Include.NON_NULL)`.

### 9.2 Validar OTP

```http
POST /api/otp/validate
Content-Type: application/json
```

Request:

```json
{
  "identifier": "usuario@test.com",
  "otp": "123456"
}
```

Validaciones:

| Campo | Regla |
| --- | --- |
| `identifier` | Obligatorio. |
| `identifier` | Maximo 180 caracteres. |
| `otp` | Obligatorio. |
| `otp` | Debe cumplir `\\d{6}`. |

Respuesta exitosa:

```http
200 OK
```

```json
{
  "valid": true,
  "message": "OTP validado correctamente"
}
```

## 10. Contrato de errores

Todas las respuestas de error siguen el formato:

```json
{
  "code": "OTP_INVALID",
  "message": "El OTP es incorrecto",
  "timestamp": "2026-06-17T03:05:31.903961635Z",
  "details": []
}
```

| HTTP | Code | Causa probable | Accion recomendada |
| --- | --- | --- | --- |
| `400` | `VALIDATION_ERROR` | JSON invalido para el contrato o campos que no cumplen validaciones. | Revisar body enviado, formato de OTP e identificador. |
| `404` | `OTP_NOT_FOUND` | No existe OTP activo, usado o recientemente solicitado para el identificador. | Generar un nuevo OTP. |
| `410` | `OTP_EXPIRED` | El OTP expiro; `otp:code` ya no existe pero `otp:request` aun existe. | Generar un nuevo OTP. |
| `401` | `OTP_INVALID` | El OTP existe pero el codigo enviado no coincide. | Verificar codigo ingresado; aplicar limites de intentos en produccion. |
| `409` | `OTP_ALREADY_USED` | Existe marcador `otp:used:{identifier}`. | Generar un nuevo OTP si corresponde al flujo de negocio. |

## 11. Configuracion

Archivo principal:

```text
src/main/resources/application.yml
```

Propiedades:

| Propiedad | Variable de entorno | Default | Descripcion |
| --- | --- | --- | --- |
| `server.port` | `SERVER_PORT` | `8080` | Puerto HTTP de la API. |
| `spring.data.redis.host` | `SPRING_DATA_REDIS_HOST` | `localhost` | Host de Redis. |
| `spring.data.redis.port` | `SPRING_DATA_REDIS_PORT` | `6379` | Puerto de Redis. |
| `spring.data.redis.password` | `SPRING_DATA_REDIS_PASSWORD` | vacio | Password de Redis. |
| `spring.data.redis.timeout` | No aplica | `2s` | Timeout de conexion Redis. |
| `otp.length` | `OTP_LENGTH` | `6` | Longitud del OTP. |
| `otp.ttl` | `OTP_TTL` | `30s` | Validez del OTP activo. |
| `otp.used-marker-ttl` | `OTP_USED_MARKER_TTL` | `5m` | Tiempo de retencion del marcador de usado y ventana para reconocer expirados. |
| `otp.hmac-secret` | `OTP_HMAC_SECRET` | `local-dev-secret-change-me` | Secreto para calcular HMAC-SHA256. |
| `otp.expose-code-in-response` | `OTP_EXPOSE_CODE_IN_RESPONSE` | `true` | Permite devolver el OTP en la respuesta. Debe ser `false` en produccion. |

### Configuracion minima productiva

```yaml
OTP_HMAC_SECRET: "<secreto-fuerte-gestionado-por-vault>"
OTP_EXPOSE_CODE_IN_RESPONSE: "false"
OTP_TTL: "30s"
OTP_USED_MARKER_TTL: "5m"
SPRING_DATA_REDIS_HOST: "<redis-host>"
SPRING_DATA_REDIS_PORT: "6379"
SPRING_DATA_REDIS_PASSWORD: "<redis-password>"
```

## 12. Seguridad

### Controles actuales

- Generacion con `SecureRandom`.
- Almacenamiento de HMAC-SHA256, no OTP plano.
- Comparacion con `MessageDigest.isEqual`, reduciendo riesgo de timing attacks.
- Expiracion automatica en Redis.
- Eliminacion del OTP despues de uso correcto.
- Validacion estricta de formato `\\d{6}`.

### Controles requeridos antes de produccion

- No devolver el OTP en `/generate`.
- Enviar OTP por un canal seguro y trazable.
- Proteger endpoints con autenticacion de servicio a servicio o gateway.
- Aplicar rate limiting por IP, identificador y cliente consumidor.
- Limitar intentos fallidos por OTP.
- Registrar eventos de seguridad sin almacenar OTP.
- Usar Redis con TLS, password y red privada.
- Gestionar `OTP_HMAC_SECRET` con un vault o secret manager.
- Implementar rotacion de secreto con estrategia de compatibilidad temporal si se requiere validar OTPs emitidos antes de la rotacion.
- Evitar identificadores sensibles en logs.
- Definir politica de observabilidad para detectar abuso.

### Riesgos residuales conocidos

| Riesgo | Estado actual | Mitigacion recomendada |
| --- | --- | --- |
| Fuerza bruta de OTP | No hay limite de intentos. | Agregar contador Redis por `identifier` e IP con TTL. |
| Exposicion del OTP en respuesta | Habilitado por default para desarrollo. | Usar `OTP_EXPOSE_CODE_IN_RESPONSE=false` en produccion. |
| Enumeracion de identificadores | Los errores son especificos. | Evaluar respuestas genericas para flujos publicos. |
| Reenvios excesivos | No hay cooldown. | Agregar clave `otp:cooldown:{identifier}`. |
| Secreto debil por default | Default local inseguro. | Sobrescribir siempre con secret manager. |

## 13. Despliegue con Docker Compose

Archivo:

```text
docker-compose.yml
```

Servicios:

| Servicio | Contenedor | Puerto | Descripcion |
| --- | --- | --- | --- |
| `redis` | `otp-redis` | `6379` | Redis con AOF habilitado y healthcheck. |
| `app` | `otp-api` | `8080` | API Spring Boot. Depende de Redis saludable. |

Comandos:

```bash
docker compose up --build
```

```bash
docker compose down
```

```bash
docker compose logs -f app
```

```bash
docker compose logs -f redis
```

Validar estado:

```bash
docker compose ps
```

Health endpoint:

```http
GET http://localhost:8080/actuator/health
```

## 14. Ejemplos de prueba manual

### Generar OTP

```bash
curl -X POST http://localhost:8080/api/otp/generate \
  -H "Content-Type: application/json" \
  -d '{"identifier":"usuario@test.com"}'
```

### Validar OTP

```bash
curl -X POST http://localhost:8080/api/otp/validate \
  -H "Content-Type: application/json" \
  -d '{"identifier":"usuario@test.com","otp":"123456"}'
```

### OTP incorrecto

```bash
curl -X POST http://localhost:8080/api/otp/validate \
  -H "Content-Type: application/json" \
  -d '{"identifier":"usuario@test.com","otp":"000000"}'
```

### OTP expirado

1. Generar OTP.
2. Esperar mas de 30 segundos.
3. Validar el OTP generado.
4. Resultado esperado: `410 OTP_EXPIRED`.

### OTP ya usado

1. Generar OTP.
2. Validarlo correctamente.
3. Repetir la validacion con el mismo OTP.
4. Resultado esperado: `409 OTP_ALREADY_USED`.

## 15. Estrategia de pruebas

### Pruebas existentes

Actualmente existe una prueba basica de carga de contexto:

```text
src/test/java/com/example/otp/OtpApplicationTests.java
```

Comando:

```bash
mvn test
```

### Pruebas recomendadas

| Tipo | Casos recomendados |
| --- | --- |
| Unitarias | Generacion de longitud correcta, normalizacion de identificador, HMAC, comparacion constante. |
| Integracion con Redis | TTL real, validacion exitosa, expiracion, usado, inexistente, incorrecto. |
| Controller tests | Status HTTP y body para todos los errores. |
| Seguridad | No retorno de OTP cuando `OTP_EXPOSE_CODE_IN_RESPONSE=false`. |
| Concurrencia | Dos validaciones simultaneas del mismo OTP. |
| Contrato | Validacion de campos obligatorios y formato del OTP. |

### Observacion importante sobre concurrencia

La implementacion actual usa operaciones Redis separadas para leer, comparar, borrar y crear marcador. En escenarios de alta concurrencia, dos solicitudes simultaneas podrian leer el mismo OTP antes de que una lo elimine. Para produccion critica se recomienda convertir la validacion en una operacion atomica con Lua script en Redis o usar `GETDEL` cuando aplique, validando junto con la comparacion del hash.

## 16. Operacion y soporte

### Verificar que la API esta viva

```bash
curl http://localhost:8080/actuator/health
```

Resultado esperado:

```json
{
  "status": "UP"
}
```

### Verificar Redis

```bash
docker exec -it otp-redis redis-cli ping
```

Resultado esperado:

```text
PONG
```

### Inspeccionar claves OTP

```bash
docker exec -it otp-redis redis-cli keys "otp:*"
```

Consultar TTL:

```bash
docker exec -it otp-redis redis-cli ttl "otp:code:usuario@test.com"
```

Advertencia: no usar `KEYS` en Redis productivo con alto volumen. Usar `SCAN`.

### Logs de aplicacion

```bash
docker compose logs -f app
```

### Logs de Redis

```bash
docker compose logs -f redis
```

## 17. Guia de troubleshooting

| Sintoma | Causa probable | Diagnostico | Solucion |
| --- | --- | --- | --- |
| `Connection refused` contra API | Contenedor `app` apagado o puerto ocupado. | `docker compose ps` | Levantar compose o liberar puerto `8080`. |
| API arranca pero falla al generar OTP | Redis no disponible. | Logs de `app` y `redis`; `redis-cli ping`. | Validar host, puerto, password y red Docker. |
| `OTP_NOT_FOUND` inesperado | Identificador distinto, normalizacion, TTL agotado y marcador expirado. | Revisar identifier enviado y TTL de claves. | Generar nuevo OTP. |
| `OTP_EXPIRED` inmediato | TTL configurado muy bajo o reloj del consumidor confuso. | Revisar `OTP_TTL`. | Ajustar configuracion. |
| `OTP_INVALID` con codigo correcto | Se genero un OTP nuevo para el mismo identificador y reemplazo el anterior. | Revisar flujo del cliente. | Usar solo el ultimo OTP generado. |
| `OTP_ALREADY_USED` | El OTP fue validado correctamente antes. | Buscar `otp:used:{identifier}`. | Generar nuevo OTP. |
| No aparece `otp` en respuesta | `OTP_EXPOSE_CODE_IN_RESPONSE=false`. | Revisar variables de entorno. | Comportamiento esperado en produccion. |
| Build Docker falla por imagen Maven | Tag inexistente o red sin acceso. | Revisar `Dockerfile`. | Usar `maven:3.9.11-eclipse-temurin-25`. |

## 18. Mantenimiento evolutivo

### Agregar envio por email o SMS

Punto de extension recomendado:

1. Crear interfaz `OtpDeliveryService`.
2. Implementar proveedores: `EmailOtpDeliveryService`, `SmsOtpDeliveryService`.
3. Modificar `OtpService.generateOtp` para generar y almacenar OTP.
4. Delegar el envio al proveedor configurado.
5. En produccion, mantener `otp` oculto en la respuesta.

### Agregar limite de intentos

Modelo Redis sugerido:

```text
otp:attempts:{identifier}
otp:attempts-ip:{ip}
```

Reglas sugeridas:

- Incrementar intento fallido con `INCR`.
- Asignar TTL alineado con la vida del OTP.
- Bloquear validacion cuando se supere el limite.
- Borrar contador en validacion exitosa.

### Agregar cooldown de generacion

Modelo Redis sugerido:

```text
otp:cooldown:{identifier}
```

Reglas sugeridas:

- Crear con TTL de 30 a 60 segundos.
- Si existe, rechazar nueva generacion con `429 Too Many Requests`.

### Hacer validacion atomica

Para sistemas con alta concurrencia, mover la validacion a Lua script en Redis:

- Leer hash activo.
- Comparar hash recibido.
- Eliminar `otp:code`.
- Eliminar `otp:request`.
- Crear `otp:used`.
- Retornar codigo de resultado.

Esto evita condiciones de carrera entre dos validaciones simultaneas.

## 19. Consideraciones para auditoria

Eventos recomendados:

| Evento | Datos permitidos | Datos prohibidos |
| --- | --- | --- |
| OTP generado | identifier hasheado, canal, cliente, timestamp, trace id. | OTP plano, HMAC completo si no es necesario. |
| OTP validado | resultado, identifier hasheado, timestamp, trace id. | OTP plano. |
| OTP invalido | contador, IP, cliente, timestamp. | OTP plano. |
| OTP expirado | identifier hasheado, timestamp. | OTP plano. |
| Rate limit | identificador hasheado, IP, cliente. | Secretos, tokens, OTP. |

Recomendacion: si el identificador contiene email, telefono u otro dato personal, aplicar hashing o tokenizacion antes de enviarlo a logs centralizados.

## 20. Decisiones de diseno

| Decision | Justificacion |
| --- | --- |
| Redis como almacenamiento temporal | TTL nativo, alto rendimiento, adecuado para datos efimeros. |
| HMAC-SHA256 en lugar de texto plano | Reduce impacto ante exposicion accidental de Redis. |
| `SecureRandom` | Recomendado para valores sensibles frente a generadores pseudoaleatorios comunes. |
| Marcador `otp:request` | Permite distinguir expirado vs inexistente pese a que Redis borra la clave activa. |
| Marcador `otp:used` | Permite responder explicitamente que el OTP ya fue usado. |
| Records para DTOs | Contratos inmutables, simples y expresivos. |
| `RestControllerAdvice` | Manejo centralizado y consistente de errores. |

## 21. Checklist de readiness para produccion

- `OTP_EXPOSE_CODE_IN_RESPONSE=false`.
- `OTP_HMAC_SECRET` fuerte, externo al repo y gestionado por secret manager.
- Redis protegido con password, TLS y red privada.
- Rate limiting en generacion y validacion.
- Limite de intentos fallidos.
- Observabilidad con metricas y trazas.
- Logs sin OTP ni secretos.
- Healthchecks integrados al orquestador.
- Pruebas de integracion con Redis.
- Validacion atomica para prevenir carreras en alta concurrencia.
- Politica de rotacion de secretos.
- Documentacion de runbooks operativos.
- Revision de seguridad antes de exponer publicamente.

## 22. Comandos utiles

Compilar y probar:

```bash
mvn test
```

Empaquetar:

```bash
mvn package
```

Levantar todo:

```bash
docker compose up --build
```

Levantar en background:

```bash
docker compose up --build -d
```

Ver estado:

```bash
docker compose ps
```

Detener:

```bash
docker compose down
```

Eliminar volumen Redis local:

```bash
docker compose down -v
```

## 23. Glosario

| Termino | Definicion |
| --- | --- |
| OTP | One-Time Password; codigo de un solo uso. |
| TTL | Time To Live; tiempo restante antes de que Redis elimine una clave. |
| HMAC | Codigo de autenticacion basado en hash y secreto compartido. |
| Identifier | Valor que asocia el OTP a un usuario, telefono, email, sesion u operacion. |
| Marker | Clave auxiliar usada para representar estado temporal. |
| Redis | Base de datos en memoria usada para almacenamiento temporal. |
