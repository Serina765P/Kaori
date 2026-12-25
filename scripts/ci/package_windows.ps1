param(
    [Parameter(Mandatory)][string]$VersionName,
    [Parameter(Mandatory)][string]$PackageVersion,
    [string]$OutputDirectory = 'artifacts'
)

$ErrorActionPreference = 'Stop'
if ($env:PROCESSOR_ARCHITECTURE -ne 'AMD64') { throw 'Windows x64 is required' }
$app = Join-Path $PSScriptRoot '../../desktopApp/build/compose/binaries/main/app/Kaori'
$msiDirectory = Join-Path $PSScriptRoot '../../desktopApp/build/compose/binaries/main/msi'
$msiFiles = @(Get-ChildItem -LiteralPath $msiDirectory -Filter '*.msi')
if ($msiFiles.Count -ne 1) { throw 'Exactly one Windows MSI is required' }
foreach ($relative in @('Kaori.exe', 'runtime/bin/server/jvm.dll')) {
    if (-not (Test-Path -LiteralPath (Join-Path $app $relative))) { throw "Missing Windows runtime file: $relative" }
}

$installer = New-Object -ComObject WindowsInstaller.Installer
$database = $installer.OpenDatabase($msiFiles[0].FullName, 0)
$view = $database.OpenView('SELECT `Value` FROM `Property` WHERE `Property` = ''ProductVersion''')
$view.Execute()
if ($view.Fetch().StringData(1) -ne $PackageVersion) { throw 'MSI version does not match the build version' }
$view.Close()
$summary = $database.SummaryInformation(0)
if ($summary.Property(7) -notmatch '^x64;') { throw 'MSI must target x64' }

New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
$repositoryRoot = Join-Path $PSScriptRoot '../..'
Copy-Item -LiteralPath (Join-Path $repositoryRoot 'LICENSE') -Destination (Join-Path $app 'LICENSE.txt')
Copy-Item -LiteralPath (Join-Path $repositoryRoot 'README.md') -Destination (Join-Path $app 'README.md')
Copy-Item -LiteralPath $msiFiles[0].FullName -Destination (Join-Path $OutputDirectory "Kaori-$VersionName-windows-x64.msi")
$zip = Join-Path $OutputDirectory "Kaori-$VersionName-windows-x64.zip"
Compress-Archive -LiteralPath $app -DestinationPath $zip -CompressionLevel Optimal -Force
Write-Output "Packaged Windows x64: $VersionName"
