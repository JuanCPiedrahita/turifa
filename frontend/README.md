# Turifa Angular

Interfaz pública de Turifa construida con Angular. Consume la API del backend Spring Boot para listar sorteos, consultar y buscar números disponibles, crear reservas y permitir que los clientes inicien sesión y consulten las órdenes de sus sorteos.

Cada tarjeta muestra el porcentaje de boletos vendidos sobre el total del rango del sorteo. Las reservas pendientes no se cuentan como ventas. La API debe proporcionar `soldTickets`; despliega el backend actualizado antes del frontend.

Los términos están en `frontend/public/terminos.html` y `src/main/resources/static/terminos.html` desde la raíz del repositorio; mantén ambas copias iguales. La reserva no exige una aceptación adicional mediante casilla.

Las cuentas de cliente deben ser creadas previamente por un administrador. El acceso está en el botón **Acceso clientes** del encabezado.

## Comprobantes de compra

Después de que Wompi confirma un pago, el backend crea comprobantes PDF con el nombre del comprador, sorteo, orden, total pagado y números comprados. Se envían por correo cuando el comprador lo proporcionó y por WhatsApp a su teléfono. Los envíos pendientes se reintentan hasta ocho veces.

Antes de desplegar:

1. Desde la raíz del repositorio, aplica `database/migrations/2026_12_08_add_purchase_receipt_notifications.sql`.
2. Configura SMTP con `APP_SMTP_HOST`, `APP_SMTP_PORT`, `APP_SMTP_USERNAME`, `APP_SMTP_PASSWORD` y `APP_RECEIPT_EMAIL_FROM`. `APP_SMTP_AUTH` y `APP_SMTP_STARTTLS` permiten ajustar la autenticación y TLS.
3. Configura WhatsApp Business Cloud API con `APP_WHATSAPP_PHONE_NUMBER_ID` y `APP_WHATSAPP_ACCESS_TOKEN`. Ajusta `APP_WHATSAPP_GRAPH_API_VERSION` si es necesario.
4. Crea y aprueba una plantilla de WhatsApp para idioma `es_CO` (ajustable con `APP_WHATSAPP_TEMPLATE_LANGUAGE`) llamada `turifa_purchase_receipt` (ajustable con `APP_WHATSAPP_RECEIPT_TEMPLATE`). Debe tener encabezado de tipo documento y cinco variables de cuerpo, en este orden: nombre del cliente, sorteo, números, total y código de orden.

Los teléfonos de 10 dígitos se interpretan como números de Colombia (+57); otros países deben incluir el código internacional. Si un comprador no proporciona correo, recibirá el comprobante por WhatsApp solamente. Los secretos y credenciales deben definirse como variables de entorno, nunca en el repositorio.

## Desarrollo local

1. Inicia el backend Spring Boot en `http://localhost:8080`.
2. Desde esta carpeta, instala dependencias e inicia Angular:

   ```bash
   npm install
   npm start
   ```

3. Abre `http://localhost:4200`. El proxy de desarrollo reenvía `/api` y `/raffle-images` a Spring Boot.

Para producción, sirve el build Angular y configura el servidor/reverse proxy para enviar `/api` y `/raffle-images` al backend. La interfaz usa rutas API relativas para que ambos servicios puedan desplegarse bajo el mismo origen.

## Compilar

```bash
npm run build
```
