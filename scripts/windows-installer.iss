; Built in CI: iscc /DVersion=x.y.z /DSource=<portable folder> scripts\windows-installer.iss
[Setup]
AppId={{6E0B8C3A-7C2E-4F55-9B0E-2D9A51C4A7F1}
AppName=Plyra
AppVersion={#Version}
AppPublisher=Aasimabdul
DefaultDirName={autopf}\Plyra
DefaultGroupName=Plyra
DisableProgramGroupPage=yes
; Installs for the current user without an administrator prompt; the user may choose all users.
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=..\dist
OutputBaseFilename=plyra-{#Version}-windows-x86_64-setup
SetupIconFile=..\desktop\packaging\plyra.ico
UninstallDisplayIcon={app}\plyra.exe
Compression=lzma2
SolidCompression=yes
WizardStyle=modern

[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"

[Files]
Source: "{#Source}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\Plyra"; Filename: "{app}\plyra.exe"
Name: "{autodesktop}\Plyra"; Filename: "{app}\plyra.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\plyra.exe"; Description: "Open Plyra"; Flags: nowait postinstall skipifsilent
