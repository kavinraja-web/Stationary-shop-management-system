param(
    [string]$Port = "COM3",
    [int]$Baud = 9600,
    [string]$ApiUrl = "http://localhost:8085/api/rfid/scan"
)

Write-Host "Starting Windows USB Serial -> Docker RFID Bridge ($Port @ $Baud -> $ApiUrl)" -ForegroundColor Cyan
Write-Host "Make sure Arduino Serial Monitor is CLOSED before running. Press Ctrl+C to stop." -ForegroundColor Yellow

$serial = New-Object System.IO.Ports.SerialPort $Port, $Baud, "None", 8, "One"
$serial.ReadTimeout = 500
$serial.DtrEnable = $false
$serial.RtsEnable = $false

try {
    $serial.Open()
    Write-Host "Connected to $Port. Waiting for RFID card scans..." -ForegroundColor Green
    while ($true) {
        try {
            $line = $serial.ReadLine().Trim()
            if (-not $line) { continue }
            if ($line -match '^(?:RFID|.*UID[^:]*)\s*:\s*([0-9A-Fa-f:\-\s]{8,48})$' -or $line -match '^([0-9A-Fa-f\s]{8,40})$') {
                $uid = ($Matches[1] -replace '[\s:-]+', '').ToUpper()
                if ($uid.Length -ge 4) {
                    $body = @{ uid = $uid } | ConvertTo-Json -Compress
                    try {
                        $resp = Invoke-RestMethod -Uri $ApiUrl -Method Post -ContentType "application/json" -Body $body
                        Write-Host "[SCAN] $uid -> $($resp.status): $($resp.message)" -ForegroundColor Green
                    } catch {
                        $statusCode = $_.Exception.Response.StatusCode.value__
                        Write-Host "[SCAN] $uid -> HTTP $statusCode" -ForegroundColor Yellow
                    }
                }
            }
        } catch [System.TimeoutException] {
            # Normal read poll timeout
        }
    }
} finally {
    if ($serial.IsOpen) { $serial.Close() }
}
