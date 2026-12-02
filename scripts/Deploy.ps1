[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidateSet('Deploy', 'Verify', 'Rollback')]
    [string]$Action,

    [Parameter(Mandatory)]
    [string]$DeployDir,

    [ValidateSet('dev', 'test')]
    [string]$Environment = 'dev',

    [switch]$SimulateStartupFailure
)

$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$root = [IO.Path]::GetFullPath($DeployDir).TrimEnd('\', '/')
$comparison = [StringComparison]::OrdinalIgnoreCase
if ($root -eq [IO.Path]::GetPathRoot($root).TrimEnd('\', '/') -or
    $root.Equals($project, $comparison) -or $root.StartsWith("$project\", $comparison) -or
    $project.StartsWith("$root\", $comparison)) {
    throw 'Choose a dedicated deployment directory outside the source project.'
}

$pending = Join-Path $root '.pending-deploy'
$ready = Join-Path $pending 'restore.ready'
$snapshot = Join-Path $pending 'previous'
$activeJar = Join-Path $root 'application.jar'
$previousJar = Join-Path $root 'backup\previous-application.jar'
$files = @('application.jar', 'config\dev.properties', 'config\test.properties')

function Remove-PendingDeployment {
    $directory = Get-Item -LiteralPath $pending -Force
    $resolved = (Resolve-Path -LiteralPath $pending).ProviderPath
    if (!$resolved.Equals($pending, $comparison) -or
        ($directory.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'The pending deployment directory has an unexpected location.'
    }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}

function Restore-Deployment {
    if (!(Test-Path -LiteralPath $pending -PathType Container)) {
        return
    }
    if (!(Test-Path -LiteralPath $ready -PathType Leaf)) {
        Remove-PendingDeployment
        return
    }

    foreach ($file in $files) {
        $previous = Join-Path $snapshot $file
        $active = Join-Path $root $file
        if (Test-Path -LiteralPath $previous -PathType Leaf) {
            Copy-Item -LiteralPath $previous -Destination $active -Force
        } elseif (Test-Path -LiteralPath $active -PathType Leaf) {
            Remove-Item -LiteralPath $active -Force
        }
    }
    if (Test-Path -LiteralPath $activeJar -PathType Leaf) {
        $hash = (Get-FileHash -LiteralPath $activeJar -Algorithm SHA256).Hash
        if ($hash -ne (Get-FileHash -LiteralPath (Join-Path $snapshot 'application.jar')).Hash) {
            throw 'Rollback checksum mismatch'
        }
        Write-Host "ROLLBACK_OK restored SHA256=$hash"
    } else {
        Write-Host 'ROLLBACK_NO_PREVIOUS: first deployment failed; candidate files removed.'
    }
    Remove-PendingDeployment
}

switch ($Action) {
    'Deploy' {
        $sources = @{
            'application.jar' = Join-Path $project 'target\application.jar'
            'config\dev.properties' = Join-Path $project 'config\dev.properties'
            'config\test.properties' = Join-Path $project 'config\test.properties'
        }
        foreach ($file in $files) {
            if (!(Test-Path -LiteralPath $sources[$file] -PathType Leaf)) {
                throw "Cannot deploy: missing build input $($sources[$file])"
            }
        }
        Restore-Deployment
        foreach ($directory in @($root, (Join-Path $root 'config'), (Join-Path $root 'backup'),
                $snapshot, (Join-Path $snapshot 'config'))) {
            [void](New-Item -ItemType Directory -Path $directory -Force)
        }

        # Capture every active file before replacing any of them.
        foreach ($file in $files) {
            $active = Join-Path $root $file
            if (Test-Path -LiteralPath $active -PathType Leaf) {
                Copy-Item -LiteralPath $active -Destination (Join-Path $snapshot $file)
            }
        }
        if (Test-Path -LiteralPath $activeJar -PathType Leaf) {
            Copy-Item -LiteralPath (Join-Path $snapshot 'application.jar') -Destination $previousJar -Force
            Write-Host "BACKUP_OK SHA256=$((Get-FileHash -LiteralPath $previousJar).Hash)"
        }
        [void](New-Item -ItemType File -Path $ready)

        foreach ($file in $files) {
            $active = Join-Path $root $file
            Copy-Item -LiteralPath $sources[$file] -Destination $active -Force
            if ((Get-FileHash -LiteralPath $active).Hash -ne (Get-FileHash -LiteralPath $sources[$file]).Hash) {
                throw "Deployment checksum mismatch: $file"
            }
            Write-Host "COPIED $file"
        }
        Write-Host "DEPLOY_OK directory=$root SHA256=$((Get-FileHash -LiteralPath $activeJar).Hash)"
    }
    'Verify' {
        if (!(Test-Path -LiteralPath $ready -PathType Leaf)) {
            throw 'There is no pending deployment to verify.'
        }
        $config = Join-Path $root "config\$Environment.properties"
        if ($SimulateStartupFailure) {
            # Jenkins tests a real startup failure using only the newly deployed copy.
            Add-Content -LiteralPath $config -Value 'delivery.fee=-1.00' -Encoding ASCII
            Write-Host 'LAB_STARTUP_FAILURE: injected negative delivery fee into the deployed candidate.'
        }
        Push-Location -LiteralPath $root
        try {
            & java "-Dapp.config=$config" -jar $activeJar --verify $Environment
            if ($LASTEXITCODE -ne 0) {
                throw "Run and Verify failed: Java exit code $LASTEXITCODE"
            }
        } finally {
            Pop-Location
        }
        Remove-PendingDeployment
    }
    'Rollback' {
        Restore-Deployment
    }
}
