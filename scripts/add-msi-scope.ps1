# Lets the user choose on installing: for everyone on this computer (the default, needs an
# administrator, as before) or only for themselves (%LocalAppData%\Programs, needs none).
#
# jpackage builds an MSI for one of the two. Windows Installer itself knows both in one package:
# ALLUSERS=2 with MSIINSTALLPERUSER=1 installs for the current user and moves the folders there.
#
# An update keeps what is installed and does not ask: Windows finds an installation for everyone by
# itself, one for a single user leaves a mark in that user's registry.
param([Parameter(Mandatory)][string]$Msi)
$ErrorActionPreference = 'Stop'
$installer = New-Object -ComObject WindowsInstaller.Installer
$db = $installer.OpenDatabase($Msi, 1) # transact

function Invoke-Sql([string]$Sql) {
    try { $view = $db.OpenView($Sql); [void]$view.Execute(); [void]$view.Close() } catch { throw "$Sql`n$_" }
}
function Get-Value([string]$Sql) {
    $view = $db.OpenView($Sql); [void]$view.Execute(); $row = $view.Fetch()
    if ($row) { $row.StringData(1) }
    [void]$view.Close()
}

$name = Get-Value "SELECT ``Value`` FROM ``Property`` WHERE ``Property``='ProductName'"
$upgradeCode = Get-Value "SELECT ``Value`` FROM ``Property`` WHERE ``Property``='UpgradeCode'"
$folderMark = Get-Value "SELECT ``Name`` FROM ``Registry`` WHERE ``Root``=2"
$folderKey = Get-Value "SELECT ``Key`` FROM ``Registry`` WHERE ``Root``=2"
if (-not $name -or -not $upgradeCode -or -not $folderMark) { throw "Not the MSI jpackage used to build: $Msi" }
# One mark for each app, the same in every version of it.
$md5 = [Security.Cryptography.MD5]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes("$upgradeCode/JustMe"))
$markGuid = ([Guid]::new($md5)).ToString('B').ToUpper()
$markKey = "Software\OpenPulse\Installer\$name"

# The mark of an installation for one user is its folder, and finding it again.
Invoke-Sql "INSERT INTO ``Component`` (``Component``,``ComponentId``,``Directory_``,``Attributes``,``Condition``,``KeyPath``) VALUES ('OpJustMe','$markGuid','INSTALLDIR',260,'MSIINSTALLPERUSER=1','OpJustMeMark')"
Invoke-Sql "INSERT INTO ``Registry`` (``Registry``,``Root``,``Key``,``Name``,``Value``,``Component_``) VALUES ('OpJustMeMark',1,'$markKey','JustMe','[INSTALLDIR]','OpJustMe')"
Invoke-Sql "INSERT INTO ``FeatureComponents`` (``Feature_``,``Component_``) VALUES ('DefaultFeature','OpJustMe')"
Invoke-Sql "INSERT INTO ``RegLocator`` (``Signature_``,``Root``,``Key``,``Name``,``Type``) VALUES ('OpFindJustMe',1,'$markKey','JustMe',18)"
Invoke-Sql "INSERT INTO ``AppSearch`` (``Property``,``Signature_``) VALUES ('OP_JUST_ME','OpFindJustMe')"
# The folder to clean up on uninstall is remembered where this kind of installation may write.
Invoke-Sql "UPDATE ``Registry`` SET ``Root``=-1 WHERE ``Root``=2"
Invoke-Sql "INSERT INTO ``RegLocator`` (``Signature_``,``Root``,``Key``,``Name``,``Type``) VALUES ('OpFindFolder',1,'$folderKey','$folderMark',18)"
Invoke-Sql "INSERT INTO ``AppSearch`` (``Property``,``Signature_``) VALUES ('$folderMark','OpFindFolder')"

# An update of such an installation stays one, and looks for the old version there.
Invoke-Sql "INSERT INTO ``CustomAction`` (``Action``,``Type``,``Source``,``Target``) VALUES ('OpKeepJustMe',51,'MSIINSTALLPERUSER','1')"
Invoke-Sql "INSERT INTO ``CustomAction`` (``Action``,``Type``,``Source``,``Target``) VALUES ('OpKeepFolder',51,'INSTALLDIR','[OP_JUST_ME]')"
# Only an empty ALLUSERS makes Windows look for the old version of one user. The windows then have
# to hand on 2: an empty one would not reach the installation, which would start as for everyone.
Invoke-Sql "INSERT INTO ``CustomAction`` (``Action``,``Type``,``Source``,``Target``) VALUES ('OpPassOneUser',51,'ALLUSERS','2')"
Invoke-Sql "INSERT INTO ``CustomAction`` (``Action``,``Type``,``Source``,``Target``) VALUES ('OpKeepOneUser',51,'ALLUSERS','{}')"
foreach ($table in 'InstallUISequence', 'InstallExecuteSequence') {
    Invoke-Sql "INSERT INTO ``$table`` (``Action``,``Condition``,``Sequence``) VALUES ('OpKeepJustMe','OP_JUST_ME AND NOT Installed',51)"
    Invoke-Sql "INSERT INTO ``$table`` (``Action``,``Condition``,``Sequence``) VALUES ('OpKeepOneUser','OP_JUST_ME AND NOT Installed',52)"
    Invoke-Sql "INSERT INTO ``$table`` (``Action``,``Condition``,``Sequence``) VALUES ('OpKeepFolder','OP_JUST_ME AND NOT Installed AND NOT INSTALLDIR',53)"
    Invoke-Sql "UPDATE ``$table`` SET ``Sequence``=60 WHERE ``Action``='FindRelatedProducts'"
}
Invoke-Sql "INSERT INTO ``InstallUISequence`` (``Action``,``Condition``,``Sequence``) VALUES ('OpPassOneUser','OP_JUST_ME AND NOT Installed',61)"

# The page between "Welcome" and the folder.
Invoke-Sql "INSERT INTO ``Property`` (``Property``,``Value``) VALUES ('OpInstallFor','everyone')"
Invoke-Sql "INSERT INTO ``Dialog`` (``Dialog``,``HCentering``,``VCentering``,``Width``,``Height``,``Attributes``,``Title``,``Control_First``,``Control_Default``,``Control_Cancel``) VALUES ('OpScopeDlg',50,50,370,270,7,'[ProductName] Setup','Next','Next','Cancel')"
$controls = @(
    # name, type, x, y, width, height, attributes, property, text, next control
    @('BannerBitmap', 'Bitmap', 0, 0, 370, 44, 1, '', 'WixUI_Bmp_Banner', 'Choice'),
    @('Choice', 'RadioButtonGroup', 20, 62, 330, 130, 3, 'OpInstallFor', '', 'Back'),
    @('Back', 'PushButton', 180, 243, 56, 17, 3, '', '&Back', 'Next'),
    @('Next', 'PushButton', 236, 243, 56, 17, 3, '', '&Next', 'Cancel'),
    @('Cancel', 'PushButton', 304, 243, 56, 17, 3, '', 'Cancel', 'BannerBitmap'),
    @('BannerLine', 'Line', 0, 44, 370, 0, 1, '', '', ''),
    @('BottomLine', 'Line', 0, 234, 370, 0, 1, '', '', ''),
    @('Title', 'Text', 15, 6, 300, 15, 196611, '', '{\WixUI_Font_Title}Who is this for?', ''),
    @('Description', 'Text', 25, 23, 300, 15, 196611, '', 'Choose who can use [ProductName] on this computer.', ''),
    @('EveryoneText', 'Text', 36, 82, 310, 28, 196611, '', 'Every account on this computer gets the app. Installing and updating need an administrator.', ''),
    @('MeText', 'Text', 36, 137, 310, 28, 196611, '', 'Only your account gets the app. No administrator needed.', ''))
foreach ($c in $controls) {
    $values = ($c | ForEach-Object { if ($_ -is [int]) { $_ } else { "'$_'" } }) -join ','
    Invoke-Sql "INSERT INTO ``Control`` (``Dialog_``,``Control``,``Type``,``X``,``Y``,``Width``,``Height``,``Attributes``,``Property``,``Text``,``Control_Next``) VALUES ('OpScopeDlg',$values)"
}
Invoke-Sql "INSERT INTO ``RadioButton`` (``Property``,``Order``,``Value``,``X``,``Y``,``Width``,``Height``,``Text``) VALUES ('OpInstallFor',1,'everyone',0,0,320,17,'For &everyone on this computer')"
Invoke-Sql "INSERT INTO ``RadioButton`` (``Property``,``Order``,``Value``,``X``,``Y``,``Width``,``Height``,``Text``) VALUES ('OpInstallFor',2,'me',0,55,320,17,'Only for &me')"

$fresh = 'NOT Installed AND NOT JP_UPGRADABLE_FOUND AND NOT JP_DOWNGRADABLE_FOUND AND NOT OP_JUST_ME'
$toMe = 'OpInstallFor="me" AND NOT MSIINSTALLPERUSER'
$toEveryone = 'OpInstallFor="everyone" AND MSIINSTALLPERUSER'
$events = @(
    # dialog, control, event, argument, condition, order. Of several NewDialog the last one counts.
    @('WelcomeDlg', 'Next', 'NewDialog', 'OpScopeDlg', $fresh, 7),
    @('InstallDirDlg', 'Back', 'NewDialog', 'OpScopeDlg', $fresh, 7),
    @('OpScopeDlg', 'Back', 'NewDialog', 'WelcomeDlg', '1', 1),
    @('OpScopeDlg', 'Cancel', 'SpawnDialog', 'CancelDlg', '1', 1),
    # The folder follows the choice, and only then: a folder picked by hand survives going back.
    @('OpScopeDlg', 'Next', '[INSTALLDIR]', "[LocalAppDataFolder]Programs\$name\", $toMe, 1),
    @('OpScopeDlg', 'Next', 'SetTargetPath', 'INSTALLDIR', $toMe, 2),
    @('OpScopeDlg', 'Next', '[INSTALLDIR]', "[ProgramFiles64Folder]$name\", $toEveryone, 3),
    @('OpScopeDlg', 'Next', 'SetTargetPath', 'INSTALLDIR', $toEveryone, 4),
    @('OpScopeDlg', 'Next', '[ALLUSERS]', '2', 'OpInstallFor="me"', 5),
    @('OpScopeDlg', 'Next', '[MSIINSTALLPERUSER]', '1', 'OpInstallFor="me"', 6),
    @('OpScopeDlg', 'Next', '[ALLUSERS]', '1', 'OpInstallFor="everyone"', 7),
    @('OpScopeDlg', 'Next', '[MSIINSTALLPERUSER]', '{}', 'OpInstallFor="everyone"', 8),
    @('OpScopeDlg', 'Next', 'NewDialog', 'InstallDirDlg', '1', 9))
foreach ($e in $events) {
    Invoke-Sql "INSERT INTO ``ControlEvent`` (``Dialog_``,``Control_``,``Event``,``Argument``,``Condition``,``Ordering``) VALUES ('$($e[0])','$($e[1])','$($e[2])','$($e[3])','$($e[4])',$($e[5]))"
}
# The shield on "Install" only when Windows is going to ask for an administrator.
foreach ($shield in @(@('Install', 'NOT Installed AND NOT MSIINSTALLPERUSER'), @('InstallNoShield', 'NOT Installed AND MSIINSTALLPERUSER'))) {
    Invoke-Sql "DELETE FROM ``ControlCondition`` WHERE ``Dialog_``='VerifyReadyDlg' AND ``Control_``='$($shield[0])' AND ``Action``='Show'"
    Invoke-Sql "INSERT INTO ``ControlCondition`` (``Dialog_``,``Control_``,``Action``,``Condition``) VALUES ('VerifyReadyDlg','$($shield[0])','Show','$($shield[1])')"
}

$info = $db.SummaryInformation(1)
$info.Property(14) = 500 # Windows Installer 5, the first one that knows MSIINSTALLPERUSER
[void]$info.Persist()
$db.Commit()
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($info)
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($db)
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($installer)
Write-Output "Choice of who to install for added: $(Split-Path $Msi -Leaf)"
