# Pausa y reactivación de Winticket en AWS

Estado al 30 de diciembre de 2026: **proyecto en pausa**. Región `sa-east-1`, cuenta `532561860293`.

## 1. Antes de reactivar

No reactives las ventas sin la autorización de la rifa, la política de tratamiento de datos publicada y los términos actualizados con la resolución.

## 2. Qué se eliminó y qué se conservó

| Eliminado | Conservado |
|---|---|
| NAT Gateway `winticket-nat` y sus IP | EC2 `i-010d3c8e96469936f` (detenida), con la aplicación y su configuración |
| Balanceador `winticket-alb` | Snapshot `winticket-db-v2-pausa-20261230` |
| Registro DNS `api.winticketonline.com` | Target group, security groups, subredes y tabla de rutas |
| Instancia RDS `winticket-db-v2` | CloudFront, buckets S3, certificados, zona DNS y dominio |

Copia de la configuración anterior: `s3://winticketonline/rollback/pausa-20261230/` (`config/` y `frontend/`).

## 3. Reactivación

Tiempo aproximado: 1 hora. Usa PowerShell, en orden y sin cerrar la ventana.

```powershell
aws login --region sa-east-1
$env:AWS_PAGER = ""
$env:AWS_REGION = "sa-east-1"
```

### 3.1 Base de datos

Se restaura con el mismo identificador para conservar la dirección que ya usa la aplicación. Los usuarios y contraseñas de la base vienen en el snapshot.

```powershell
aws rds restore-db-instance-from-db-snapshot --db-instance-identifier winticket-db-v2 `
  --db-snapshot-identifier winticket-db-v2-pausa-20261230 --db-instance-class db.t3.micro `
  --db-subnet-group-name winticket-private-a --vpc-security-group-ids sg-0e20e220d39f6d9db `
  --no-publicly-accessible --no-multi-az --deletion-protection
aws rds wait db-instance-available --db-instance-identifier winticket-db-v2
aws rds modify-db-instance --db-instance-identifier winticket-db-v2 `
  --backup-retention-period 7 --manage-master-user-password --apply-immediately
```

### 3.2 NAT Gateway

Se crea en una sola zona, que cuesta cerca de la mitad que el regional anterior y es suficiente para un solo servidor.

```powershell
$eip = aws ec2 allocate-address --domain vpc --query AllocationId --output text
$nat = aws ec2 create-nat-gateway --subnet-id subnet-029f934945a822c76 --allocation-id $eip `
  --query NatGateway.NatGatewayId --output text
aws ec2 wait nat-gateway-available --nat-gateway-ids $nat
aws ec2 replace-route --route-table-id rtb-01a70f6821d8f476e `
  --destination-cidr-block 0.0.0.0/0 --nat-gateway-id $nat
```

### 3.3 Balanceador

```powershell
$tg = "arn:aws:elasticloadbalancing:sa-east-1:532561860293:targetgroup/winticket-backend-tg/6ae7d411b669563b"
$cert = "arn:aws:acm:sa-east-1:532561860293:certificate/bd03a572-3f21-4ecf-a3a5-7ba317e6c873"
$alb = aws elbv2 create-load-balancer --name winticket-alb --scheme internet-facing `
  --subnets subnet-029f934945a822c76 subnet-0ae7cd4cb8832f3a9 --security-groups sg-0dee847a2f401800f `
  --query "LoadBalancers[0]" --output json | ConvertFrom-Json
aws elbv2 create-listener --load-balancer-arn $alb.LoadBalancerArn --protocol HTTPS --port 443 `
  --certificates CertificateArn=$cert --ssl-policy ELBSecurityPolicy-TLS13-1-2-Res-PQ-2025-09 `
  --default-actions Type=forward,TargetGroupArn=$tg
aws elbv2 create-listener --load-balancer-arn $alb.LoadBalancerArn --protocol HTTP --port 80 `
  --default-actions "Type=redirect,RedirectConfig={Protocol=HTTPS,Port=443,StatusCode=HTTP_301}"
```

### 3.4 DNS de la API

```powershell
$zone = aws route53 list-hosted-zones-by-name --dns-name winticketonline.com --query "HostedZones[0].Id" --output text
$change = @{ Changes = @(@{ Action = "UPSERT"; ResourceRecordSet = @{
  Name = "api.winticketonline.com."; Type = "A"
  AliasTarget = @{ HostedZoneId = $alb.CanonicalHostedZoneId; DNSName = "dualstack.$($alb.DNSName)"; EvaluateTargetHealth = $true }
} }) } | ConvertTo-Json -Depth 6
[IO.File]::WriteAllText("$env:TEMP\api-dns.json", $change)
aws route53 change-resource-record-sets --hosted-zone-id $zone --change-batch "file://$env:TEMP\api-dns.json"
```

### 3.5 Servidor

```powershell
aws ec2 start-instances --instance-ids i-010d3c8e96469936f
aws ec2 wait instance-running --instance-ids i-010d3c8e96469936f
aws elbv2 wait target-in-service --target-group-arn $tg
curl.exe -i https://api.winticketonline.com/api/raffles
```

Continúa solo si la última orden responde `200`.

### 3.6 Sitio web

Reemplaza la página "Próximamente" por el sitio anterior. El orden importa.

```powershell
$src = "s3://winticketonline/rollback/pausa-20261230/frontend"
$dst = "s3://winticketonline-frontend-532561860293"
aws s3 cp $src $dst --recursive --exclude index.html --exclude ngsw.json
aws s3 cp "$src/ngsw.json" "$dst/ngsw.json"
aws s3 cp "$src/index.html" "$dst/index.html"
aws cloudfront create-invalidation --distribution-id E1F0BY1BUEZ3T3 --paths "/*"
```

### 3.7 Alarmas

```powershell
$alarms = (aws cloudwatch describe-alarms --alarm-name-prefix winticket- --query "MetricAlarms[].AlarmName" --output text) -split "\s+"
aws cloudwatch enable-alarm-actions --alarm-names $alarms
```

El correo de alertas debe tener la suscripción confirmada en SNS (tema `winticket-alertas`).

## 4. Comprobaciones finales

- Abrir `https://winticketonline.com` y `https://winticketonline.com/admin/index.html`.
- Iniciar sesión como administrador.
- Crear un sorteo de prueba, reservar un número y pagar con Wompi en modo de pruebas.
- Confirmar que llegan el comprobante y los correos.
- Pendientes antes de vender: Wompi en producción, política de datos, alertas de errores de la aplicación, usuario IAM en lugar de root y, al crecer, AWS WAF.

## 5. Costos

| Estado | Aproximado al mes |
|---|---|
| En pausa | US$5 |
| Activo (con NAT en una sola zona) | US$160 |

Son estimaciones a partir de la facturación de diciembre de 2026. Para volver a pausar, repite la sección 2: crea primero un snapshot y verifica que quede `available` antes de eliminar la base de datos.
