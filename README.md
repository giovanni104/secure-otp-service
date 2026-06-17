![Java](https://img.shields.io/badge/Java-25-orange)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.0-green)
![Redis](https://img.shields.io/badge/Redis-TTL-red)
![Docker](https://img.shields.io/badge/Docker-Compose-blue)
![Security](https://img.shields.io/badge/Security-HMAC--SHA256-black)

# secure-otp-service

Servicio REST para generar y validar codigos OTP numericos de un solo uso usando Java 25, Spring Boot 4.x y Redis. El OTP tiene una validez configurable, por defecto 30 segundos, y se almacena como HMAC-SHA256 en Redis con expiracion automatica por TTL.

## Caracteristicas

- Generacion de OTP numerico de 6 digitos.
- Validacion de OTP por identificador.
- Expiracion automatica en Redis mediante TTL.
- Eliminacion del OTP despues de una validacion exitosa.
- Deteccion de OTP inexistente, vencido, incorrecto y ya usado.
- Almacenamiento del OTP como HMAC-SHA256, no en texto plano.
- Comparacion segura usando `MessageDigest.isEqual`.
- Configuracion externa mediante variables de entorno.
- Docker Compose con API y Redis listos para ejecutar.
- Documentacion tecnica para soporte, QA, DevOps, seguridad y desarrollo.

## Casos de uso

- Validación de inicio de sesión
- Confirmación de operaciones sensibles
- Autorización de pagos o transferencias
- Verificación de correo o número celular

## Stack Tecnologico

| Componente | Tecnologia |
| --- | --- |
| Lenguaje | Java 25 |
| Framework | Spring Boot 4.0.0 |
| API | Spring Web MVC |
| Validacion | Jakarta Validation |
| Almacenamiento temporal | Redis |
| Cliente Redis | Spring Data Redis |
| Observabilidad | Spring Boot Actuator |
| Build | Maven |
| Contenedores | Docker y Docker Compose |

## Arquitectura

```text
Cliente REST
    |
    v
OtpController
    |
    v
OtpService
    |
    v
Redis
```

El servicio genera el OTP con `SecureRandom`, calcula un HMAC-SHA256 usando un secreto configurable y almacena el hash en Redis con TTL. Durante la validacion, el OTP recibido se vuelve a hashear y se compara contra el valor almacenado.

## Modelo De Claves Redis

| Clave | TTL | Proposito |
| --- | --- | --- |
| `otp:code:{identifier}` | `30s` por defecto | Hash del OTP activo. |
| `otp:request:{identifier}` | `ttl + used-marker-ttl` | Permite distinguir un OTP vencido de uno inexistente. |
| `otp:used:{identifier}` | `5m` por defecto | Permite distinguir un OTP ya usado. |

## Requisitos

- Java 25
- Maven 3.9+
- Docker Desktop o Docker Engine
- Docker Compose

## Ejecucion Rapida

Levantar API y Redis:

```bash
docker compose up --build
```

La API queda disponible en:

```http
http://localhost:8080
```

Health check:

```http
GET http://localhost:8080/actuator/health
```

Detener servicios:

```bash
docker compose down
```

## Configuracion

| Variable | Default | Descripcion |
| --- | --- | --- |
| `SERVER_PORT` | `8080` | Puerto HTTP de la API. |
| `SPRING_DATA_REDIS_HOST` | `localhost` | Host de Redis. |
| `SPRING_DATA_REDIS_PORT` | `6379` | Puerto de Redis. |
| `SPRING_DATA_REDIS_PASSWORD` | vacio | Password de Redis. |
| `OTP_LENGTH` | `6` | Longitud del OTP. |
| `OTP_TTL` | `30s` | Tiempo de vida del OTP activo. |
| `OTP_USED_MARKER_TTL` | `5m` | Tiempo para recordar OTPs usados y expirados. |
| `OTP_HMAC_SECRET` | `local-dev-secret-change-me` | Secreto usado para HMAC-SHA256. |
| `OTP_EXPOSE_CODE_IN_RESPONSE` | `true` | Devuelve el OTP en `/generate`. Debe ser `false` en produccion. |

## API REST

### Generar OTP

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

Response:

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

En produccion se recomienda configurar `OTP_EXPOSE_CODE_IN_RESPONSE=false` y entregar el OTP por un canal seguro como email, SMS, push notification o WhatsApp autorizado.

### Validar OTP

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

Response:

```http
200 OK
```

```json
{
  "valid": true,
  "message": "OTP validado correctamente"
}
```

## Manejo De Errores

Formato general:

```json
{
  "code": "OTP_INVALID",
  "message": "El OTP es incorrecto",
  "timestamp": "2026-06-17T03:05:31.903961635Z",
  "details": []
}
```

| HTTP | Code | Descripcion |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | Request invalido. |
| `404` | `OTP_NOT_FOUND` | El OTP no existe. |
| `410` | `OTP_EXPIRED` | El OTP esta vencido. |
| `401` | `OTP_INVALID` | El OTP es incorrecto. |
| `409` | `OTP_ALREADY_USED` | El OTP ya fue usado. |

## Pruebas

Ejecutar pruebas:

```bash
mvn test
```

Empaquetar aplicacion:

```bash
mvn package
```

## Seguridad En Produccion

Antes de exponer este servicio en produccion:

- Configurar `OTP_EXPOSE_CODE_IN_RESPONSE=false`.
- Gestionar `OTP_HMAC_SECRET` con un secret manager o vault.
- Proteger Redis con red privada, password y TLS cuando aplique.
- Agregar rate limiting por IP, usuario e identificador.
- Limitar intentos fallidos por OTP.
- No registrar OTPs ni secretos en logs.
- Proteger endpoints con autenticacion de servicio a servicio o API Gateway.
- Agregar auditoria de eventos sin datos sensibles.
- Considerar validacion atomica en Redis con Lua script para alta concurrencia.

## Docker Compose

Servicios incluidos:

| Servicio | Contenedor | Puerto |
| --- | --- | --- |
| `app` | `secure-otp-api` | `8080` |
| `redis` | `secure-otp-redis` | `6379` |

Comandos utiles:

```bash
docker compose ps
docker compose logs -f app
docker compose logs -f redis
docker compose down -v
```

## Documentacion Tecnica

La documentacion completa de arquitectura, flujos, contratos REST, Redis, errores, seguridad, operacion, troubleshooting y mantenimiento esta disponible en:

[docs/otp-module-technical-documentation.md](docs/otp-module-technical-documentation.md)

## Licencia

Este proyecto no define una licencia explicita. Agrega un archivo `LICENSE` antes de publicarlo si sera usado o distribuido fuera de un entorno privado.
