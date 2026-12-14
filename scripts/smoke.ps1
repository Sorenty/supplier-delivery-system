$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8080'
$rid = 'smoke-' + [guid]::NewGuid().ToString()
$headers = @{'X-Request-ID'=$rid}
function Wait-Until($action, $description) {
  for ($i=0; $i -lt 40; $i++) {
    try { $result = & $action; if ($result) { return $result } } catch {}
    Start-Sleep -Seconds 1
  }
  throw "Timeout: $description"
}
foreach ($path in @('/actuator/health','/health/supplier','/health/order','/health/delivery')) {
  $null = Wait-Until { if ((Invoke-RestMethod "$base$path" -TimeoutSec 5).status -eq 'UP') { $true } } "health $path"
}
$body = @{productId=1;quantity=2;address='Smoke test address'} | ConvertTo-Json
$order = Invoke-RestMethod "$base/api/orders" -Method Post -Headers $headers -ContentType 'application/json' -Body $body -TimeoutSec 15
$id = $order.id
Write-Host "Order $id requestId=$rid"
$delivery = Wait-Until { Invoke-RestMethod "$base/api/deliveries/by-order/$id" -TimeoutSec 5 } 'delivery created'
$null = Wait-Until { if ((Invoke-RestMethod "$base/api/orders/$id" -TimeoutSec 5).status -eq 'DELIVERY_CREATED') { $true } } 'order delivery created'
$null = Invoke-RestMethod "$base/api/orders/$id/replay-event" -Method Post -TimeoutSec 5
$null = Wait-Until { if ((docker compose logs --since 5m delivery-service | Out-String) -match "DUPLICATE ignored[^\r\n]*$id") { $true } } 'duplicate consumed'
$allDeliveries = Invoke-RestMethod "$base/api/deliveries" -TimeoutSec 5
$count = @($allDeliveries | Where-Object {$_.order_id -eq $id}).Count
if ($count -ne 1) { throw "Expected one delivery, got $count" }
foreach ($status in @('IN_TRANSIT','DELIVERED')) {
  $null = Invoke-RestMethod "$base/api/deliveries/$($delivery.id)/status" -Method Patch -Headers $headers -ContentType 'application/json' -Body (@{status=$status}|ConvertTo-Json) -TimeoutSec 5
  $null = Wait-Until { if ((Invoke-RestMethod "$base/api/orders/$id" -TimeoutSec 5).status -eq $status) {$true} } "order status $status"
}
$sse = curl.exe -fsSN --max-time 10 "$base/api/orders/$id/events" | Out-String
if ($LASTEXITCODE -ne 0) { throw 'SSE failed' }
foreach ($status in @('CREATED','DELIVERY_CREATED','IN_TRANSIT','DELIVERED')) { if ($sse -notmatch ('"status":"'+$status+'"')) { throw "SSE missing $status" } }
Write-Host $sse
Write-Host 'PASS: order, broker, idempotency, delivery transitions, SSE.' -ForegroundColor Green
