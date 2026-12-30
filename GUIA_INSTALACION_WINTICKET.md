# Guía de instalación y despliegue de Winticket

Esta guía describe cómo actualizar el backend Spring Boot existente en EC2 y publicar el frontend Angular como PWA en S3 y CloudFront. Está adaptada al repositorio y a la infraestructura conversada; no confirma que todos los recursos o credenciales estén configurados actualmente.

## 1. Arquitectura y puntos importantes

```text
Navegador
  └─ HTTPS: winticketonline.com → CloudFront
       ├─ Angular y PWA → bucket S3 privado
       └─ /api/*, /oauth2/*, /login/oauth2/* y /raffle-images/*
            → HTTPS: api.winticketonline.com → ALB → EC2:8080
                                                       └─ RDS PostgreSQL privado
```

- Región de EC2, ALB y RDS: `sa-east-1` (São Paulo).
- Dominio de API previsto: `api.winticketonline.com`.
- EC2: servicio `winticket`, aplicación `/opt/winticket/app.jar`.
- Base de datos existente: RDS `winticket-db-v2`, base `TURIFA`, esquema `turifa`.
- Angular usa rutas **relativas** como `/api/raffles`. Publicar sus archivos sin configurar el reenvío en CloudFront **no conecta el frontend con la API**.
- La página estática que entrega Spring Boot no es el frontend Angular. Publicar una no actualiza la otra.
- Google sigue deshabilitado hasta configurarlo explícitamente. Wompi debe permanecer en `sandbox` durante las pruebas.

> **Seguridad:** una captura anterior expuso la contraseña de la base de datos. Trátala como comprometida y rótala en RDS/Secrets Manager; actualiza también el archivo privado de EC2 antes de reiniciar el servicio. Nunca compartas credenciales, tokens, el contenido completo del archivo de entorno ni capturas que los muestren.

## 2. Antes de empezar

1. Inicia RDS y espera el estado **Available**; inicia EC2 y espera que sus comprobaciones pasen. Confirma que el grupo de destino del ALB muestre **Healthy**.
2. Verifica permisos para RDS, EC2/Session Manager, S3, CloudFront, ACM y Route 53. Usa una identidad autorizada y permisos mínimos.
3. Ten acceso a una sesión de **Systems Manager → Session Manager → Start session** en EC2. Los comandos marcados **EC2** se ejecutan allí; los marcados **Windows** se ejecutan en PowerShell en el equipo de desarrollo.
4. En Windows, instala Java 21 y una versión de Node.js/npm compatible con el proyecto. El archivo `frontend/package-lock.json` exige Node `^22.22.3`, `^24.15.0` o `>=26.0.0` para Angular Build. Verifica:

   ```powershell
   java -version
   node --version
   npm --version
   ```

5. Se puede usar `mvnw.cmd` desde la raíz para Maven; la primera ejecución puede necesitar descargar Maven y dependencias. AWS CLI es necesaria para los comandos `aws` incluidos abajo; si no está instalada o no tienes permisos, usa la consola AWS para subir archivos. No instales ni configures credenciales en el repositorio.
6. Haz una instantánea o respaldo recuperable de RDS y guarda una copia del JAR actual antes de modificar producción. Acuerda una ventana de mantenimiento: reiniciar el backend interrumpe temporalmente las solicitudes.
7. El dump de producción contiene datos sensibles: no lo subas a un bucket público ni lo incluyas en Git. No restaures un dump sobre una base existente sin plan y autorización; podría sobrescribir datos.

## 3. Base de datos y migraciones

El proyecto usa `spring.jpa.hibernate.ddl-auto=validate`: **Hibernate valida el esquema; no crea ni actualiza las tablas de producción**. Las migraciones de este repositorio son SQL manuales, no una instalación completa de la base de datos.

### 3.1 Base existente

1. Conéctate de manera autorizada a la base `TURIFA` desde una ubicación con acceso privado a RDS. Por ejemplo, desde **EC2**, con el cliente PostgreSQL instalado y sustituyendo los marcadores por el endpoint y usuario de la consola RDS:

   ```bash
   PGSSLMODE=require psql -h ENDPOINT_RDS -p 5432 -U USUARIO_BD -d TURIFA -W
   ```

   Introduce la contraseña en el prompt oculto, no en la línea de comandos. `require` cifra la conexión; para verificar también la identidad del servidor usa `verify-full` con el certificado CA de RDS configurado y el endpoint DNS real.
2. Antes de aplicar cambios, toma un respaldo y revisa el estado actual. No pegues contraseñas en comandos, el chat o capturas.
3. Compara el esquema con las migraciones existentes en [database/migrations](database/migrations). Si aún no están aplicadas y son pertinentes, revísalas y ejecútalas en este orden; en `psql` puedes pegar el contenido completo del archivo SQL revisado:
   - `2026_12_07_allow_client_role.sql`
   - `2026_12_08_add_raffle_prize_image_url.sql`
   - `2026_12_08_add_purchase_receipt_notifications.sql`
   - `2026_12_10_add_google_user_identities.sql`
   - `2026_12_28_add_password_reset_tokens.sql`
   - `2026_12_29_add_minimum_tickets_per_order.sql`
   - `2026_12_30_add_ticket_sales_mode.sql`
4. Para la prueba de notificaciones, verifica particularmente:

   ```sql
   SELECT to_regclass('turifa.purchase_receipt_notifications') AS tabla_notificaciones;
   ```

   El resultado debe ser `turifa.purchase_receipt_notifications`. Para Google, comprueba igualmente `SELECT to_regclass('turifa.user_identities');`.
5. Sal de `psql` escribiendo `\q`.

Los archivos `IF NOT EXISTS` no corrigen automáticamente una tabla existente con columnas o restricciones incorrectas. Si hay dudas, compara el esquema con el SQL y detente ante cualquier error.

### 3.2 Instalación desde cero

Las migraciones dependen de tablas base como `orders`, `users`, `roles` y `raffles`. Primero se necesita un esquema base compatible y, si corresponde, una restauración autorizada y probada; después se aplican las migraciones pendientes. **No ejecutes solo estas migraciones sobre una base vacía.**

## 4. Compilar y probar el backend

**Windows — PowerShell**, desde la raíz `D:\turifa\turifa`:

```powershell
Set-Location D:\turifa\turifa
.\mvnw.cmd clean verify
```

No despliegues si el comando falla. Al finalizar correctamente, el JAR esperado es:

```text
D:\turifa\turifa\target\turifa-0.0.1-SNAPSHOT.jar
```

El wrapper puede descargar su versión de Maven. Si falla por Java, dependencias o acceso a la red, corrige el error antes de continuar; no omitas las pruebas para disimularlo.

## 5. Preparar EC2 y sus variables

### 5.1 Directorios y usuario

Si EC2 y el servicio ya están preparados, verifica y conserva su configuración. Para una instalación nueva en Amazon Linux, **EC2**:

```bash
java -version
id winticket || sudo useradd --system --no-create-home --shell /sbin/nologin winticket
sudo install -d -o root -g root -m 755 /opt/winticket
sudo install -d -o root -g root -m 700 /etc/winticket
sudo install -d -o winticket -g winticket -m 750 /var/lib/winticket/raffle-images
```

El servicio requiere Java 21 disponible como `/usr/bin/java`. Ajusta la unidad `systemd` solo si la instalación real usa otra ruta.

### 5.2 Archivo de entorno privado

**EC2**:

```bash
sudo nano /etc/winticket/winticket.env
```

Mantén o configura en ese archivo, con los valores reales escritos **directamente en el editor**:

| Grupo | Variables |
|---|---|
| RDS | `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `APP_DB_PASSWORD` |
| Imágenes | `APP_RAFFLE_IMAGES_DIRECTORY=/var/lib/winticket/raffle-images` |
| Administrador inicial | `APP_BOOTSTRAP_ADMIN_ENABLED=false` normalmente; habilítalo solo bajo un procedimiento controlado |
| Wompi | `APP_WOMPI_ENVIRONMENT=sandbox`, `APP_WOMPI_PUBLIC_KEY`, `APP_WOMPI_PRIVATE_KEY`, `APP_WOMPI_INTEGRITY_SECRET`, `APP_WOMPI_EVENTS_SECRET`, y si corresponde `APP_WOMPI_REDIRECT_URL` |
| Correo | `APP_SMTP_HOST`, `APP_SMTP_PORT`, `APP_SMTP_USERNAME`, `APP_SMTP_PASSWORD`, `APP_RECEIPT_EMAIL_FROM`; para recuperación de contraseña, `APP_SECURITY_PASSWORD_RESET_EMAIL_FROM` (o el remitente de comprobantes) y `APP_PUBLIC_BASE_URL`; si corresponde, `APP_SMTP_AUTH` y `APP_SMTP_STARTTLS` |
| WhatsApp | `APP_WHATSAPP_PHONE_NUMBER_ID`, `APP_WHATSAPP_ACCESS_TOKEN`, `APP_WHATSAPP_RECEIPT_TEMPLATE`, `APP_WHATSAPP_TEMPLATE_LANGUAGE`, opcionalmente `APP_WHATSAPP_GRAPH_API_VERSION` |
| Google, opcional | `APP_GOOGLE_LOGIN_ENABLED`, `APP_GOOGLE_CLIENT_ID`, `APP_GOOGLE_CLIENT_SECRET`, `APP_GOOGLE_REDIRECT_URI`, `APP_GOOGLE_SUCCESS_REDIRECT_URL`, `APP_GOOGLE_FAILURE_REDIRECT_URL` |

Los nombres y valores predeterminados están en [application.properties](src/main/resources/application.properties) y [application-prod.properties](src/main/resources/application-prod.properties). Mantén `APP_GOOGLE_LOGIN_ENABLED=false` hasta tener Google configurado. No sustituyas secretos existentes por valores vacíos o ficticios. El formato es `NOMBRE=valor`, una asignación por línea; usa el formato de `EnvironmentFile` de systemd y evita `export`.

Para guardar en `nano`: `Ctrl+O`, `Enter`, `Ctrl+X`. Después:

```bash
sudo chown root:root /etc/winticket/winticket.env
sudo chmod 600 /etc/winticket/winticket.env
```

No uses `cat`, `printenv` ni capturas de pantalla para compartir el archivo. Si rotaste la contraseña de RDS, asegúrate de que la nueva contraseña coincida en RDS y en este archivo antes del reinicio.

### 5.3 Requisitos de servicios externos

- **Wompi:** configura credenciales del mismo entorno sandbox, incluido el secreto de eventos y la llave privada. En el panel Wompi configura el webhook HTTPS `https://api.winticketonline.com/api/webhooks/wompi`. El backend verifica la firma y consulta la transacción a Wompi: EC2 necesita salida HTTPS y el ALB debe poder recibir el webhook.
- **Correo:** configura un proveedor SMTP funcional, remitente permitido y salida de red al puerto correspondiente. No supongas que la cuenta de AWS permite enviar por SMTP sin verificar restricciones del proveedor y de red.
- **WhatsApp:** se necesita WhatsApp Business Cloud API, teléfono y token válidos, acceso HTTPS desde EC2, y una plantilla aprobada en el idioma configurado. La plantilla predeterminada es `turifa_purchase_receipt`, idioma `es_CO`, con encabezado de **documento** y cinco parámetros de cuerpo: nombre, sorteo, números, total y código de orden.
- **Google:** si se habilita, registra en Google Cloud una URI de redirección que coincida exactamente con la usada. Para CloudFront con el dominio raíz, una opción es `https://winticketonline.com/login/oauth2/code/google`; configura `APP_GOOGLE_REDIRECT_URI` con esa misma URI y los redirects de éxito/fallo al frontend. Verifica HTTPS, cookies, encabezados de proxy y flujo completo antes de habilitarlo. Si se usa otro dominio, ajusta los valores de forma coherente.

## 6. Publicar y arrancar el backend

### 6.1 Transferir el JAR

Usa un bucket S3 **privado** de despliegue y un nombre de objeto identificable por versión. En la consola S3 sube el JAR compilado o, con AWS CLI configurada, ejecuta en **Windows** sustituyendo los marcadores:

```powershell
aws s3 cp D:\turifa\turifa\target\turifa-0.0.1-SNAPSHOT.jar s3://BUCKET-PRIVADO-DESPLIEGUE/backend/winticket-nueva-version.jar --region sa-east-1
```

En **EC2**, con AWS CLI y un rol que permita leer solo el objeto necesario:

```bash
aws s3 cp s3://BUCKET-PRIVADO-DESPLIEGUE/backend/winticket-nueva-version.jar /tmp/winticket-nueva-version.jar --region sa-east-1
```

Sustituye el bucket y el nombre del archivo en ambos comandos. Si EC2 no tiene acceso S3 por rol o conectividad, resuélvelo antes de continuar. No expongas el bucket públicamente.

### 6.2 Instalar y arrancar

En **EC2**, después de comprobar que el archivo descargado existe:

```bash
test -s /tmp/winticket-nueva-version.jar
```

Solo si el comando anterior terminó sin error:

```bash
if [ -f /opt/winticket/app.jar ]; then sudo cp -p /opt/winticket/app.jar /opt/winticket/app.jar.anterior; fi
sudo install -o root -g root -m 644 /tmp/winticket-nueva-version.jar /opt/winticket/app.jar
```

Para una instalación nueva, sube también la unidad [winticket.service](infrastructure/systemd/winticket.service) al bucket privado. Desde **Windows**:

```powershell
aws s3 cp D:\turifa\turifa\infrastructure\systemd\winticket.service s3://BUCKET-PRIVADO-DESPLIEGUE/backend/winticket.service --region sa-east-1
```

En **EC2**, descarga e instala esa unidad, después de revisar que las rutas y el usuario coincidan con el servidor:

```bash
aws s3 cp s3://BUCKET-PRIVADO-DESPLIEGUE/backend/winticket.service /tmp/winticket.service --region sa-east-1
sudo install -o root -g root -m 644 /tmp/winticket.service /etc/systemd/system/winticket.service
```

Para una instalación existente, compara primero la unidad instalada y no sobrescribas ajustes específicos sin revisarlos. Después, tanto en instalaciones nuevas como existentes:

```bash
sudo systemctl daemon-reload
sudo systemctl enable winticket
sudo systemctl restart winticket
sudo systemctl --no-pager --full status winticket
sudo journalctl -u winticket -n 80 --no-pager
```

Revisa los registros sin compartir datos personales ni secretos. La unidad inicia el perfil `prod` y permite escritura en `/var/lib/winticket`.

### 6.3 ALB, red y DNS

1. El security group del ALB recibe HTTPS 443; si usas HTTP 80, redirígelo a HTTPS.
2. El security group de EC2 permite el puerto del backend, normalmente 8080, **solo desde el security group del ALB**. RDS permite PostgreSQL 5432 solo desde EC2 u otros clientes autorizados.
3. El listener HTTPS del ALB usa un certificado ACM válido para `api.winticketonline.com` en la región del ALB y reenvía al grupo de destino de EC2.
4. Configura la comprobación de salud del grupo de destino con `/api/auth/google/enabled` y espera `Healthy`.
5. En Route 53, el registro de `api.winticketonline.com` apunta como alias al ALB.

### 6.4 Validación del backend

En **EC2**:

```bash
curl -i http://localhost:8080/api/auth/google/enabled
curl -i http://localhost:8080/api/raffles
```

Desde **Windows**, fuera de EC2:

```powershell
curl.exe -i https://api.winticketonline.com/api/auth/google/enabled
curl.exe -i https://api.winticketonline.com/api/raffles
```

Se espera HTTP 200; `{"enabled":false}` solo indica que Google está desactivado, no que las notificaciones funcionen. Un 503 del ALB puede indicar que no hay destinos saludables: revisa estado, puerto, red y logs.

### 6.5 Reversión

Si hay un fallo tras desplegar, un operador puede restaurar el JAR anterior guardado en `/opt/winticket/app.jar.anterior` y reiniciar el servicio, siempre que sea compatible con el esquema actual. Una reversión del JAR **no revierte migraciones**: evalúa compatibilidad y respaldos antes de actuar. No borres datos para resolver un fallo de arranque.

### 6.6 Protección y alertas

- La aplicación limita por IP el login, la recuperación de contraseña y las reservas (respuesta 429). Los contadores viven en memoria de cada instancia.
- **Pendiente antes de crecer: AWS WAF** (tiene costo mensual; se aplazó). Además, el ALB acepta conexiones directas, que evitan CloudFront y permiten falsear la IP. Al configurar el webhook de producción de Wompi, considera apuntarlo al dominio principal y limitar el security group del ALB a la lista de prefijos de CloudFront.
- Alarmas de CloudWatch `winticket-*` notifican al tema SNS `winticket-alertas`; requiere una suscripción de correo confirmada.

## 7. Compilar y publicar Angular

### 7.1 Build local

**Windows — PowerShell**:

```powershell
Set-Location D:\turifa\turifa\frontend
npm ci
npm test -- --watch=false
npm run build
```

Si falla `npm ci`, verifica la versión de Node/npm y el mensaje de error. No publiques si fallan las pruebas o el build. El contenido a subir está en:

```text
D:\turifa\turifa\frontend\dist\frontend\browser
```

Debe incluir `index.html`, `manifest.webmanifest`, `ngsw.json`, `ngsw-worker.js`, archivos JS/CSS e iconos. Sube el **contenido** de `browser`, no la carpeta contenedora como prefijo adicional.

### 7.2 S3 y CloudFront

1. Crea un bucket S3 privado para el frontend; mantén activado el bloqueo de acceso público. No publiques allí el JAR, dumps ni secretos.
2. Crea una distribución CloudFront con origen S3 usando **Origin Access Control (OAC)** y aplica la política de bucket que la consola proponga para esa distribución.
3. Configura `index.html` como **Default root object** y el comportamiento predeterminado hacia el origen S3. Redirige HTTP a HTTPS. Para simplificar las actualizaciones de la PWA, utiliza inicialmente la política administrada **CachingDisabled**; optimiza la caché solo después de comprobar las actualizaciones.
4. Para el dominio raíz y, si se usará, `www`, añade los nombres alternativos en CloudFront. El certificado ACM para CloudFront debe estar emitido en **us-east-1** e incluir esos nombres. Valídalo mediante DNS.
5. No configures una página de error global que convierta errores 401/403/404 de la API en `index.html` con HTTP 200. Las rutas del backend deben conservar sus respuestas reales.

### 7.3 Reenvío al backend: obligatorio

Agrega un segundo origen CloudFront de tipo **custom origin**, con nombre `api.winticketonline.com`, protocolo HTTPS y verificación de certificado válida. No uses un bucket como origen de API.

Crea comportamientos específicos para los siguientes patrones, todos apuntando al origen del backend:

| Patrón | Uso |
|---|---|
| `/api/*` | Sorteos, CSRF, reservas, pagos, sesión y webhooks |
| `/oauth2/*` | Inicio de sesión Google, si se habilita |
| `/login/oauth2/*` | Retorno OAuth de Google |
| `/raffle-images/*` | Imágenes almacenadas en EC2 |
| `/images/*` | Rutas de imágenes estáticas del backend, si se utilizan |

Para `/api/*`, permite todos los métodos HTTP que ofrece CloudFront, incluidos POST y PATCH; para las otras rutas permite como mínimo los métodos que utiliza cada flujo. Usa **CachingDisabled** y una política de solicitudes de origen que reenvíe cookies, parámetros de consulta y encabezados necesarios para CSRF y autenticación, por ejemplo la política administrada **AllViewerExceptHostHeader**. No reenvíes al origen API un `Host` que no coincida con su certificado; valida también la configuración confiable de `X-Forwarded-*`.

La sesión, el token CSRF y Google deben funcionar bajo el mismo dominio visible del frontend. Probar solo `api.winticketonline.com` **no valida** el enrutamiento del frontend. Verifica después con herramientas de red del navegador que las solicitudes vayan al dominio del frontend y que cookies y redirecciones funcionen. Si existen nuevas rutas públicas en el backend, agrega sus comportamientos antes de usarlas.

### 7.4 Subir archivos

Con AWS CLI autorizada, desde **Windows**, sustituye el bucket privado y el ID de distribución:

```powershell
Set-Location D:\turifa\turifa\frontend
aws s3 cp .\dist\frontend\browser s3://BUCKET-PRIVADO-FRONTEND/ --recursive --cache-control "no-cache" --region sa-east-1
aws s3 cp .\dist\frontend\browser\manifest.webmanifest s3://BUCKET-PRIVADO-FRONTEND/manifest.webmanifest --content-type "application/manifest+json" --cache-control "no-cache" --region sa-east-1
aws cloudfront create-invalidation --distribution-id ID_DISTRIBUCION --paths "/*"
```

Espera a que termine la invalidación. Si cargas con la consola, comprueba también el tipo de contenido del manifiesto y que HTML, `ngsw.json` y el service worker no queden con una caché prolongada. Mantén juntos los archivos del mismo build; no elimines versiones anteriores de archivos mientras puedan ser requeridas por clientes con una versión PWA anterior.

### 7.5 DNS y validación

1. En Route 53 crea el alias del dominio raíz hacia CloudFront; añade `www` si fue incluido en la distribución y el certificado.
2. Abre `https://winticketonline.com`. Confirma que cargan los sorteos, las imágenes y los enlaces de redes sociales.
3. En las herramientas del navegador revisa **Network**: `/api/raffles` debe responder JSON y HTTP 200 desde el mismo dominio del frontend; no debe responder HTML de S3 ni datos cacheados.
4. En **Application → Manifest / Service Workers**, comprueba el manifiesto, los iconos y el registro del service worker. Prueba la opción de instalación en un navegador compatible. La PWA solo registra el service worker en producción y HTTPS o localhost.
5. Prueba cerrar y abrir la aplicación instalada y, después de una primera carga completa, la interfaz sin conexión. Iniciar sesión, reservar, pagar y consultar información actual requieren conexión; la caché no confirma disponibilidad de boletos.
6. Si activas Google, prueba en navegador normal y ventana privada el inicio de sesión, retorno al frontend y cierre de sesión.

## 8. Prueba de pago y notificaciones

> Una transacción sandbox no cobra dinero real, pero si utiliza la base de producción puede marcar la orden como pagada y ocupar un boleto real. Usa preferiblemente una rifa y base aisladas o una rifa de prueba autorizada.

1. Confirma que el backend correcto esté desplegado, que la tabla de notificaciones exista y que Wompi, SMTP y WhatsApp estén configurados. Evita usar datos de terceros.
2. Confirma que Wompi esté en `sandbox`, que la llave pública comience por `pub_test_` y que las demás credenciales pertenezcan al mismo entorno. Verifica el webhook y conectividad de salida.
3. En la interfaz, crea **una** reserva con un correo y teléfono que controles. El correo es opcional; sin él no se crea una notificación EMAIL. Usa el formato internacional del teléfono.
4. Prepara el checkout. Si devuelve 401/403/503, o la llave no es `pub_test_`, **detente y no pagues**. La regla de checkout público existe en el código local, pero debe validarse en la versión y configuración realmente desplegadas.
5. Completa el pago mediante los datos de prueba oficiales de Wompi sandbox. Espera el webhook; comprueba que la orden pase a `PAID`. No envíes webhooks falsos ni cambies estados directamente en SQL.
6. Espera al menos un ciclo de despacho —por defecto 60 segundos— y consulta la orden de prueba en RDS, sustituyendo el marcador:

   ```sql
   SELECT o.order_code, n.channel, n.status, n.attempt_count, n.sent_at, n.last_error
   FROM turifa.purchase_receipt_notifications n
   JOIN turifa.orders o ON o.order_id = n.order_id
   WHERE o.order_code = 'CODIGO_DE_LA_ORDEN_DE_PRUEBA'
   ORDER BY n.channel;
   ```

7. Para ambos canales debe haber filas `EMAIL` y `WHATSAPP`. `SENT` indica que la aplicación registró el envío al proveedor; comprueba además la recepción real en el buzón y el teléfono. `PENDING` puede indicar reintento; `FAILED` requiere revisar `last_error`, configuración y logs sin difundir información personal. El sistema reintenta hasta ocho veces.

En la versión actual, el texto del correo de comprobante todavía menciona **Turifa**. Revísalo antes de enviar comunicaciones a clientes reales.

## 9. Operación y diagnóstico

| Síntoma | Revisión inicial |
|---|---|
| ALB responde 503 | RDS y EC2 encendidos, servicio activo, puerto 8080, health check y security groups. |
| Backend no arranca | `journalctl`, conexión y credenciales RDS, esquema y migraciones, ruta del JAR y Java 21. |
| Checkout responde 401 | Verificar versión realmente desplegada, regla de seguridad, autenticación/CSRF y comportamientos CloudFront; no asumir que es un fallo de Wompi. |
| Frontend carga pero `/api` falla o devuelve HTML | Revisar origen y orden de comportamientos CloudFront, métodos permitidos y caché deshabilitada para API. |
| Google falla al regresar | URI de retorno idéntica en Google y backend, comportamiento CloudFront, cookies, HTTPS y encabezados del proxy. |
| Pago aprobado pero orden no cambia | Webhook de sandbox, secreto de eventos, llave privada, conectividad HTTPS y logs del backend. |
| Notificación no se recibe | Estado en la tabla, credenciales, salida a SMTP/Meta, plantilla aprobada, proveedor y destinatario. |
| PWA no muestra versión nueva | `ngsw.json`, worker y manifiesto correctos, caché/invalidación y herramientas de aplicación del navegador. |

Las imágenes de premios residen actualmente en el disco de EC2. Define respaldo y almacenamiento persistente/compartido antes de depender de ellas en producción; sustituir o perder la instancia puede hacerlas inaccesibles. Conserva respaldos de RDS, monitoreo y alertas. Detener EC2 y RDS reduce cómputo, pero ALB, NAT Gateway, almacenamiento, respaldos y otros recursos pueden seguir generando cargos.
