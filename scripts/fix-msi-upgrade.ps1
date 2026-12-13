# Makes a jpackage MSI really replace the installed version instead of installing beside it.
# Two things in jpackage's MSI prevent that, each silently:
#
# 1. RemoveExistingProducts is scheduled before CostInitialize (798), but Windows Installer only
#    runs it between InstallValidate and InstallInitialize or later. 1450 is right after
#    InstallValidate: the old version is removed first, then the new one installed.
# 2. JpFindRelatedProducts repeats Windows' own FindRelatedProducts search and overwrites its result.
#    In the ARM64 build it reads a corrupted upgrade code (MsiEnumRelatedProducts error 87), finds
#    nothing and clears the right result, so nothing is removed. Windows' own search is enough.
#
# An update also clears all earlier leftovers with the same upgrade code.
param([Parameter(Mandatory)][string]$Msi)
$ErrorActionPreference = 'Stop'
$installer = New-Object -ComObject WindowsInstaller.Installer
$db = $installer.OpenDatabase($Msi, 1) # transact
foreach ($sql in @(
        "UPDATE InstallExecuteSequence SET Sequence=1450 WHERE Action='RemoveExistingProducts'",
        "DELETE FROM InstallExecuteSequence WHERE Action='JpFindRelatedProducts'",
        "DELETE FROM InstallUISequence WHERE Action='JpFindRelatedProducts'")) {
    $view = $db.OpenView($sql)
    [void]$view.Execute(); [void]$view.Close()
}
$db.Commit()

function Get-Sequence([string]$Table, [string]$Action) {
    $view = $db.OpenView("SELECT Sequence FROM $Table WHERE Action='$Action'")
    [void]$view.Execute(); $row = $view.Fetch()
    if ($row) { $row.StringData(1) } else { 'missing' }
    [void]$view.Close()
}
$remove = Get-Sequence 'InstallExecuteSequence' 'RemoveExistingProducts'
$find = Get-Sequence 'InstallExecuteSequence' 'FindRelatedProducts'
$jpExecute = Get-Sequence 'InstallExecuteSequence' 'JpFindRelatedProducts'
$jpUi = Get-Sequence 'InstallUISequence' 'JpFindRelatedProducts'
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($db)
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($installer)
if ($remove -ne '1450' -or $find -eq 'missing' -or $jpExecute -ne 'missing' -or $jpUi -ne 'missing') {
    throw "Upgrade not fixed in ${Msi}: remove=$remove find=$find jp=$jpExecute/$jpUi"
}
Write-Output "Upgrade fixed: $(Split-Path $Msi -Leaf)"
