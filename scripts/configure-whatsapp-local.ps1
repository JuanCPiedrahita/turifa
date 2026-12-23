$ErrorActionPreference = 'Stop'

$phoneNumberId = Read-Host 'Phone Number ID de Meta (Administración de la API, no el numero telefonico)'
if ([string]::IsNullOrWhiteSpace($phoneNumberId)) {
    throw 'El Phone Number ID es obligatorio.'
}

$secureToken = Read-Host 'Token de acceso de WhatsApp' -AsSecureString
$tokenPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureToken)
try {
    $accessToken = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($tokenPointer)
}
finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($tokenPointer)
}
if ([string]::IsNullOrWhiteSpace($accessToken)) {
    throw 'El token de acceso es obligatorio.'
}

$settings = @{
    APP_WHATSAPP_PHONE_NUMBER_ID   = $phoneNumberId.Trim()
    APP_WHATSAPP_ACCESS_TOKEN       = $accessToken
    APP_WHATSAPP_GRAPH_API_VERSION  = 'v22.0'
    APP_WHATSAPP_RECEIPT_TEMPLATE   = 'turifa_purchase_receipt'
    APP_WHATSAPP_TEMPLATE_LANGUAGE  = 'es_CO'
}

foreach ($entry in $settings.GetEnumerator()) {
    [Environment]::SetEnvironmentVariable($entry.Key, $entry.Value, 'User')
}

Write-Host 'Configuración de WhatsApp guardada para nuevas sesiones locales.' -ForegroundColor Green
Write-Host 'Reinicia el backend para aplicar los cambios.' -ForegroundColor Yellow
