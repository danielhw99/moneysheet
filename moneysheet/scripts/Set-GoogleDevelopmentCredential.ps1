# Windows PowerShell: save development credentials without plaintext files or command-line secrets.
$ErrorActionPreference = 'Stop'
if ($env:OS -ne 'Windows_NT') { throw 'This helper uses Windows user-scoped DPAPI.' }
$directory = Join-Path $env:USERPROFILE '.config/moneysheet/google-login'
$null = New-Item -ItemType Directory -Force -Path $directory
$clientId = (Read-Host 'Google development client ID').Trim()
if ($clientId -notmatch '^[A-Za-z0-9._-]+\.apps\.googleusercontent\.com$') { throw 'Invalid Google client ID format.' }
$secret = Read-Host 'Google development client secret (hidden)' -AsSecureString
if ($secret.Length -lt 8) { throw 'The secret is empty or too short.' }
$credential = [System.Management.Automation.PSCredential]::new($clientId, $secret)
$path = Join-Path $directory 'development.credential.xml'
$credential | Export-Clixml -LiteralPath $path
$sid = [System.Security.Principal.WindowsIdentity]::GetCurrent().User
$acl = [System.Security.AccessControl.FileSecurity]::new()
$acl.SetAccessRuleProtection($true, $false)
$acl.AddAccessRule([System.Security.AccessControl.FileSystemAccessRule]::new($sid, 'FullControl', 'Allow'))
Set-Acl -LiteralPath $path -AclObject $acl
$secret.Dispose()
Write-Host 'Saved with Windows user-scoped encryption. No backend or database was started.'
Write-Host $path
