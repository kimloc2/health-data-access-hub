# Walking skeleton tests for the Health Data Access Hub.
# Requires: docker compose up (Postgres, Keycloak, Kafka) and access-api running on port 8080.
# Run: powershell -ExecutionPolicy Bypass -File .\scripts\test-skeleton.ps1

$ErrorActionPreference = 'Stop'
$script:failedTests = 0

# Addresses of Keycloak's token endpoint and of the API
$tokenUrl = "http://localhost:8180/realms/health-hub/protocol/openid-connect/token"
$apiUrl = "http://localhost:8080"

# Gets an access token from Keycloak for a test user.
# Uses the password grant: fine for local tests only, never for production
# (production uses Authorization Code + PKCE via the browser).
function Get-Token($userName, $password) {
    # Form fields Keycloak expects
    $form = @{
        grant_type = "password"
        client_id  = "hub-cli"
        username   = $userName
        password   = $password
    }
    # POST the form and return only the access token
    $result = Invoke-RestMethod -Method Post -Uri $tokenUrl -Body $form -TimeoutSec 15
    return $result.access_token
}

# Calls the API and returns only the HTTP status code (also for 4xx/5xx errors)
function Get-StatusCode($method, $url, $token, $body) {
    # Add the Bearer token header only when we have a token
    $headers = @{}
    if ($token) {
        $headers["Authorization"] = "Bearer $token"
    }
    try {
        $response = Invoke-WebRequest -Method $method -Uri $url -Headers $headers -Body $body -ContentType "application/json" -UseBasicParsing -TimeoutSec 15
        return [int]$response.StatusCode
    }
    catch {
        # PowerShell throws on 4xx/5xx; read the status code from the error
        if ($null -eq $_.Exception.Response) {
            throw
        }
        return [int]$_.Exception.Response.StatusCode
    }
}

# Prints PASS or FAIL for one test
function Test-Result($testId, $description, $expected, $actual) {
    if ($expected -eq $actual) {
        Write-Host "PASS $testId $description (expected $expected, got $actual)" -ForegroundColor Green
    }
    else {
        $script:failedTests += 1
        Write-Host "FAIL $testId $description (expected $expected, got $actual)" -ForegroundColor Red
    }
}

# Request bodies: one valid, one with an unknown dataset, one with an empty purpose
$periodFrom = [DateTimeOffset]::UtcNow.AddDays(1).ToString("o")
$periodTo = [DateTimeOffset]::UtcNow.AddDays(30).ToString("o")
$validBody = @{ datasetId = "LAB-2025"; purpose = "Study of kidney function trends"; periodFrom = $periodFrom; periodTo = $periodTo } | ConvertTo-Json -Compress
$unknownDatasetBody = @{ datasetId = "DOES-NOT-EXIST"; purpose = "Test"; periodFrom = $periodFrom; periodTo = $periodTo } | ConvertTo-Json -Compress
$emptyPurposeBody = @{ datasetId = "LAB-2025"; purpose = ""; periodFrom = $periodFrom; periodTo = $periodTo } | ConvertTo-Json -Compress

# Tokens for the two test users
$researcherToken = Get-Token "researcher1" "researcher1"
$officerToken = Get-Token "officer1" "officer1"

# T0: health endpoint is open for monitoring
Test-Result "T0" "Health check without token" 200 (Get-StatusCode "Get" "$apiUrl/actuator/health" $null $null)

# T1: no token -> 401 Unauthorized
Test-Result "T1" "Submit without token" 401 (Get-StatusCode "Post" "$apiUrl/applications" $null $validBody)

# T2: wrong role (case officer) -> 403 Forbidden
Test-Result "T2" "Submit as case officer" 403 (Get-StatusCode "Post" "$apiUrl/applications" $officerToken $validBody)

# T3: unknown dataset -> 400 Bad Request
Test-Result "T3" "Submit unknown dataset" 400 (Get-StatusCode "Post" "$apiUrl/applications" $researcherToken $unknownDatasetBody)

# T4: empty purpose -> 400 Bad Request (validation)
Test-Result "T4" "Submit empty purpose" 400 (Get-StatusCode "Post" "$apiUrl/applications" $researcherToken $emptyPurposeBody)

# T5: researcher with valid body -> 201 Created
Test-Result "T5" "Submit as researcher" 201 (Get-StatusCode "Post" "$apiUrl/applications" $researcherToken $validBody)

# T6: a valid token must not unlock an unlisted endpoint.
Test-Result "T6" "Unlisted endpoint with valid token" 403 (Get-StatusCode "Get" "$apiUrl/not-allowed" $researcherToken $null)

# T7: malformed bearer token must be rejected.
Test-Result "T7" "Invalid bearer token" 401 (Get-StatusCode "Post" "$apiUrl/applications" "not-a-jwt" $validBody)

# Reminder of the end-to-end check that this script cannot see
Write-Host ""
Write-Host "Now check: access-api should log 'Published event'. Use Kafka UI to inspect the event."
if ($script:failedTests -gt 0) {
    Write-Host "$script:failedTests test(s) failed." -ForegroundColor Red
    exit 1
}
Write-Host 'All 8 HTTP tests passed.' -ForegroundColor Green
exit 0
