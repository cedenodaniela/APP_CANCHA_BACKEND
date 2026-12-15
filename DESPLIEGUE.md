# Despliegue del ambiente de pruebas de CanchApp

Guía para levantar CanchApp en una plataforma administrada, con HTTPS y servicios reales, para las pruebas de aceptación (DERCAS §6.4, PLANIFICACION §16). Usa **Render** con el Blueprint [`render.yaml`](render.yaml); los mismos `Dockerfile` sirven en otra plataforma con Docker.

## Qué se crea

| Servicio | Qué es | Dirección |
|---|---|---|
| `canchapp-db` | PostgreSQL 15 administrado | Interna; solo la usa el backend |
| `canchapp-api` | Backend (`Dockerfile` de este repositorio) | `https://canchapp-api.onrender.com` (o el nombre que Render asigne) |
| `canchapp-panel` | Panel web servido con Caddy (`Dockerfile` de `APP_CANCHA_WEB`), que reenvía `/api` y `/ws` al backend | `https://canchapp-panel.onrender.com` |

La app Android se compila en tu computadora apuntando a la dirección del backend.

**Por qué así:**

- El backend usa un plan **de pago**: el gratis se duerme sin tráfico y detiene los procesos de cada minuto (expirar reservas, «Por cerrar», recordatorios), y además no permite enviar correos por SMTP.
- El panel puede ir en el plan gratis: solo sirve archivos. La primera visita tras un rato sin uso tarda unos segundos.
- Las fotos van a **Firebase Storage**: el disco de los contenedores se borra en cada despliegue.
- El panel y la API se ven en el mismo dominio (Caddy reenvía), así que el panel no tiene direcciones escritas en el código y el CORS queda restringido a su dominio (RNF-12).

Revisa los precios vigentes de Render antes de crear el Blueprint. Los planes y la región (`virginia`, la más cercana a Ecuador) se cambian en `render.yaml` o en el panel de Render.

## 1. Preparar Firebase

En la consola de Firebase, en el proyecto que ya usa la app:

1. **Cuenta de servicio:** *Configuración del proyecto → Cuentas de servicio → Generar nueva clave privada*. Descarga el JSON. **Es un secreto:** no lo subas a ningún repositorio.
2. **Storage:** *Storage → Comenzar*. Anota el nombre del bucket (por ejemplo `tu-proyecto.firebasestorage.app`). Deja las reglas cerradas: el backend entra con la cuenta de servicio y nadie más lee las imágenes (RNF-03).
3. **App web** (para las notificaciones del navegador del panel): *Configuración del proyecto → General → Agregar app → Web*. Anota `apiKey`, `projectId`, `messagingSenderId` y `appId`.
4. **Clave VAPID:** *Configuración del proyecto → Cloud Messaging → Certificados web push → Generar par de claves*. Anota la clave pública.

## 2. Preparar el correo

Crea una cuenta en un servicio de envío por SMTP (por ejemplo **Brevo**, que tiene plan gratis):

1. Verifica el remitente (tu correo o tu dominio).
2. Genera una **clave SMTP**. Anota el servidor (`smtp-relay.brevo.com`), el usuario (login SMTP) y la clave.

## 3. Crear el Blueprint en Render

1. Crea una cuenta en Render y conecta tu GitHub con acceso a `APP_CANCHA_BACKEND` y `APP_CANCHA_WEB`.
2. *New → Blueprint*, elige `APP_CANCHA_BACKEND`. Render lee `render.yaml` y muestra los tres servicios.
3. Completa las variables marcadas para llenar. Las direcciones todavía no existen: usa los nombres que Render muestra (`canchapp-api`, `canchapp-panel`) y corrígelas en el paso 4 si cambian.

| Variable | Servicio | Valor |
|---|---|---|
| `CANCHAPP_CORS_ORIGENES` | api | `https://canchapp-panel.onrender.com` |
| `CANCHAPP_URL_PANEL` | api | `https://canchapp-panel.onrender.com` |
| `CANCHAPP_URL_INVITACION` | api | `https://canchapp-panel.onrender.com/crear-contrasena` |
| `CANCHAPP_URL_RECUPERACION` | api | `https://canchapp-api.onrender.com/recuperar-contrasena` |
| `CANCHAPP_ADMIN_EMAIL` | api | Correo del primer administrador |
| `CANCHAPP_ADMIN_CONTRASENA` | api | Su contraseña, de al menos 8 caracteres (cámbiala después en «Mi perfil») |
| `CANCHAPP_SMTP_HOST` | api | `smtp-relay.brevo.com` |
| `CANCHAPP_SMTP_USUARIO` / `CANCHAPP_SMTP_CONTRASENA` | api | Login y clave SMTP |
| `CANCHAPP_CORREO_REMITENTE` | api | `CanchApp <tu-remitente-verificado@…>` |
| `CANCHAPP_FIREBASE_BUCKET` | api | Nombre del bucket del paso 1.2 |
| `CANCHAPP_FIREBASE_WEB_API_KEY`, `_PROJECT_ID`, `_SENDER_ID`, `_APP_ID` | api | Datos de la app web del paso 1.3 |
| `CANCHAPP_FIREBASE_WEB_VAPID` | api | Clave del paso 1.4 |
| `CANCHAPP_API_ORIGEN` | panel | `https://canchapp-api.onrender.com` |

La base de datos, la clave del JWT (generada al azar) y el resto de las variables los completa el Blueprint.

4. **Archivo secreto de Firebase:** en `canchapp-api` → *Environment → Secret Files → Add*, nombre `firebase.json`, pega el contenido del JSON del paso 1.1. El backend lo lee de `/etc/secrets/firebase.json`.
5. Crea el Blueprint. El primer despliegue del backend tarda varios minutos (compila con Maven). Flyway crea las tablas y se crea el primer administrador.
6. Si Render asignó direcciones distintas (por ejemplo `canchapp-api-x1y2.onrender.com`), corrige las variables de la tabla y vuelve a desplegar.

## 4. Comprobar

| Qué | Cómo | Resultado esperado |
|---|---|---|
| Backend | Abre `https://canchapp-api.onrender.com/salud` | `{"estado":"ok"}` |
| Registro del arranque | *Logs* de `canchapp-api` | «Imágenes en Firebase Storage», «Push con Firebase Cloud Messaging» y «Notificaciones del navegador disponibles» |
| Panel | Abre `https://canchapp-panel.onrender.com` e inicia sesión con el primer administrador | Entra al tablero y la barra dice «En vivo» |
| API documentada | `https://canchapp-api.onrender.com/swagger-ui.html` | Swagger UI |

## 5. Compilar la app contra el ambiente

En `APP_CANCHA_MOVIL/local.properties` (no se versiona):

```properties
canchapp.api.url.release=https://canchapp-api.onrender.com/api/v1/
# Firma propia del APK (opcional para pruebas; obligatoria para la entrega)
canchapp.firma.archivo=C:/ruta/fuera/del/repo/canchapp.jks
canchapp.firma.clave=…
canchapp.firma.alias=canchapp
```

La clave de firma se crea una sola vez y se guarda **fuera del repositorio** (si se pierde, no se puede actualizar la app instalada):

```powershell
keytool -genkeypair -v -keystore C:/ruta/fuera/del/repo/canchapp.jks -alias canchapp -keyalg RSA -keysize 2048 -validity 10000
```

Compila con `./gradlew assembleRelease`. El APK queda en `app/build/outputs/apk/release/`: `app-release.apk` si está firmado, `app-release-unsigned.apk` si no (un APK sin firmar no se puede instalar). Instálalo en los celulares de prueba; se conectan por HTTPS desde cualquier red, sin cable ni `adb reverse`.

## 6. Actualizar el ambiente

- Cada fusión en la rama configurada (`desarrollo` por ahora) vuelve a desplegar el backend y el panel solos.
- Cuando exista `calidad` (PLANIFICACION §12.3), cambia `branch` en `render.yaml` a `calidad` para que el ambiente solo reciba lo que pasó a pruebas de aceptación.
- La app se vuelve a compilar e instalar a mano.

## Variables de entorno

Todas están documentadas en [`.env.example`](.env.example) y en [`render.yaml`](render.yaml). Para la base de datos se puede dar `CANCHAPP_DB_URL` completa o sus partes: `CANCHAPP_DB_HOST`, `CANCHAPP_DB_PUERTO`, `CANCHAPP_DB_NOMBRE`, `CANCHAPP_DB_USUARIO` y `CANCHAPP_DB_CONTRASENA`. La plataforma asigna el puerto del backend con `PORT`.
