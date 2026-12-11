# Prepare only the existing health-hub Kubernetes lab.
# Keep credentials out of Git and reuse them on repeated runs.
$ErrorActionPreference = 'Stop'

function Assert-Command($exitCode, $description) {
    if ($exitCode -ne 0) {
        throw "$description failed (exit code $exitCode)."
    }
}

Push-Location (Join-Path $PSScriptRoot '..')
try {
    kubectl --context health-hub -n health-hub wait --for=condition=Ready pod/postgres-0 --timeout=120s
    Assert-Command $LASTEXITCODE 'PostgreSQL readiness'

    # Create the secret once; never rotate a working database password on restart.
    $secretJson = kubectl --context health-hub -n health-hub get secret keycloak-auth --ignore-not-found=true -o json
    Assert-Command $LASTEXITCODE 'Read Keycloak secret'

    if (-not $secretJson) {
        $databasePassword = [Guid]::NewGuid().ToString('N') + [Guid]::NewGuid().ToString('N')
        $adminPassword = [Guid]::NewGuid().ToString('N') + [Guid]::NewGuid().ToString('N')

        $secret = @{
            apiVersion = 'v1'
            kind = 'Secret'
            metadata = @{ name = 'keycloak-auth'; namespace = 'health-hub' }
            type = 'Opaque'
            stringData = @{ 'db-password' = $databasePassword; 'admin-password' = $adminPassword }
        }

        # Send JSON over stdin rather than exposing passwords in process arguments.
        $secret | ConvertTo-Json -Depth 5 -Compress | kubectl --context health-hub create -f -
        Assert-Command $LASTEXITCODE 'Create Keycloak secret'
    }
    else {
        $secret = $secretJson | ConvertFrom-Json
        $databasePassword = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($secret.data.'db-password'))
    }

    # Restrict the generated password format before embedding it in SQL.
    if ($databasePassword -notmatch '^[a-f0-9]{64}$') {
        throw 'Unexpected database password format. Do not overwrite the existing secret.'
    }

    # The lab PostgreSQL bootstrap account can create a dedicated role/database.
    # Existing objects are preserved. psql gexec executes only returned statements.
    $sql = @"
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', 'keycloak_svc', '$databasePassword')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'keycloak_svc')
\gexec
SELECT format('CREATE DATABASE %I OWNER %I', 'keycloak', 'keycloak_svc')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'keycloak')
\gexec
"@

    $sql | kubectl --context health-hub -n health-hub exec -i postgres-0 -- psql -X -q -v ON_ERROR_STOP=1 -U healthhub -d postgres
    Assert-Command $LASTEXITCODE 'Prepare Keycloak database'

    # Use the same versioned realm file as Compose, with no second copy to maintain.
    $realmYaml = kubectl --context health-hub -n health-hub create configmap keycloak-realm --from-file=health-hub-realm.json=keycloak/health-hub-realm.json --dry-run=client -o yaml
    Assert-Command $LASTEXITCODE 'Generate realm ConfigMap'

    $realmYaml | kubectl --context health-hub -n health-hub apply -f -
    Assert-Command $LASTEXITCODE 'Apply realm ConfigMap'

    Write-Host 'Keycloak database, secret and realm prepared.' -ForegroundColor Green
}
finally {
    Remove-Variable databasePassword, adminPassword, secret, secretJson, sql -ErrorAction SilentlyContinue
    Pop-Location
}
