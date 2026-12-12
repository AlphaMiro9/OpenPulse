# Moves RemoveExistingProducts in a jpackage MSI to where Windows Installer runs it.
#
# jpackage schedules it before CostInitialize (798), but Windows Installer only runs it between
# InstallValidate and InstallInitialize or later, and skips it silently anywhere else. So every
# update installed beside the old version instead of replacing it: one entry per version under
# "Installed apps", all pointing at the same folder. At 1450 (right after InstallValidate) the old
# version is removed first, then the new one installed, which also clears all earlier leftovers
# with the same upgrade code.
param([Parameter(Mandatory)][string]$Msi)
$ErrorActionPreference = 'Stop'
$installer = New-Object -ComObject WindowsInstaller.Installer
$db = $installer.OpenDatabase($Msi, 1) # transact
$update = $db.OpenView("UPDATE InstallExecuteSequence SET Sequence=1450 WHERE Action='RemoveExistingProducts'")
$update.Execute(); $update.Close()
$db.Commit()
$check = $db.OpenView("SELECT Sequence FROM InstallExecuteSequence WHERE Action='RemoveExistingProducts'")
$check.Execute(); $row = $check.Fetch()
$sequence = if ($row) { $row.StringData(1) } else { 'missing' }
$check.Close()
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($db)
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($installer)
if ($sequence -ne '1450') { throw "RemoveExistingProducts in $Msi is at $sequence, expected 1450" }
Write-Output "Upgrade fixed: $(Split-Path $Msi -Leaf)"
