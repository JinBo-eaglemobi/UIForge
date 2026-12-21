; UIForge Inno Setup Script
; Script generated for UIForge Desktop Application

#ifndef AppVersion
#define AppVersion "1.0.0"
#endif

[Setup]
AppId={{8F6A4C2E-3B7D-4E91-A5C0-7D2E9B1F4A88}}
AppName=UIForge
AppVersion={#AppVersion}
AppPublisher=UIForge Team
DefaultDirName={autopf}\UIForge
DefaultGroupName=UIForge
PrivilegesRequired=admin
OutputDir=..\..\desktopApp\build\compose\binaries\main\inno
OutputBaseFilename=UIForge-Setup-{#AppVersion}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes
RestartApplications=no
UninstallDisplayIcon={app}\UIForge.exe

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "initvmoptions"; Description: "Initialize default JVM memory config (~/.uiforge/app.vmoptions if absent)"; GroupDescription: "Configuration:"

[Files]
Source: "..\..\desktopApp\build\compose\binaries\main\app\UIForge\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\UIForge"; Filename: "{app}\UIForge.exe"
Name: "{autodesktop}\UIForge"; Filename: "{app}\UIForge.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\UIForge.exe"; Description: "{cm:LaunchProgram,UIForge}"; Flags: nowait postinstall skipifsilent
Filename: "{app}\UIForge.exe"; Flags: nowait; Check: WizardSilent

[Code]
procedure CurStepChanged(CurStep: TSetupStep);
var
  ConfigDir: String;
  VmOptionsFile: String;
  Lines: TArrayOfString;
begin
  if (CurStep = ssPostInstall) and WizardIsTaskSelected('initvmoptions') then
  begin
    ConfigDir := ExpandConstant('{%USERPROFILE}\.uiforge');
    VmOptionsFile := ConfigDir + '\app.vmoptions';
    if not DirExists(ConfigDir) then
    begin
      CreateDir(ConfigDir);
    end;
    if not FileExists(VmOptionsFile) then
    begin
      SetArrayLength(Lines, 2);
      Lines[0] := '-Xmx2G';
      Lines[1] := '-Xms512M';
      SaveStringsToFile(VmOptionsFile, Lines, False);
    end;
  end;
end;
